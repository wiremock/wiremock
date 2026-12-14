/*
 * Copyright (C) 2011-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.common.ContentTypes.CONTENT_ENCODING;
import static com.github.tomakehurst.wiremock.common.ParameterUtils.getLast;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.github.tomakehurst.wiremock.testsupport.TestHttpHeader.withHeader;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static org.apache.hc.core5.http.ContentType.TEXT_PLAIN;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.common.NetworkAddressRules;
import com.github.tomakehurst.wiremock.common.ProxySettings;
import com.github.tomakehurst.wiremock.core.Options;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.extension.responsetemplating.ResponseTemplateTransformer;
import com.github.tomakehurst.wiremock.http.client.apache5.ApacheHttpClientFactory;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.testsupport.TestHttpHeader;
import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.google.common.base.Stopwatch;
import com.google.common.collect.Multimap;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.apache.hc.client5.http.classic.methods.HttpHead;
import org.apache.hc.client5.http.entity.GzipCompressingEntity;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class ProxyAcceptanceTest {

  private String targetServiceBaseUrl;

  WireMockServer targetService;
  WireMock target;

  WireMockServer proxyingService;
  WireMock proxy;

  WireMockTestClient testClient;

  void init(WireMockConfiguration proxyingServiceOptions) {
    targetService =
        new WireMockServer(
            wireMockConfig()
                .dynamicPort()
                .dynamicHttpsPort()
                .bindAddress("127.0.0.1")
                .stubCorsEnabled(true));
    targetService.start();
    target = WireMock.create().host("localhost").port(targetService.port()).build();

    targetServiceBaseUrl = "http://localhost:" + targetService.port();

    proxyingServiceOptions.dynamicPort().bindAddress("127.0.0.1");
    proxyingService = new WireMockServer(proxyingServiceOptions);
    proxyingService.start();
    proxy = WireMock.create().port(proxyingService.port()).build();
    testClient = new WireMockTestClient(proxyingService.port());

    WireMock.configureFor(targetService.port());
  }

  void initWithDefaultConfig() {
    init(wireMockConfig());
  }

  @AfterEach
  public void stop() {
    targetService.stop();
    proxyingService.stop();
  }

  @Test
  public void successfullyGetsResponseFromOtherServiceViaProxy() {
    initWithDefaultConfig();

    target.register(
        get(urlEqualTo("/proxied/resource?param=value"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "text/plain")
                    .withBody("Proxied content")));

    proxy.register(
        any(urlEqualTo("/proxied/resource?param=value"))
            .atPriority(10)
            .willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    WireMockResponse response = testClient.get("/proxied/resource?param=value");

    assertThat(response.content(), is("Proxied content"));
    assertThat(response.firstHeader("Content-Type"), is("text/plain"));
  }

  @Test
  public void
      successfullyGetsResponseFromOtherServiceViaProxyWhenInjectingAdditionalRequestHeaders() {
    initWithDefaultConfig();

    proxy.register(
        any(urlEqualTo("/additional/headers"))
            .atPriority(10)
            .willReturn(
                aResponse()
                    .proxiedFrom(targetServiceBaseUrl)
                    .withAdditionalRequestHeader("a", "b")
                    .withAdditionalRequestHeader("c", "d")));

    testClient.get("/additional/headers");

    target.verifyThat(
        getRequestedFor(urlEqualTo("/additional/headers"))
            .withHeader("a", equalTo("b"))
            .withHeader("c", equalTo("d")));
  }

  @Test
  public void
      successfullyGetsResponseFromOtherServiceViaProxyInjectingHeadersOverridingSentHeaders() {
    initWithDefaultConfig();

    target.register(
        get(urlEqualTo("/proxied/resource?param=value"))
            .withHeader("a", equalTo("b"))
            .willReturn(aResponse().withStatus(200).withBody("Proxied content")));

    proxy.register(
        any(urlEqualTo("/proxied/resource?param=value"))
            .atPriority(10)
            .willReturn(
                aResponse()
                    .proxiedFrom(targetServiceBaseUrl)
                    .withAdditionalRequestHeader("a", "b")));

    WireMockResponse response =
        testClient.get("/proxied/resource?param=value", withHeader("a", "doh"));

    assertThat(response.content(), is("Proxied content"));
  }

  @Test
  public void successfullyPostsResponseToOtherServiceViaProxy() {
    initWithDefaultConfig();

    target.register(post(urlEqualTo("/proxied/resource")).willReturn(aResponse().withStatus(204)));

    proxy.register(
        any(urlEqualTo("/proxied/resource"))
            .atPriority(10)
            .willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    WireMockResponse response =
        testClient.postWithBody("/proxied/resource", "Post content", "text/plain", "utf-8");

    assertThat(response.statusCode(), is(204));
    target.verifyThat(
        postRequestedFor(urlEqualTo("/proxied/resource"))
            .withRequestBody(matching("Post content")));
  }

  @Test
  public void successfullyGetsResponseFromOtherServiceViaProxyWithEscapeCharsInUrl() {
    initWithDefaultConfig();

    target.register(
        get(urlEqualTo("/%26%26The%20Lord%20of%20the%20Rings%26%26"))
            .willReturn(aResponse().withStatus(200)));

    proxy.register(
        any(urlEqualTo("/%26%26The%20Lord%20of%20the%20Rings%26%26"))
            .atPriority(10)
            .willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    WireMockResponse response = testClient.get("/%26%26The%20Lord%20of%20the%20Rings%26%26");

    assertThat(response.statusCode(), is(200));
  }

  @Test
  public void successfullyGetsResponseBinaryResponses() throws IOException {
    initWithDefaultConfig();

    final byte[] bytes =
        new byte[] {
          0x10, 0x49, 0x6e, (byte) 0xb7, 0x46, (byte) 0xe6, 0x52, (byte) 0x95, (byte) 0x95, 0x42
        };
    HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
    server.createContext(
        "/binary",
        exchange -> {
          InputStream request = exchange.getRequestBody();

          byte[] buffy = new byte[10];
          request.read(buffy);

          if (Arrays.equals(buffy, bytes)) {
            exchange.sendResponseHeaders(200, bytes.length);

            OutputStream out = exchange.getResponseBody();
            out.write(bytes);
            out.close();
          } else {
            exchange.sendResponseHeaders(500, 0);
            exchange.close();
          }
        });
    server.start();

    proxy.register(
        post(urlEqualTo("/binary"))
            .willReturn(
                aResponse()
                    .proxiedFrom("http://localhost:" + server.getAddress().getPort())
                    .withBody(bytes)));

    WireMockResponse post =
        testClient.post("/binary", new ByteArrayEntity(bytes, ContentType.DEFAULT_BINARY));
    assertThat(post.statusCode(), is(200));
    assertThat(post.binaryContent(), Matchers.equalTo(bytes));
  }

  @Test
  public void sendsContentLengthHeaderInRequestWhenPostingIfPresentInOriginalRequest() {
    initWithDefaultConfig();

    target.register(post(urlEqualTo("/with/length")).willReturn(aResponse().withStatus(201)));
    proxy.register(
        post(urlEqualTo("/with/length")).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    testClient.postWithBody("/with/length", "TEST", "application/x-www-form-urlencoded", "utf-8");

    target.verifyThat(
        postRequestedFor(urlEqualTo("/with/length")).withHeader("Content-Length", equalTo("4")));
  }

  @Test
  public void returnsContentLengthHeaderFromTargetResponseIfPresentAndChunkedEncodingEnabled()
      throws Exception {
    init(wireMockConfig().useChunkedTransferEncoding(Options.ChunkedEncodingPolicy.ALWAYS));

    String path = "/response/length";
    target.register(head(urlPathEqualTo(path)).willReturn(ok().withHeader("Content-Length", "4")));
    proxy.register(any(anyUrl()).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    CloseableHttpClient httpClient = ApacheHttpClientFactory.createClient();
    HttpHead request = new HttpHead(proxyingService.baseUrl() + path);
    try (CloseableHttpResponse response = httpClient.execute(request)) {
      assertThat(response.getCode(), is(200));
      assertThat(response.getFirstHeader("Content-Length").getValue(), is("4"));
    }
  }

  @Test
  public void returnsContentLengthHeaderFromTargetResponseIfPresentAndChunkedEncodingDisabled()
      throws Exception {
    init(wireMockConfig().useChunkedTransferEncoding(Options.ChunkedEncodingPolicy.NEVER));

    String path = "/response/length";
    target.register(head(urlPathEqualTo(path)).willReturn(ok().withHeader("Content-Length", "4")));
    proxy.register(any(anyUrl()).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    CloseableHttpClient httpClient = ApacheHttpClientFactory.createClient();
    HttpHead request = new HttpHead(proxyingService.baseUrl() + path);
    try (CloseableHttpResponse response = httpClient.execute(request)) {
      assertThat(response.getCode(), is(200));
      assertThat(response.getFirstHeader("Content-Length").getValue(), is("4"));
    }
  }

  @Test
  public void sendsTransferEncodingChunkedWhenPostingIfPresentInOriginalRequest() {
    initWithDefaultConfig();

    target.register(post(urlEqualTo("/chunked")).willReturn(aResponse().withStatus(201)));
    proxy.register(
        post(urlEqualTo("/chunked")).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    testClient.postWithChunkedBody("/chunked", "TEST".getBytes());

    List<LoggedRequest> loggedRequests = target.find(postRequestedFor(urlEqualTo("/chunked")));
    assertThat(loggedRequests.size(), is(1));
    assertThat(loggedRequests.get(0).header("Transfer-Encoding").firstValue(), is("chunked"));
  }

  @Test
  public void preservesHostHeaderWhenSpecified() {
    init(wireMockConfig().preserveHostHeader(true));

    target.register(
        get(urlEqualTo("/preserve-host-header")).willReturn(aResponse().withStatus(200)));
    proxy.register(
        get(urlEqualTo("/preserve-host-header"))
            .willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    testClient.get("/preserve-host-header", withHeader("Host", "my.host"));

    proxy.verifyThat(
        getRequestedFor(urlEqualTo("/preserve-host-header"))
            .withHeader("Host", equalTo("my.host")));
    target.verifyThat(
        getRequestedFor(urlEqualTo("/preserve-host-header"))
            .withHeader("Host", equalTo("my.host")));
  }

  @Test
  public void usesProxyUrlBasedHostHeaderWhenPreserveHostHeaderNotSpecified() {
    init(wireMockConfig().preserveHostHeader(false));

    target.register(get(urlEqualTo("/host-header")).willReturn(aResponse().withStatus(200)));
    proxy.register(
        get(urlEqualTo("/host-header")).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    testClient.get("/host-header", withHeader("Host", "my.host"));

    proxy.verifyThat(
        getRequestedFor(urlEqualTo("/host-header")).withHeader("Host", equalTo("my.host")));
    target.verifyThat(
        getRequestedFor(urlEqualTo("/host-header"))
            .withHeader("Host", equalTo("localhost:" + targetService.port())));
  }

  @Test
  public void preservesUserAgentProxyHeaderWhenSpecified() {
    init(wireMockConfig().preserveUserAgentProxyHeader(true));

    target.register(
        get(urlEqualTo("/preserve-user-agent-header")).willReturn(aResponse().withStatus(200)));
    proxy.register(
        get(urlEqualTo("/preserve-user-agent-header"))
            .willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    testClient.get("/preserve-user-agent-header", withHeader("User-Agent", "my-user-agent"));

    proxy.verifyThat(
        getRequestedFor(urlEqualTo("/preserve-user-agent-header"))
            .withHeader("User-Agent", equalTo("my-user-agent")));
    target.verifyThat(
        getRequestedFor(urlEqualTo("/preserve-user-agent-header"))
            .withHeader("User-Agent", equalTo("my-user-agent")));
  }

  @Test
  public void usesWireMockUserAgentProxyHeaderWhenPreserveUserAgentProxyHeaderNotSpecified() {
    init(wireMockConfig());

    target.register(
        get(urlEqualTo("/preserve-user-agent-header")).willReturn(aResponse().withStatus(200)));
    proxy.register(
        get(urlEqualTo("/preserve-user-agent-header"))
            .willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    testClient.get("/preserve-user-agent-header", withHeader("User-Agent", "my-user-agent"));

    proxy.verifyThat(
        getRequestedFor(urlEqualTo("/preserve-user-agent-header"))
            .withHeader("User-Agent", equalTo("my-user-agent")));
    target.verifyThat(
        getRequestedFor(urlEqualTo("/preserve-user-agent-header"))
            .withHeader("User-Agent", matching("WireMock .*")));
  }

  @Test
  public void proxiesPatchRequestsWithBody() {
    initWithDefaultConfig();

    target.register(patch(urlEqualTo("/patch")).willReturn(aResponse().withStatus(200)));
    proxy.register(
        patch(urlEqualTo("/patch")).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    testClient.patchWithBody("/patch", "Patch body", "text/plain", "utf-8");

    target.verifyThat(
        patchRequestedFor(urlEqualTo("/patch")).withRequestBody(equalTo("Patch body")));
  }

  @Test
  public void addsSpecifiedHeadersToResponse() {
    initWithDefaultConfig();

    target.register(
        get(urlEqualTo("/extra/headers"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "text/plain")
                    .withBody("Proxied content")));

    proxy.register(
        any(urlEqualTo("/extra/headers"))
            .willReturn(
                aResponse()
                    .withHeader("X-Additional-Header", "Yep")
                    .proxiedFrom(targetServiceBaseUrl)));

    WireMockResponse response = testClient.get("/extra/headers");

    assertThat(response.firstHeader("Content-Type"), is("text/plain"));
    assertThat(response.firstHeader("X-Additional-Header"), is("Yep"));
  }

  @Test
  public void doesNotDuplicateCookieHeaders() {
    initWithDefaultConfig();

    target.register(
        get(urlEqualTo("/duplicate/cookies"))
            .willReturn(aResponse().withStatus(200).withHeader("Set-Cookie", "session=1234")));
    proxy.register(
        get(urlEqualTo("/duplicate/cookies"))
            .willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    testClient.get("/duplicate/cookies");
    testClient.get("/duplicate/cookies", withHeader("Cookie", "session=1234"));

    LoggedRequest lastRequest =
        getLast(target.find(getRequestedFor(urlEqualTo("/duplicate/cookies"))));
    assertThat(lastRequest.getHeaders().getHeader("Cookie").values().size(), is(1));
  }

  @Test
  void doesNotForwardProxyAuthorizationHeaderToTheTarget() {
    initWithDefaultConfig();
    register200StubOnProxyAndTarget("/proxy-credentials");

    testClient.get(
        "/proxy-credentials",
        withHeader("Proxy-Authorization", "Basic cHJveHl1c2VyOnMzY3IzdA=="),
        withHeader("Authorization", "Bearer for-the-target"));

    LoggedRequest lastRequest =
        getLast(target.find(getRequestedFor(urlEqualTo("/proxy-credentials"))));
    assertThat(
        "Proxy-Authorization is meant for the proxy and must not reach the target",
        lastRequest.getHeaders().getHeader("Proxy-Authorization").isPresent(),
        is(false));
    assertThat(lastRequest.getHeader("Authorization"), is("Bearer for-the-target"));
  }

  @Test
  void forwardsProxyAuthorizationHeaderExplicitlyAddedByTheStub() {
    initWithDefaultConfig();
    target.register(get("/explicit-proxy-credentials").willReturn(ok()));
    proxy.register(
        get("/explicit-proxy-credentials")
            .willReturn(
                aResponse()
                    .proxiedFrom(targetServiceBaseUrl)
                    .withAdditionalRequestHeader("Proxy-Authorization", "Basic c3R1Yjp2YWx1ZQ==")));

    testClient.get("/explicit-proxy-credentials");

    LoggedRequest lastRequest =
        getLast(target.find(getRequestedFor(urlEqualTo("/explicit-proxy-credentials"))));
    assertThat(lastRequest.getHeader("Proxy-Authorization"), is("Basic c3R1Yjp2YWx1ZQ=="));
  }

  // TODO: This is passing even when it probably shouldn't - investigate
  @Test
  public void doesNotDuplicateConnectionHeader() {
    initWithDefaultConfig();
    register200StubOnProxyAndTarget("/duplicate/connection-header");

    testClient.get("/duplicate/connection-header");
    LoggedRequest lastRequest =
        getLast(target.find(getRequestedFor(urlEqualTo("/duplicate/connection-header"))));
    assertThat(lastRequest.getHeaders().getHeader("Connection").values(), hasItem("keep-alive"));
  }

  @Test
  public void acceptsSelfSignedSslCertFromProxyTarget() {
    initWithDefaultConfig();
    register200StubOnProxyAndTarget("/ssl-cert");

    assertThat(testClient.get("/ssl-cert").statusCode(), is(200));
  }

  @Test
  public void canProxyViaAForwardProxy() {
    // Set a proxy host header on the forward proxy to a random value so we can verify the request
    // that hit the target service came from the forward proxy.
    String forwardProxyHost = UUID.randomUUID().toString();
    WireMockServer forwardProxy =
        new WireMockServer(
            wireMockConfig()
                .dynamicPort()
                .enableBrowserProxying(true)
                .proxyHostHeader(forwardProxyHost));
    forwardProxy.start();
    init(wireMockConfig().proxyVia(new ProxySettings("localhost", forwardProxy.port())));

    register200StubOnProxyAndTarget("/proxy-via");

    assertThat(testClient.get("/proxy-via").statusCode(), is(200));
    List<ServeEvent> targetRequests = targetService.getAllServeEvents();
    assertThat(targetRequests, hasSize(1));
    assertThat(targetRequests.get(0).getRequest().getHeader("Host"), is(forwardProxyHost));
  }

  @Test
  void preventsProxyingToExcludedHostnameViaAForwardProxy() {
    WireMockServer forwardProxy =
        new WireMockServer(wireMockConfig().dynamicPort().enableBrowserProxying(true));
    forwardProxy.start();
    try {
      init(
          wireMockConfig()
              .proxyVia(new ProxySettings("127.0.0.1", forwardProxy.port()))
              .limitProxyTargets(NetworkAddressRules.builder().deny("localhost").build()));

      register200StubOnProxyAndTarget("/proxy-via");

      WireMockResponse response = testClient.get("/proxy-via");

      assertThat(
          response.content(),
          is("The target proxy address is denied in WireMock's configuration."));
      assertThat(targetService.getAllServeEvents(), hasSize(0));
    } finally {
      forwardProxy.stop();
    }
  }

  @Test
  void proxiesToPermittedTargetViaAForwardProxyWhenTargetRulesAreSet() {
    WireMockServer forwardProxy =
        new WireMockServer(wireMockConfig().dynamicPort().enableBrowserProxying(true));
    forwardProxy.start();
    try {
      init(
          wireMockConfig()
              .proxyVia(new ProxySettings("127.0.0.1", forwardProxy.port()))
              .limitProxyTargets(
                  NetworkAddressRules.builder().deny("10.99.99.99").deny("*.denied").build()));

      register200StubOnProxyAndTarget("/proxy-via");

      assertThat(testClient.get("/proxy-via").statusCode(), is(200));
      assertThat(targetService.getAllServeEvents(), hasSize(1));
    } finally {
      forwardProxy.stop();
    }
  }

  @Test
  public void canProxyViaAForwardProxyWithCredentials() {
    // Set a proxy host header on the forward proxy to a random value so we can verify the request
    // that hit the target service came from the forward proxy.
    String forwardProxyHost = UUID.randomUUID().toString();
    WireMockServer forwardProxy =
        new WireMockServer(
            wireMockConfig()
                .dynamicPort()
                .enableBrowserProxying(true)
                .proxyHostHeader(forwardProxyHost));
    forwardProxy.start();

    String username = UUID.randomUUID().toString();
    String password = UUID.randomUUID().toString();
    ProxySettings proxySettings = new ProxySettings("localhost", forwardProxy.port());
    proxySettings.setUsername(username);
    proxySettings.setPassword(password);
    init(wireMockConfig().proxyVia(proxySettings));

    // Reject unauthenticated requests to the forward proxy to ensure the proxied request must be
    // authenticated correctly.
    String requiredAuthHeaderValue =
        "Basic " + Base64.getEncoder().encodeToString((username + ":" + password).getBytes());
    forwardProxy.stubFor(
        any(anyUrl())
            .withHeader("Proxy-Authorization", not(equalTo(requiredAuthHeaderValue)))
            .willReturn(status(407).withHeader("Proxy-Authenticate", "Basic realm=\"whatever\"")));
    register200StubOnProxyAndTarget("/proxy-via");

    assertThat(testClient.get("/proxy-via").statusCode(), is(200));
    List<ServeEvent> targetRequests = targetService.getAllServeEvents();
    assertThat(targetRequests, hasSize(1));
    assertThat(targetRequests.get(0).getRequest().getHeader("Host"), is(forwardProxyHost));
  }

  @Test
  public void doesNotAddAcceptEncodingHeaderToProxyRequest() {
    initWithDefaultConfig();
    register200StubOnProxyAndTarget("/no-accept-encoding-header");

    testClient.get("/no-accept-encoding-header");
    LoggedRequest lastRequest =
        getLast(target.find(getRequestedFor(urlEqualTo("/no-accept-encoding-header"))));
    assertFalse(
        lastRequest.getHeaders().getHeader("Accept-Encoding").isPresent(),
        "Accept-Encoding header should not be present");
  }

  @Test
  public void passesMultipleValuesOfTheSameHeaderToTheTarget() {
    initWithDefaultConfig();
    register200StubOnProxyAndTarget("/multi-value-header");

    testClient.get(
        "/multi-value-header", withHeader("Accept", "accept1"), withHeader("Accept", "accept2"));

    LoggedRequest lastRequest =
        getLast(target.find(getRequestedFor(urlEqualTo("/multi-value-header"))));

    assertThat(lastRequest.header("Accept").values(), hasItems("accept1", "accept2"));
  }

  @Test
  public void maintainsGZippedRequest() {
    initWithDefaultConfig();

    target.register(post("/gzipped").willReturn(aResponse().withStatus(201)));
    proxy.register(post("/gzipped").willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    HttpEntity gzippedBody =
        new GzipCompressingEntity(new StringEntity("gzipped body", TEXT_PLAIN));
    testClient.post("/gzipped", gzippedBody);

    target.verifyThat(
        postRequestedFor(urlEqualTo("/gzipped"))
            .withHeader(CONTENT_ENCODING, containing("gzip"))
            .withRequestBody(equalTo("gzipped body")));
  }

  @Test
  public void contextPathsWithoutTrailingSlashesArePreserved() {
    initWithDefaultConfig();

    target.register(get("/example").willReturn(ok()));
    proxy.register(any(anyUrl()).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    WireMockResponse response =
        testClient.getViaProxy("http://localhost:" + proxyingService.port() + "/example");
    assertThat(response.statusCode(), is(200));

    target.verifyThat(1, getRequestedFor(urlEqualTo("/example")));
    target.verifyThat(0, getRequestedFor(urlEqualTo("/example/")));
  }

  @Test
  public void contextPathsWithTrailingSlashesArePreserved() {
    initWithDefaultConfig();

    target.register(get("/example/").willReturn(ok()));
    proxy.register(any(anyUrl()).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    WireMockResponse response =
        testClient.getViaProxy("http://localhost:" + proxyingService.port() + "/example/");
    assertThat(response.statusCode(), is(200));

    target.verifyThat(1, getRequestedFor(urlEqualTo("/example/")));
    target.verifyThat(0, getRequestedFor(urlEqualTo("/example")));
  }

  /**
   * NOTE: {@link org.apache.hc.core5.http.client.HttpClient} always has a / when the context path
   * is empty. This is also the behaviour of curl (see e.g. <a
   * href="https://curl.haxx.se/mail/archive-2016-08/0027.html">here</a>)
   */
  @Test
  public void clientLibrariesTendToAddTheTrailingSlashWhenTheContextPathIsEmpty() {
    initWithDefaultConfig();

    target.register(get("/").willReturn(ok()));
    proxy.register(any(anyUrl()).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    WireMockResponse responseToRequestWithoutSlash =
        testClient.getViaProxy("http://localhost:" + proxyingService.port());
    assertThat(responseToRequestWithoutSlash.statusCode(), is(200));

    WireMockResponse responseToRequestWithSlash =
        testClient.getViaProxy("http://localhost:" + proxyingService.port() + "/");
    assertThat(responseToRequestWithSlash.statusCode(), is(200));

    target.verifyThat(2, getRequestedFor(urlEqualTo("/")));
    target.verifyThat(0, getRequestedFor(urlEqualTo("")));
  }

  @Test
  public void fixedDelaysAreAddedToProxiedResponses() {
    initWithDefaultConfig();

    target.register(get("/delayed").willReturn(ok()));
    proxy.register(
        any(anyUrl())
            .willReturn(aResponse().proxiedFrom(targetServiceBaseUrl).withFixedDelay(300)));

    Stopwatch stopwatch = Stopwatch.createStarted();
    WireMockResponse response =
        testClient.getViaProxy("http://localhost:" + proxyingService.port() + "/delayed");
    stopwatch.stop();

    assertThat(response.statusCode(), is(200));
    assertThat(stopwatch.elapsed(MILLISECONDS), greaterThanOrEqualTo(300L));
  }

  @Test
  public void chunkedDribbleDelayIsAddedToProxiedResponse() {
    initWithDefaultConfig();

    target.register(get("/chunk-delayed").willReturn(ok()));
    proxy.register(
        any(anyUrl())
            .willReturn(
                aResponse().proxiedFrom(targetServiceBaseUrl).withChunkedDribbleDelay(10, 300)));

    Stopwatch stopwatch = Stopwatch.createStarted();
    WireMockResponse response =
        testClient.getViaProxy("http://localhost:" + proxyingService.port() + "/chunk-delayed");
    stopwatch.stop();

    assertThat(response.statusCode(), is(200));
    assertThat(stopwatch.elapsed(MILLISECONDS), greaterThanOrEqualTo(300L));
  }

  @Test
  public void removesPrefixFromProxyRequestWhenMatching() {
    initWithDefaultConfig();

    proxy.register(
        get("/other/service/doc/123")
            .willReturn(
                aResponse()
                    .proxiedFrom(targetServiceBaseUrl + "/approot")
                    .withProxyUrlPrefixToRemove("/other/service")));

    target.register(get("/approot/doc/123").willReturn(ok()));

    WireMockResponse response = testClient.get("/other/service/doc/123");

    assertThat(response.statusCode(), is(200));
  }

  @Test
  public void removesPrefixFromProxyRequestWhenResponseTransformersAreUsed() {
    init(wireMockConfig().templatingEnabled(true).globalTemplating(true));

    proxy.register(
        get("/other/service/doc/123")
            .willReturn(
                aResponse()
                    .proxiedFrom(targetServiceBaseUrl + "/approot")
                    .withProxyUrlPrefixToRemove("/other/service")));

    target.register(get("/approot/doc/123").willReturn(ok()));

    WireMockResponse response = testClient.get("/other/service/doc/123");

    assertThat(response.statusCode(), is(200));
  }

  @ParameterizedTest
  @ValueSource(strings = {"GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "QUERY", "BLAH"})
  void proxiesRequestBodyForAnyMethod(String method) {
    initWithDefaultConfig();

    target.register(any(anyUrl()).willReturn(ok()));

    proxy.register(any(anyUrl()).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    testClient.request(method, "/somewhere", "Proxied content");

    List<LoggedRequest> requests = target.find(anyRequestedFor(urlEqualTo("/somewhere")));
    assertThat(requests.size(), is(1));
    assertThat(requests.get(0).getMethod().getName(), is(method));
    assertThat(requests.get(0).getBodyAsString(), is("Proxied content"));
  }

  @Test
  void preventsProxyingToExcludedIpAddress() {
    init(
        wireMockConfig()
            .limitProxyTargets(
                NetworkAddressRules.builder()
                    .deny("10.1.2.3")
                    .deny("192.168.10.1-192.168.11.254")
                    .build()));

    proxy.register(proxyAllTo("https://10.1.2.3"));
    WireMockResponse response = testClient.get("/");
    assertThat(response.statusCode(), is(500));
    assertThat(
        response.content(), is("The target proxy address is denied in WireMock's configuration."));

    proxy.register(proxyAllTo("https://192.168.10.255"));
    assertThat(testClient.get("/").statusCode(), is(500));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "http://noway.wiremock.org",
        "http://NOWAY.WIREMOCK.ORG",
        "http://noway.wiremock.org."
      })
  void preventsProxyingToExcludedHostnames(String excludedTarget) {
    init(
        wireMockConfig()
            .limitProxyTargets(NetworkAddressRules.builder().deny("*.wiremock.org").build()));

    proxy.register(proxyAllTo(excludedTarget));
    assertThat(
        testClient.get("/").content(),
        is("The target proxy address is denied in WireMock's configuration."));
  }

  @Test
  void preventsProxyingToNonIncludedHostnames() {
    init(
        wireMockConfig()
            .limitProxyTargets(NetworkAddressRules.builder().allow("wiremock.org").build()));

    proxy.register(proxyAllTo("http://wiremock.io"));
    assertThat(
        testClient.get("/").content(),
        is("The target proxy address is denied in WireMock's configuration."));
  }

  @Test
  void preventsProxyingToIpResolvedFromHostname() {
    init(
        wireMockConfig()
            .limitProxyTargets(NetworkAddressRules.builder().deny("127.0.0.1").build()));

    proxy.register(proxyAllTo("http://localhost"));
    assertThat(
        testClient.get("/").content(),
        is("The target proxy address is denied in WireMock's configuration."));
  }

  @Test
  void proxyRequestWillNotTimeoutIfProxyResponseIsFastEnough() {
    init(wireMockConfig().proxyTimeout(1000));

    target.register(
        get(urlEqualTo("/proxied/resource?param=value"))
            .willReturn(
                aResponse()
                    .withFixedDelay(500)
                    .withStatus(200)
                    .withHeader("Content-Type", "text/plain")
                    .withBody("Proxied content")));

    proxy.register(
        any(urlEqualTo("/proxied/resource?param=value"))
            .atPriority(10)
            .willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    WireMockResponse response = testClient.get("/proxied/resource?param=value");

    assertThat(response.content(), is("Proxied content"));
    assertThat(response.firstHeader("Content-Type"), is("text/plain"));
  }

  @Test
  void proxyRequestWillTimeoutIfProxyResponseIsTooSlow() {
    init(wireMockConfig().proxyTimeout(1000));

    target.register(
        get(urlEqualTo("/proxied/resource?param=value"))
            .willReturn(
                aResponse()
                    .withFixedDelay(1500)
                    .withStatus(200)
                    .withHeader("Content-Type", "text/plain")
                    .withBody("Proxied content")));

    proxy.register(
        any(urlEqualTo("/proxied/resource?param=value"))
            .atPriority(10)
            .willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));

    WireMockResponse response = testClient.get("/proxied/resource?param=value");

    assertThat(
        response.content(),
        startsWith("Network failure trying to make a proxied request from WireMock"));
    assertThat(response.statusCode(), is(500));
  }

  @Test
  void multiValueResponseHeadersWithDifferentCasesAreHandledCorrectly() {
    initWithDefaultConfig();

    target.register(
        get(urlPathEqualTo("/multi-value-headers"))
            .willReturn(
                ok().withHeader("Set-Cookie", "session=1234")
                    .withHeader("set-cookie", "ads_id=5678")
                    .withHeader("SET-COOKIE", "trk=t-9987")));

    proxy.register(proxyAllTo(targetServiceBaseUrl));

    WireMockResponse response = testClient.get("/multi-value-headers");
    assertThat(response.statusCode(), is(200));

    Multimap<String, String> headers = response.headers();
    assertThat(headers.get("Set-Cookie").size(), is(3));
    assertThat(headers.get("Set-Cookie"), hasItems("session=1234", "ads_id=5678", "trk=t-9987"));
  }

  @Test
  public void proxiedFromIllegalSource() {
    initWithDefaultConfig();

    target.register(
        get(urlEqualTo("/proxied/resource?param=value"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "text/plain")
                    .withBody("Proxied content")));

    proxy.register(
        any(urlEqualTo("/proxied/resource?param=value"))
            .atPriority(10)
            .willReturn(aResponse().proxiedFrom("/not/an/absolute/url")));

    WireMockResponse response = testClient.get("/proxied/resource?param=value");

    assertThat(response.statusCode(), is(500));
    assertThat(
        response.content(),
        is("The target proxy address `/not/an/absolute/url` is not an absolute URL."));
    assertThat(response.firstHeader("Content-Type"), is("text/plain"));
  }

  @Test
  public void templatedProxiedFrom() {

    initWithDefaultConfig();

    target.register(
        get(urlEqualTo("/proxied/resource?param=value"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "text/plain")
                    .withBody("Proxied content")));

    proxy.register(
        any(urlEqualTo("/proxied/resource?param=value"))
            .atPriority(10)
            .willReturn(
                aResponse()
                    .withTransformers(ResponseTemplateTransformer.NAME)
                    .proxiedFrom("{{request.headers.X-WM-Uri}}")));

    WireMockResponse response =
        testClient.get(
            "/proxied/resource?param=value",
            TestHttpHeader.withHeader("X-WM-Uri", targetServiceBaseUrl));

    assertThat(response.content(), is("Proxied content"));
    assertThat(response.firstHeader("Content-Type"), is("text/plain"));
  }

  @Test
  public void templatedProxiedFromWithIllegalTemplatedSource() {
    initWithDefaultConfig();

    target.register(
        get(urlEqualTo("/proxied/resource?param=value"))
            .willReturn(
                aResponse()
                    .withStatus(200)
                    .withHeader("Content-Type", "text/plain")
                    .withBody("Proxied content")));

    proxy.register(
        any(urlEqualTo("/proxied/resource?param=value"))
            .atPriority(10)
            .willReturn(
                aResponse()
                    .withTransformers(ResponseTemplateTransformer.NAME)
                    .proxiedFrom("{{request.headers.X-WM-Uri}}")));

    WireMockResponse response =
        testClient.get(
            "/proxied/resource?param=value",
            TestHttpHeader.withHeader("X-WM-Uri", "/not/an/absolute/url"));

    assertThat(response.statusCode(), is(500));
    assertThat(
        response.content(),
        is("The target proxy address `/not/an/absolute/url` is not an absolute URL."));
    assertThat(response.firstHeader("Content-Type"), is("text/plain"));
  }

  @Test
  public void requestLogFlagsProxiedResponses() {
    initWithDefaultConfig();

    target.register(any(anyUrl()).willReturn(ok("Proxied content")));

    proxy.register(
        any(urlEqualTo("/proxied")).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));
    proxy.register(any(urlEqualTo("/not-proxied")).willReturn(ok("Un-proxied content")));

    WireMockResponse proxiedResponse = testClient.get("/proxied");
    assertThat(proxiedResponse.statusCode(), is(200));
    assertThat(proxiedResponse.content(), is("Proxied content"));

    var serveEvents = proxy.getServeEvents();
    assertThat(serveEvents.size(), is(1));
    assertThat(serveEvents.get(0).getResponse().getBodyAsString(), is("Proxied content"));
    assertThat(serveEvents.get(0).getResponse().isFromProxy(), is(true));

    proxy.resetRequests();
    WireMockResponse unProxiedResponse = testClient.get("/not-proxied");
    assertThat(unProxiedResponse.statusCode(), is(200));
    assertThat(unProxiedResponse.content(), is("Un-proxied content"));

    serveEvents = proxy.getServeEvents();
    assertThat(serveEvents.size(), is(1));
    assertThat(serveEvents.get(0).getResponse().getBodyAsString(), is("Un-proxied content"));
    assertThat(serveEvents.get(0).getResponse().isFromProxy(), is(false));
  }

  private void register200StubOnProxyAndTarget(String url) {
    target.register(get(urlEqualTo(url)).willReturn(aResponse().withStatus(200)));
    proxy.register(get(urlEqualTo(url)).willReturn(aResponse().proxiedFrom(targetServiceBaseUrl)));
  }
}
