/*
 * Copyright (C) 2019-2026 Thomas Akehurst
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.github.tomakehurst.wiremock.jetty;

import static com.github.tomakehurst.wiremock.common.Exceptions.throwUnchecked;
import static com.github.tomakehurst.wiremock.core.WireMockApp.ADMIN_CONTEXT_ROOT;
import static com.github.tomakehurst.wiremock.jetty.JettyUtils.createHttpConfig;
import static com.github.tomakehurst.wiremock.jetty.ssl.SslContexts.buildManInTheMiddleSslContextFactory;
import static java.util.concurrent.Executors.newScheduledThreadPool;

import com.github.tomakehurst.wiremock.common.AsynchronousResponseSettings;
import com.github.tomakehurst.wiremock.common.FileSource;
import com.github.tomakehurst.wiremock.common.HttpsSettings;
import com.github.tomakehurst.wiremock.common.Notifier;
import com.github.tomakehurst.wiremock.core.Options;
import com.github.tomakehurst.wiremock.core.WireMockApp;
import com.github.tomakehurst.wiremock.http.AdminRequestHandler;
import com.github.tomakehurst.wiremock.http.RequestHandler;
import com.github.tomakehurst.wiremock.http.StubRequestHandler;
import com.github.tomakehurst.wiremock.jetty.faults.JettyFaultInjectorFactory;
import com.github.tomakehurst.wiremock.jetty.proxy.HttpProxyDetectingHandler;
import com.github.tomakehurst.wiremock.jetty.proxy.HttpsProxyDetectingHandler;
import com.github.tomakehurst.wiremock.jetty.proxy.ManInTheMiddleSslConnectHandler;
import com.github.tomakehurst.wiremock.jetty.servlet.ContentTypeSettingFilter;
import com.github.tomakehurst.wiremock.jetty.servlet.FaultInjectorFactory;
import com.github.tomakehurst.wiremock.jetty.servlet.NotMatchedServlet;
import com.github.tomakehurst.wiremock.jetty.servlet.TrailingSlashFilter;
import com.github.tomakehurst.wiremock.jetty.ssl.SslContexts;
import com.github.tomakehurst.wiremock.message.MessageStubRequestHandler;
import jakarta.servlet.DispatcherType;
import java.net.InetAddress;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.eclipse.jetty.alpn.server.ALPNServerConnectionFactory;
import org.eclipse.jetty.ee11.servlet.*;
import org.eclipse.jetty.ee11.websocket.server.config.JettyWebSocketServletContainerInitializer;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.http.HttpHeaderValue;
import org.eclipse.jetty.http.HttpVersion;
import org.eclipse.jetty.http.MetaData;
import org.eclipse.jetty.http.MimeTypes;
import org.eclipse.jetty.http2.server.HTTP2CServerConnectionFactory;
import org.eclipse.jetty.http2.server.HTTP2ServerConnectionFactory;
import org.eclipse.jetty.io.Connection;
import org.eclipse.jetty.io.EndPoint;
import org.eclipse.jetty.io.NetworkTrafficListener;
import org.eclipse.jetty.server.*;
import org.eclipse.jetty.server.handler.CrossOriginHandler;
import org.eclipse.jetty.server.handler.gzip.GzipHandler;
import org.eclipse.jetty.util.Callback;
import org.eclipse.jetty.util.component.LifeCycle;
import org.eclipse.jetty.util.resource.Resource;
import org.eclipse.jetty.util.resource.ResourceFactory;
import org.eclipse.jetty.util.resource.Resources;
import org.eclipse.jetty.util.ssl.SslContextFactory;
import org.eclipse.jetty.util.thread.ThreadPool;

public class Jetty12HttpServer extends JettyHttpServer {

  private ServerConnector mitmProxyConnector;

  public Jetty12HttpServer(
      Options options,
      AdminRequestHandler adminRequestHandler,
      StubRequestHandler stubRequestHandler,
      JettySettings jettySettings,
      ThreadPool threadPool,
      MessageStubRequestHandler messageStubRequestHandler) {
    super(
        options,
        adminRequestHandler,
        stubRequestHandler,
        jettySettings,
        threadPool,
        messageStubRequestHandler);
  }

  @Override
  protected ServerConnector createHttpConnector(
      String bindAddress, int port, JettySettings jettySettings, NetworkTrafficListener listener) {

    HttpConfiguration httpConfig = createHttpConfig(jettySettings);

    ConnectionFactory[] connectionFactories =
        Stream.of(
                new HttpConnectionFactory(httpConfig),
                options.getHttp2PlainDisabled()
                    ? null
                    : new HTTP2CServerConnectionFactory(httpConfig) {
                      @Override
                      public Connection upgradeConnection(
                          Connector connector,
                          EndPoint endPoint,
                          MetaData.Request request,
                          HttpFields.Mutable response101) {
                        // Jetty cannot upgrade a request with an unconsumed chunked body.
                        if (request
                            .getHttpFields()
                            .contains(
                                HttpHeader.TRANSFER_ENCODING, HttpHeaderValue.CHUNKED.asString())) {
                          return null;
                        }
                        return super.upgradeConnection(connector, endPoint, request, response101);
                      }
                    })
            .filter(Objects::nonNull)
            .toArray(ConnectionFactory[]::new);

    return JettyUtils.createServerConnector(
        jettyServer, bindAddress, jettySettings, port, listener, connectionFactories);
  }

  @Override
  protected ServerConnector createHttpsConnector(
      String bindAddress,
      HttpsSettings httpsSettings,
      JettySettings jettySettings,
      NetworkTrafficListener listener) {

    HttpConfiguration httpConfig = createHttpConfig(jettySettings);

    ConnectionFactory[] connectionFactories;

    if (!options.getHttp2TlsDisabled()) {

      SslContextFactory.Server http2SslContextFactory =
          SslContexts.buildHttp2SslContextFactory(httpsSettings);

      HttpConnectionFactory http = new HttpConnectionFactory(httpConfig);
      HTTP2ServerConnectionFactory h2 = new HTTP2ServerConnectionFactory(httpConfig);

      try {
        ALPNServerConnectionFactory alpn = new ALPNServerConnectionFactory();

        SslConnectionFactory ssl =
            new SslConnectionFactory(http2SslContextFactory, alpn.getProtocol());

        connectionFactories = new ConnectionFactory[] {ssl, alpn, h2, http};
      } catch (IllegalStateException e) {
        SslConnectionFactory ssl =
            new SslConnectionFactory(http2SslContextFactory, http.getProtocol());

        connectionFactories = new ConnectionFactory[] {ssl, http};
      }
    } else {
      final SslContextFactory.Server sslContextFactory =
          SslContexts.buildHttp1_1SslContextFactory(httpsSettings);
      final SslConnectionFactory ssl = new SslConnectionFactory(sslContextFactory, "http/1.1");
      final HttpConnectionFactory http = new HttpConnectionFactory(httpConfig);
      connectionFactories = new ConnectionFactory[] {ssl, http};
    }

    return JettyUtils.createServerConnector(
        jettyServer,
        bindAddress,
        jettySettings,
        httpsSettings.port(),
        listener,
        connectionFactories);
  }

  @Override
  protected void applyAdditionalServerConfiguration(Server jettyServer, Options options) {
    if (options.browserProxySettings().enabled()) {
      final SslConnectionFactory ssl =
          new SslConnectionFactory(
              buildManInTheMiddleSslContextFactory(
                  options.httpsSettings(), options.browserProxySettings(), options.notifier()),
              /*
              If the proxy CONNECT request is made over HTTPS, and the
              actual content request is made using HTTP/2 tunneled over
              HTTPS, and an exception is thrown, the server blocks for 30
              seconds before flushing the response.

              To fix this, force HTTP/1.1 over TLS when tunneling HTTPS.

              This also means the HTTP mitmProxyConnector does not need the alpn &
              h2 connection factories as it will not use them.

              Unfortunately it has proven too hard to write a test to
              demonstrate the bug; it requires an HTTP client capable of
              doing ALPN & HTTP/2, which will only offer HTTP/1.1 in the
              ALPN negotiation when using HTTPS for the initial CONNECT
              request but will then offer both HTTP/1.1 and HTTP/2 for the
              actual request (this is how curl 7.64.1 behaves!). Neither
              Apache HTTP 4, 5, 5 Async, OkHttp, nor the Jetty client
              could do this. It might be possible to write one using
              Netty, but it would be hard and time-consuming.
               */
              HttpVersion.HTTP_1_1.asString());

      HttpConfiguration httpConfig = createHttpConfig(jettySettings);
      HttpConnectionFactory http = new HttpConnectionFactory(httpConfig);
      mitmProxyConnector =
          new NetworkTrafficServerConnector(jettyServer, null, null, null, 2, 2, ssl, http);

      // Only WireMock itself connects here, when tunnelling a CONNECT request
      mitmProxyConnector.setHost(InetAddress.getLoopbackAddress().getHostAddress());
      mitmProxyConnector.setPort(0);
      mitmProxyConnector.setShutdownIdleTimeout(
          jettySettings.getShutdownIdleTimeout().orElse(100L));

      jettyServer.addConnector(mitmProxyConnector);
    }
  }

  @Override
  protected Handler createHandler(
      Options options,
      AdminRequestHandler adminRequestHandler,
      StubRequestHandler stubRequestHandler) {
    Notifier notifier = options.notifier();
    ServletContextHandler adminContext = addAdminContext(adminRequestHandler, notifier);
    ServletContextHandler mockServiceContext =
        addMockServiceContext(
            adminContext,
            stubRequestHandler,
            // Setting the files to the real path here since Jetty 12 does not include
            // the servlet context path in forwarded request (and at the moment, there
            // is no way to tell it to do so), the RequestDispatcher.FORWARD_SERVLET_PATH is
            // ignored (only RequestDispatcher.INCLUDE_SERVLET_PATH is taken into account but
            // that requires change from to RequestDispatcher#forward() to
            // RequestDispatcher#include()).
            options.filesRoot().child(WireMockApp.FILES_ROOT),
            options.getAsynchronousResponseSettings(),
            options.getChunkedEncodingPolicy(),
            options.browserProxySettings().enabled(),
            notifier);

    final List<Handler> handlers = new ArrayList<>(Arrays.asList(extensionHandlers()));
    handlers.add(wrapWithCors(adminContext, ADMIN_CONTEXT_ROOT));
    Handler.Abstract asyncTimeoutSettingHandler =
        new Handler.Abstract() {
          @Override
          public boolean handle(Request request, Response response, Callback callback) {
            if (request instanceof ServletContextRequest r) {
              r.getState().setTimeout(options.timeout());
            }
            return false;
          }
        };
    handlers.add(asyncTimeoutSettingHandler);

    Handler mockHandler =
        options.getStubCorsEnabled() ? wrapWithCors(mockServiceContext, "/") : mockServiceContext;
    if (options.getGzipDisabled()) {
      handlers.add(mockHandler);
    } else {
      addGZipHandler(mockHandler, handlers);
    }

    if (options.browserProxySettings().enabled()) {
      handlers.add(0, new HttpProxyDetectingHandler(httpConnector));
      handlers.add(0, new HttpsProxyDetectingHandler(mitmProxyConnector));
      handlers.add(0, new ManInTheMiddleSslConnectHandler(mitmProxyConnector));
    }

    return new Handler.Sequence(handlers);
  }

  @SuppressWarnings("unused")
  protected void decorateAdminServiceContextBeforeConfig(
      ServletContextHandler adminServiceContext) {}

  @SuppressWarnings("unused")
  protected void decorateAdminServiceContextAfterConfig(
      ServletContextHandler adminServiceContext) {}

  private ServletContextHandler addAdminContext(
      AdminRequestHandler adminRequestHandler, Notifier notifier) {
    ServletContextHandler adminContext = new ServletContextHandler();
    adminContext.setServer(jettyServer);
    adminContext.setContextPath(ADMIN_CONTEXT_ROOT);

    decorateAdminServiceContextBeforeConfig(adminContext);

    adminContext.setInitParameter("org.eclipse.jetty.servlet.Default.maxCacheSize", "0");

    Resource assetsResource = ResourceFactory.of(adminContext).newClassLoaderResource("assets");
    if (Resources.isReadable(assetsResource)) {
      adminContext.setBaseResource(assetsResource);
      adminContext.addEventListener(new BaseResourceRemounter(adminContext));
    }

    adminContext.setWelcomeFiles(new String[] {"index.html", "index.jsp"});

    adminContext.setInitParameter("org.eclipse.jetty.servlet.Default.dirAllowed", "false");

    ServletHolder swaggerUiServletHolder =
        adminContext.addServlet(DefaultServlet.class, "/swagger-ui/*");
    swaggerUiServletHolder.setInitParameter("baseResource", "swagger-ui");
    swaggerUiServletHolder.setAsyncSupported(false);

    ServletHolder recorderServletHolder =
        adminContext.addServlet(DefaultServlet.class, "/recorder/*");
    recorderServletHolder.setInitParameter("baseResource", "recorder");

    ServletHolder servletHolder =
        adminContext.addServlet(WireMockHandlerDispatchingServlet.class, "/");
    servletHolder.setInitParameter(
        RequestHandler.HANDLER_CLASS_KEY, AdminRequestHandler.class.getName());
    adminContext.setAttribute(AdminRequestHandler.class.getName(), adminRequestHandler);
    adminContext.setAttribute(Notifier.KEY, notifier);

    servletHolder.getRegistration().setMultipartConfig(buildMultipartRequestConfigurer().build());

    adminContext.addServlet(NotMatchedServlet.class, "/not-matched");

    decorateAdminServiceContextAfterConfig(adminContext);

    return adminContext;
  }

  private ServletContextHandler addMockServiceContext(
      ServletContextHandler adminContext,
      StubRequestHandler stubRequestHandler,
      FileSource fileSource,
      AsynchronousResponseSettings asynchronousResponseSettings,
      Options.ChunkedEncodingPolicy chunkedEncodingPolicy,
      boolean browserProxyingEnabled,
      Notifier notifier) {
    ServletContextHandler mockServiceContext = new ServletContextHandler();
    mockServiceContext.setServer(jettyServer);
    mockServiceContext.setContextPath("/");
    String fileSourcePath = fileSource.getPath();
    if (!fileSourcePath.isEmpty()) {
      Resource fileSourceResource =
          ResourceFactory.of(mockServiceContext).newResource(fileSourcePath);
      if (Resources.isReadable(fileSourceResource)) {
        mockServiceContext.setBaseResource(fileSourceResource);
      }
    }

    decorateMockServiceContextBeforeConfig(mockServiceContext);

    mockServiceContext.setInitParameter("org.eclipse.jetty.servlet.Default.maxCacheSize", "0");
    mockServiceContext.setInitParameter("org.eclipse.jetty.servlet.Default.dirAllowed", "false");

    mockServiceContext.addServlet(DefaultServlet.class, FILES_URL_MATCH);

    final Jetty12HttpUtils utils = new Jetty12HttpUtils();
    mockServiceContext.setAttribute(JettyHttpUtils.class.getName(), utils);

    mockServiceContext.setAttribute(
        JettyFaultInjectorFactory.class.getName(), new JettyFaultInjectorFactory(utils));
    mockServiceContext.setAttribute(StubRequestHandler.class.getName(), stubRequestHandler);
    mockServiceContext.setAttribute(Notifier.KEY, notifier);
    mockServiceContext.setAttribute(
        Options.ChunkedEncodingPolicy.class.getName(), chunkedEncodingPolicy);
    mockServiceContext.setAttribute("browserProxyingEnabled", browserProxyingEnabled);
    ServletHolder servletHolder =
        mockServiceContext.addServlet(WireMockHandlerDispatchingServlet.class, "/");
    servletHolder.setInitOrder(1);
    servletHolder.setInitParameter(
        RequestHandler.HANDLER_CLASS_KEY, StubRequestHandler.class.getName());
    servletHolder.setInitParameter(
        FaultInjectorFactory.INJECTOR_CLASS_KEY, JettyFaultInjectorFactory.class.getName());
    servletHolder.setInitParameter(
        WireMockHandlerDispatchingServlet.SHOULD_FORWARD_TO_FILES_CONTEXT, "true");

    if (asynchronousResponseSettings.isEnabled()) {
      scheduledExecutorService = newScheduledThreadPool(asynchronousResponseSettings.getThreads());
      mockServiceContext.setAttribute(
          WireMockHandlerDispatchingServlet.ASYNCHRONOUS_RESPONSE_EXECUTOR,
          scheduledExecutorService);
    }

    servletHolder.getRegistration().setMultipartConfig(buildMultipartRequestConfigurer().build());

    MimeTypes.Mutable mimeTypes = mockServiceContext.getMimeTypes();
    // For files without extension, use "application/json" as the default in case
    // file extension is not provided(and content type could not be detected).
    mimeTypes.addMimeMapping("*", "application/json");
    mimeTypes.addMimeMapping("json", "application/json");
    mimeTypes.addMimeMapping("html", "text/html");
    mimeTypes.addMimeMapping("xml", "application/xml");
    mimeTypes.addMimeMapping("txt", "text/plain");

    // Nasty hack to prevent Jetty 12 + EE11 adding charsets we didn't ask for to the Content-Type
    // header
    Stream.of("text/plain", "text/xml", "text/html", "application/xhtml+xml")
        .forEach(mt -> mimeTypes.addInferred(mt, null));

    mockServiceContext.setWelcomeFiles(
        new String[] {"index.json", "index.html", "index.xml", "index.txt"});

    // Jetty 12 does not currently support cross context dispatch, we
    // need to use the adminContext explicitly.
    NotFoundHandler errorHandler = new NotFoundHandler(adminContext);
    mockServiceContext.setErrorHandler(errorHandler);

    mockServiceContext.addFilter(
        ContentTypeSettingFilter.class, FILES_URL_MATCH, EnumSet.of(DispatcherType.FORWARD));
    mockServiceContext.addFilter(
        TrailingSlashFilter.class, FILES_URL_MATCH, EnumSet.allOf(DispatcherType.class));

    // Configure WebSocket support
    JettyWebSocketServletContainerInitializer.configure(
        mockServiceContext,
        (servletContext, container) -> {
          container.setIdleTimeout(Duration.ofMillis(options.getWebSocketIdleTimeout()));
          container.setMaxTextMessageSize(options.getWebSocketMaxTextMessageSize());
          container.setMaxBinaryMessageSize(options.getWebSocketMaxBinaryMessageSize());
        });

    mockServiceContext.setAttribute(
        MessageStubRequestHandler.class.getName(), messageStubRequestHandler);

    decorateMockServiceContextAfterConfig(mockServiceContext);

    return mockServiceContext;
  }

  @SuppressWarnings("unused")
  protected void decorateMockServiceContextBeforeConfig(ServletContextHandler mockServiceContext) {}

  @SuppressWarnings("unused")
  protected void decorateMockServiceContextAfterConfig(ServletContextHandler mockServiceContext) {}

  private void addGZipHandler(Handler mockServiceHandler, List<Handler> handlers) {
    try {
      GzipHandler gzipHandler = new GzipHandler();
      gzipHandler.addIncludedMethods(GZIPPABLE_METHODS);
      gzipHandler.setHandler(mockServiceHandler);
      gzipHandler.setVary(null);
      handlers.add(gzipHandler);
    } catch (Exception e) {
      throwUnchecked(e);
    }
  }

  private Handler wrapWithCors(Handler handler, String contextPath) {
    CrossOriginHandler cors = new CrossOriginHandler();
    cors.setAllowedOriginPatterns(Set.of("*"));
    cors.setAllowedHeaders(Set.of("*"));
    cors.setAllowedMethods(Set.of("OPTIONS", "GET", "POST", "PUT", "PATCH", "DELETE"));
    cors.setDeliverPreflightRequests(false);
    cors.setHandler(handler);
    if ("/".equals(contextPath)) {
      return cors;
    }
    return new ContextScopedHandler(cors, contextPath);
  }

  // CrossOriginHandler answers preflight itself, so it must not wrap the admin
  // context in a Sequence without a path gate or stub OPTIONS are swallowed.
  private static final class ContextScopedHandler extends Handler.Wrapper {
    private final String contextPath;

    private ContextScopedHandler(Handler handler, String contextPath) {
      super(handler);
      this.contextPath = contextPath;
    }

    @Override
    public boolean handle(Request request, Response response, Callback callback) throws Exception {
      String path = request.getHttpURI().getCanonicalPath();
      if (path == null || !(path.equals(contextPath) || path.startsWith(contextPath + "/"))) {
        return false;
      }
      return super.handle(request, response, callback);
    }
  }

  /**
   * Jetty unmounts jars when the context that mounted them stops, so a base resource inside a jar
   * has to be mounted again when the context is restarted.
   */
  private static class BaseResourceRemounter implements LifeCycle.Listener {

    private final ServletContextHandler context;
    private final List<URI> uris;
    private Resource mounted;
    private boolean unmounted = false;

    BaseResourceRemounter(ServletContextHandler context) {
      this.context = context;
      this.mounted = context.getBaseResource();
      this.uris = StreamSupport.stream(mounted.spliterator(), false).map(Resource::getURI).toList();
    }

    @Override
    public void lifeCycleStarting(LifeCycle event) {
      boolean replacedBySubclass = context.getBaseResource() != mounted;
      if (unmounted && !replacedBySubclass) {
        mounted = ResourceFactory.of(context).newResource(uris);
        context.setBaseResource(mounted);
        unmounted = false;
      }
    }

    @Override
    public void lifeCycleStopped(LifeCycle event) {
      unmounted = true;
    }
  }
}
