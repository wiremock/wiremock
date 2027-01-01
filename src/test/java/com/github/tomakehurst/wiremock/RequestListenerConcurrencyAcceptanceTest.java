/*
 * Copyright (C) 2027 Thomas Akehurst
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

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import com.github.tomakehurst.wiremock.http.RequestListener;
import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

public class RequestListenerConcurrencyAcceptanceTest {

  private final WireMockServer wireMockServer = new WireMockServer(wireMockConfig().dynamicPort());

  @AfterEach
  void stopServer() {
    wireMockServer.stop();
  }

  @Test
  void listenerCanBeAddedWhileARequestIsBeingServed() {
    wireMockServer.start();
    WireMockTestClient testClient = new WireMockTestClient(wireMockServer.port());
    AtomicInteger addedListenerCalls = new AtomicInteger();
    RequestListener addedListener = (request, response) -> addedListenerCalls.incrementAndGet();

    wireMockServer.stubFor(get(urlEqualTo("/listened")).willReturn(ok("stub body")));
    wireMockServer.addMockServiceRequestListener(
        (request, response) ->
            CompletableFuture.runAsync(
                    () -> wireMockServer.addMockServiceRequestListener(addedListener))
                .orTimeout(10, SECONDS)
                .join());

    WireMockResponse response = testClient.get("/listened");
    assertThat(response.content(), response.statusCode(), is(200));
    assertThat(response.content(), is("stub body"));
    assertThat(addedListenerCalls.get(), is(0));
    wireMockServer.verify(1, getRequestedFor(urlEqualTo("/listened")));

    assertThat(testClient.get("/listened").statusCode(), is(200));
    assertThat(addedListenerCalls.get(), is(1));
  }
}
