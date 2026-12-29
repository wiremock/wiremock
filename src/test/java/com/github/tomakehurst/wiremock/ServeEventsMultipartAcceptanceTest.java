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

import static com.github.tomakehurst.wiremock.client.WireMock.getAllServeEvents;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.testsupport.MultipartBody.part;
import static java.util.Collections.singletonList;
import static org.apache.hc.core5.http.ContentType.TEXT_PLAIN;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;

import com.github.tomakehurst.wiremock.http.Request;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import com.toomuchcoding.jsonassert.JsonAssertion;
import com.toomuchcoding.jsonassert.JsonVerifiable;
import java.util.List;
import org.junit.jupiter.api.Test;

// https://github.com/wiremock/wiremock/issues/2906
public class ServeEventsMultipartAcceptanceTest extends AcceptanceTestBase {

  @Test
  public void serveEventsReturnedByClientIncludeMultipartParts() {
    stubFor(post("/multipart").willReturn(ok()));

    testClient.postWithMultiparts("/multipart", singletonList(part("foo-1", "Foo", TEXT_PLAIN)));

    List<ServeEvent> serveEvents = getAllServeEvents();

    assertThat(serveEvents, hasSize(1));
    assertThat(serveEvents.get(0).getRequest().isMultipart(), is(true));

    Request.Part part = serveEvents.get(0).getRequest().getParts().iterator().next();
    assertThat(part.getName(), is("foo-1"));
    assertThat(part.getBody().asString(), is("Foo"));
  }

  @Test
  public void loggedRequestJsonIncludesMultiparts() {
    stubFor(post("/multipart").willReturn(ok()));

    testClient.postWithMultiparts("/multipart", singletonList(part("bar-2", "Bar", TEXT_PLAIN)));

    WireMockResponse response = testClient.get("/__admin/requests");

    JsonVerifiable check = JsonAssertion.assertThat(response.content());
    check.field("requests").elementWithIndex(0).field("request").field("multiparts").hasSize(1);
    check
        .field("requests")
        .elementWithIndex(0)
        .field("request")
        .field("multiparts")
        .elementWithIndex(0)
        .field("name")
        .isEqualTo("bar-2");
  }
}
