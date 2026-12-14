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
package com.github.tomakehurst.wiremock;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class EntityDataStoreAcceptanceTest {

  @TempDir Path tempDir;

  private WireMockServer wireMockServer;
  private WireMockTestClient testClient;

  @BeforeEach
  void init() throws IOException {
    Path root = Files.createDirectories(tempDir.resolve("wiremock-root"));
    Files.createDirectories(root.resolve("__files"));
    Files.writeString(root.resolve("__files/inside.txt"), "inside the root");
    Path outside = Files.createDirectories(tempDir.resolve("outside"));
    Files.writeString(outside.resolve("secret.txt"), "outside the root");

    wireMockServer =
        new WireMockServer(
            wireMockConfig().dynamicPort().usingFilesUnderDirectory(root.toString()));
    wireMockServer.start();
    testClient = new WireMockTestClient(wireMockServer.port());
  }

  @AfterEach
  void stopWireMock() {
    wireMockServer.stop();
  }

  @Test
  void servesBodyFromDataStoreUnderRoot() {
    stubWithDataStoreBody("/inside", "__files", "inside.txt");

    WireMockResponse response = testClient.get("/inside");

    assertThat(response.statusCode(), is(200));
    assertThat(response.content(), is("inside the root"));
  }

  @Test
  void refusesToServeBodyFromDataStoreOutsideRoot() {
    stubWithDataStoreBody("/outside", "../outside", "secret.txt");

    WireMockResponse response = testClient.get("/outside");

    assertThat(response.statusCode(), is(500));
    assertThat(response.content(), not(containsString("outside the root")));
  }

  private void stubWithDataStoreBody(String url, String dataStore, String dataRef) {
    WireMockResponse response =
        testClient.postJson(
            "/__admin/mappings",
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
}
