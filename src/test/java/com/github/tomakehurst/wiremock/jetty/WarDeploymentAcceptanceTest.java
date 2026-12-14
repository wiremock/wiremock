/*
 * Copyright (C) 2012-2026 Thomas Akehurst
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

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.testsupport.TestFiles.sampleWarRootDir;
import static java.net.HttpURLConnection.HTTP_OK;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.fail;

import com.github.tomakehurst.wiremock.client.VerificationException;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.testsupport.Network;
import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import org.eclipse.jetty.ee11.webapp.WebAppContext;
import org.eclipse.jetty.server.Server;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class WarDeploymentAcceptanceTest {

  private Server jetty;

  private WireMockTestClient testClient;

  @BeforeEach
  public void init() throws Exception {
    String webAppRootPath = sampleWarRootDir() + "/src/main/webapp";
    WebAppContext context = new WebAppContext(webAppRootPath, "/wiremock");

    int port = attemptToStartOnRandomPort(context);

    WireMock.configureFor("localhost", port, "/wiremock");
    testClient = new WireMockTestClient(port);
  }

  private int attemptToStartOnRandomPort(WebAppContext context) throws Exception {
    int port;

    int attemptsRemaining = 3;
    while (true) {
      port = Network.findFreePort();
      jetty = new Server(port);
      jetty.setHandler(context);
      try {
        jetty.start();
        break;
      } catch (Exception e) {
        attemptsRemaining--;
        if (attemptsRemaining > 0) {
          continue;
        }

        throw e;
      }
    }
    return port;
  }

  @AfterEach
  public void cleanup() throws Exception {
    jetty.stop();
    WireMock.configure();
  }

  @Test
  public void servesBakedInStubResponse() {
    WireMockResponse response = testClient.get("/wiremock/api/mytest");
    assertThat(response.content(), containsString("YES"));
  }

  @Test
  public void acceptsAndReturnsStubMapping() {
    givenThat(
        get(urlEqualTo("/war/stub"))
            .willReturn(aResponse().withStatus(HTTP_OK).withBody("War stub OK")));

    assertThat(testClient.get("/wiremock/war/stub").content(), is("War stub OK"));
  }

  @Test
  public void servesBodyFromDataStoreUnderFileSourceRoot() {
    stubWithDataStoreBody("/war/data-store/inside", "__files", "mytest.json");

    WireMockResponse response = testClient.get("/wiremock/war/data-store/inside");

    assertThat(response.statusCode(), is(200));
    assertThat(response.content(), containsString("YES"));
  }

  @Test
  public void refusesToServeBodyFromDataStoreOutsideFileSourceRoot() {
    stubWithDataStoreBody("/war/data-store/outside", "..", "web.xml");

    WireMockResponse response = testClient.get("/wiremock/war/data-store/outside");

    assertThat(response.statusCode(), is(500));
    assertThat(response.content(), not(containsString("<web-app")));
  }

  private void stubWithDataStoreBody(String url, String dataStore, String dataRef) {
    WireMockResponse response =
        testClient.postJson(
            "/wiremock/__admin/mappings",
            // language=json
            """
            {
              "request": {
                "method": "GET",
                "urlPath": "%s"
              },
              "response": {
                "status": 200,
                "body": {
                  "dataStore": "%s",
                  "dataRef": "%s"
                }
              }
            }
            """
                .formatted(url, dataStore, dataRef));
    assertThat(response.statusCode(), is(201));
  }

  @Test
  public void tryingToShutDownGives500() {
    try {
      shutdownServer();
      fail("Expected a VerificationException");
    } catch (VerificationException e) {
      assertThat(e.getMessage(), containsString("500"));
    }
  }

  @Test
  public void tryingToSaveMappingsGives500() {
    try {
      saveAllMappings();
      fail("Expected a VerificationException");
    } catch (VerificationException e) {
      assertThat(e.getMessage(), containsString("500"));
    }
  }
}
