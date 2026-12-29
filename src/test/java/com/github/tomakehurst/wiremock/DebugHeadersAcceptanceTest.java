/*
 * Copyright (C) 2018-2026 Thomas Akehurst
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

import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

public class DebugHeadersAcceptanceTest extends AcceptanceTestBase {

  @Test
  public void returnsMatchedStubIdHeaderWhenStubMatched() {
    UUID stubId = UUID.randomUUID();
    wireMockServer.stubFor(get("/the-match").withId(stubId).willReturn(ok()));

    WireMockResponse response = testClient.get("/the-match");

    assertThat(response.firstHeader("Matched-Stub-Id"), is(stubId.toString()));
    assertThat(response.firstHeader("Matched-Stub-Name"), nullValue());
  }

  @Test
  public void returnsMatchedStubNameHeaderWhenNamedStubMatched() {
    UUID stubId = UUID.randomUUID();
    String name = "My Stub";

    wireMockServer.stubFor(get("/the-match").withId(stubId).withName(name).willReturn(ok()));

    WireMockResponse response = testClient.get("/the-match");

    assertThat(response.firstHeader("Matched-Stub-Id"), is(stubId.toString()));
    assertThat(response.firstHeader("Matched-Stub-Name"), is(name));
  }

  @Test
  public void doesNotReturnEitherHeaderIfNoStubMatched() {
    WireMockResponse response = testClient.get("/the-non-match");

    assertThat(response.firstHeader("Matched-Stub-Id"), nullValue());
    assertThat(response.firstHeader("Matched-Stub-Name"), nullValue());
  }

  @Test
  public void nonAsciiCharactersAreReplacedByQuestionMarksInStubNameHeader() {
    wireMockServer.stubFor(any(anyUrl()).withName("start Запрос ?? åéã end").willReturn(ok()));

    WireMockResponse response = testClient.get("/the-match");
    assertThat(response.firstHeader("Matched-Stub-Name"), is("start ?????? ?? ??? end"));
  }

  @Nested
  class MatchedStubHeadersDisabled {

    @RegisterExtension
    public WireMockExtension wm =
        WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort().matchedStubHeadersDisabled(true))
            .build();

    @Test
    public void doesNotReturnEitherHeaderWhenDisabled() {
      wm.stubFor(get("/the-match").withName("My Stub").willReturn(ok()));

      WireMockResponse response = new WireMockTestClient(wm.getPort()).get("/the-match");

      assertThat(response.statusCode(), is(200));
      assertThat(response.firstHeader("Matched-Stub-Id"), nullValue());
      assertThat(response.firstHeader("Matched-Stub-Name"), nullValue());
    }
  }
}
