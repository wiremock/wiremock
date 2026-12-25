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

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.github.tomakehurst.wiremock.testsupport.TestFiles.defaultTestFilesRoot;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.stubbing.SubEvent;
import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

public class MissingBodyFileAcceptanceTest {

  @Nested
  public class NotFoundEnabled {

    @RegisterExtension
    public WireMockExtension wm =
        WireMockExtension.newInstance()
            .options(
                wireMockConfig()
                    .dynamicPort()
                    .withRootDirectory(defaultTestFilesRoot())
                    .notFoundOnMissingBodyFile(true))
            .build();

    WireMockTestClient testClient;

    @BeforeEach
    public void init() {
      testClient = new WireMockTestClient(wm.getPort());
    }

    @Test
    public void returnsNotFoundWhenBodyFileDoesNotExist() {
      wm.stubFor(
          get(urlEqualTo("/missing")).willReturn(aResponse().withBodyFile("does-not-exist.json")));

      WireMockResponse response = testClient.get("/missing");

      assertThat(response.statusCode(), is(404));
      assertThat(response.content(), is(""));
    }

    @Test
    public void returnsStubbedResponseWhenBodyFileExists() {
      wm.stubFor(
          get(urlEqualTo("/present"))
              .willReturn(aResponse().withStatus(200).withBodyFile("plain-example.txt")));

      WireMockResponse response = testClient.get("/present");

      assertThat(response.statusCode(), is(200));
      assertThat(response.content(), is("Some example test from a file"));
    }

    @Test
    public void returnsNotFoundWhenTemplatedBodyFileDoesNotExist() {
      stubTemplatedLookup();

      WireMockResponse response = testClient.get("/lookup/999");

      assertThat(response.statusCode(), is(404));
    }

    @Test
    public void returnsTemplatedBodyWhenTemplatedBodyFileExists() {
      stubTemplatedLookup();

      WireMockResponse response = testClient.get("/lookup/1");

      assertThat(response.statusCode(), is(200));
      assertThat(response.content(), is("lookup"));
    }

    @Test
    public void recordsWarningSubEventWhenBodyFileDoesNotExist() {
      wm.stubFor(
          get(urlEqualTo("/missing")).willReturn(aResponse().withBodyFile("does-not-exist.json")));

      testClient.get("/missing");

      SubEvent subEvent = wm.getAllServeEvents().get(0).getSubEvents().stream().findFirst().get();
      assertThat(subEvent.getType(), is(SubEvent.WARNING));
      assertThat(subEvent.getData().get("message"), is("Body file not found: does-not-exist.json"));
    }

    private void stubTemplatedLookup() {
      wm.stubFor(
          get(urlPathMatching("/lookup/.*"))
              .willReturn(
                  aResponse()
                      .withStatus(200)
                      .withBodyFile("templated-example-{{request.path.[1]}}.txt")
                      .withTransformers("response-template")));
    }
  }

  @Nested
  public class NotFoundDisabledByDefault {

    @RegisterExtension
    public WireMockExtension wm =
        WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().withRootDirectory(defaultTestFilesRoot()))
            .build();

    WireMockTestClient testClient;

    @BeforeEach
    public void init() {
      testClient = new WireMockTestClient(wm.getPort());
    }

    @Test
    public void returnsServerErrorWhenBodyFileDoesNotExist() {
      wm.stubFor(
          get(urlEqualTo("/missing")).willReturn(aResponse().withBodyFile("does-not-exist.json")));

      WireMockResponse response = testClient.get("/missing");

      assertThat(response.statusCode(), is(500));
    }

    @Test
    public void returnsServerErrorWhenTemplatedBodyFileDoesNotExist() {
      wm.stubFor(
          get(urlPathMatching("/lookup/.*"))
              .willReturn(
                  aResponse()
                      .withBodyFile("templated-example-{{request.path.[1]}}.txt")
                      .withTransformers("response-template")));

      WireMockResponse response = testClient.get("/lookup/999");

      assertThat(response.statusCode(), is(500));
    }
  }
}
