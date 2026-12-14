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
package com.github.tomakehurst.wiremock.jetty12;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.BasicCredentials;
import com.github.tomakehurst.wiremock.client.WireMock;
import java.io.IOException;
import java.net.Socket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AdminHttpsRequirementTest {

  private WireMockServer server;
  private WireMock goodClient;

  @AfterEach
  void stopServer() {
    server.stop();
  }

  @Test
  void permitsAdminApiAccessOverHttpsWhenHttpsIsRequired() {
    server =
        new WireMockServer(
            wireMockConfig()
                .dynamicPort()
                .dynamicHttpsPort()
                .basicAdminAuthenticator("user", "password")
                .requireHttpsForAdminApi());
    server.start();

    goodClient =
        WireMock.create()
            .port(server.httpsPort())
            .https()
            .basicAuthenticator("user", "password")
            .build();

    assertDoesNotThrow(() -> goodClient.getServeEvents());
  }

  @Test
  void requiringHttpsOnAdminApiIsNotSatisfiedByHttpsSchemeInRequestLineOverPlainHttp()
      throws IOException {
    server =
        new WireMockServer(
            wireMockConfig()
                .dynamicPort()
                .dynamicHttpsPort()
                .basicAdminAuthenticator("user", "password")
                .requireHttpsForAdminApi());
    server.start();
    String authHeader = new BasicCredentials("user", "password").asAuthorizationHeaderValue();

    String rawResponse;
    try (Socket socket = new Socket("localhost", server.port())) {
      String rawRequest =
          "GET https://localhost:"
              + server.port()
              + "/__admin/requests HTTP/1.1\r\n"
              + "Host: localhost:"
              + server.port()
              + "\r\n"
              + "Authorization: "
              + authHeader
              + "\r\n"
              + "Connection: close\r\n\r\n";
      socket.getOutputStream().write(rawRequest.getBytes(UTF_8));
      socket.getOutputStream().flush();
      rawResponse = new String(socket.getInputStream().readAllBytes(), UTF_8);
    }

    assertThat(rawResponse, startsWith("HTTP/1.1 403"));
    assertThat(rawResponse, containsString("HTTPS is required for accessing the admin API"));
  }
}
