/*
 * Copyright (C) 2026 Thomas Akehurst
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

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.Options;
import com.github.tomakehurst.wiremock.http.AdminRequestHandler;
import com.github.tomakehurst.wiremock.http.StubRequestHandler;
import com.github.tomakehurst.wiremock.message.MessageStubRequestHandler;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.jetty.server.Connector;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.util.thread.QueuedThreadPool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class BrowserProxyConnectorBindAddressTest {

  private final List<ServerConnector> connectors = new ArrayList<>();
  private WireMockServer wireMockServer;

  @AfterEach
  void stop() {
    wireMockServer.stop();
  }

  @Test
  void noConnectorListensBeyondLoopbackWhenBoundToLoopbackWithBrowserProxyingEnabled()
      throws UnknownHostException {
    wireMockServer =
        new WireMockServer(
            wireMockConfig()
                .bindAddress("127.0.0.1")
                .dynamicPort()
                .enableBrowserProxying(true)
                .httpServerFactory(ConnectorExposingHttpServer::new));
    wireMockServer.start();

    assertThat("HTTP and browser proxy connectors expected", connectors.size(), is(2));
    for (ServerConnector connector : connectors) {
      assertThat(
          "A connector with no host listens on all interfaces: " + connector,
          connector.getHost(),
          notNullValue());
      assertThat(
          connector + " should only listen on a loopback address",
          InetAddress.getByName(connector.getHost()).isLoopbackAddress(),
          is(true));
    }
  }

  private class ConnectorExposingHttpServer extends Jetty12HttpServer {

    ConnectorExposingHttpServer(
        Options options,
        AdminRequestHandler adminRequestHandler,
        StubRequestHandler stubRequestHandler,
        MessageStubRequestHandler messageStubRequestHandler) {
      super(
          options,
          adminRequestHandler,
          stubRequestHandler,
          JettySettings.Builder.aJettySettings().build(),
          new QueuedThreadPool(options.containerThreads()),
          messageStubRequestHandler);
      for (Connector connector : jettyServer.getConnectors()) {
        connectors.add((ServerConnector) connector);
      }
    }
  }
}
