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
package com.github.tomakehurst.wiremock.admin.model;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.http.RequestMethod.GET;
import static com.github.tomakehurst.wiremock.matching.MockRequest.mockRequest;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;

import com.github.tomakehurst.wiremock.common.Timing;
import com.github.tomakehurst.wiremock.http.ResponseDefinition;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.util.List;
import java.util.concurrent.LinkedBlockingDeque;
import org.junit.jupiter.api.Test;

class ServeEventQueryTest {

  @Test
  void returnsOnlyServeEventsMatchingTheRequestedStubMapping() {
    StubMapping wanted = get("/wanted").willReturn(ok()).build();
    StubMapping other = get("/other").willReturn(ok()).build();

    ServeEvent wantedEvent = matchedServeEvent("/wanted", wanted);
    ServeEvent otherEvent = matchedServeEvent("/other", other);

    List<ServeEvent> result =
        ServeEventQuery.forStubMapping(wanted).filter(List.of(wantedEvent, otherEvent));

    assertThat(result, contains(wantedEvent));
  }

  @Test
  void ignoresMatchedServeEventsWithNoStubMappingWhenFilteringByStubMapping() {
    StubMapping wanted = get("/wanted").willReturn(ok()).build();

    // A StubRequestFilter that stops with a response produces a matched
    // ServeEvent with no stub mapping
    ServeEvent filterStoppedEvent = matchedServeEvent("/filtered", null);
    ServeEvent wantedEvent = matchedServeEvent("/wanted", wanted);

    List<ServeEvent> result =
        ServeEventQuery.forStubMapping(wanted).filter(List.of(filterStoppedEvent, wantedEvent));

    assertThat(result, contains(wantedEvent));
  }

  private static ServeEvent matchedServeEvent(String url, StubMapping stubMapping) {
    return new ServeEvent(
        null,
        LoggedRequest.createFrom(mockRequest().method(GET).url(url)),
        stubMapping,
        ResponseDefinition.ok(),
        null,
        false,
        Timing.UNTIMED,
        new LinkedBlockingDeque<>());
  }
}
