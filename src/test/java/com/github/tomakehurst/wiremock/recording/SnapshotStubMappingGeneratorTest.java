/*
 * Copyright (C) 2017-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock.recording;

import static com.github.tomakehurst.wiremock.common.Limit.UNLIMITED;
import static com.github.tomakehurst.wiremock.matching.RequestPatternBuilder.newRequestPattern;
import static com.github.tomakehurst.wiremock.testsupport.MockRequestBuilder.aRequest;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import com.github.tomakehurst.wiremock.common.Metadata;
import com.github.tomakehurst.wiremock.common.Timing;
import com.github.tomakehurst.wiremock.http.LoggedResponse;
import com.github.tomakehurst.wiremock.http.Request;
import com.github.tomakehurst.wiremock.http.Response;
import com.github.tomakehurst.wiremock.http.ResponseDefinition;
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import java.util.Map;
import java.util.concurrent.LinkedBlockingDeque;
import org.junit.jupiter.api.Test;

public class SnapshotStubMappingGeneratorTest {
  @Test
  public void apply() {
    final RequestPatternBuilder requestPatternBuilder = newRequestPattern().withUrl("/foo");
    final ResponseDefinition responseDefinition = ResponseDefinition.ok();

    SnapshotStubMappingGenerator stubMappingTransformer =
        new SnapshotStubMappingGenerator(
            requestPatternTransformer(requestPatternBuilder),
            responseDefinitionTransformer(responseDefinition),
            true);

    StubMapping actual = stubMappingTransformer.apply(serveEvent());

    StubMapping expected =
        StubMapping.builder()
            .setRequest(requestPatternBuilder.build())
            .setResponse(responseDefinition)
            .setId(actual.getId())
            .setName("")
            .setMetadata(
                new Metadata(
                    Map.of(
                        "wiremock",
                        Map.of(
                            "originatingRequest",
                            Map.of("absoluteUrl", "http://localhost:8080/")))))
            .setPersistent(true)
            .build();

    assertThat(actual, is(expected));
  }

  @Test
  public void applyWithStrangePathAndCheckSanitizedState() {
    final RequestPatternBuilder requestPatternBuilder =
        newRequestPattern().withUrl("hello_1_2_3___ace--ace___and");
    final ResponseDefinition responseDefinition = ResponseDefinition.ok();

    SnapshotStubMappingGenerator stubMappingTransformer =
        new SnapshotStubMappingGenerator(
            requestPatternTransformer(requestPatternBuilder),
            responseDefinitionTransformer(responseDefinition),
            false);

    ServeEvent event = serveEventWithPath("/hello/1/2/3__!/ẮČĖ--ace/¥$$/$/and/¿?");
    StubMapping actual = stubMappingTransformer.apply(event);

    StubMapping expected =
        StubMapping.builder()
            .setRequest(requestPatternBuilder.build())
            .setResponse(responseDefinition)
            .setId(actual.getId())
            .setName("hello_1_2_3___ace--ace___and")
            .setMetadata(
                new Metadata(
                    Map.of(
                        "wiremock",
                        Map.of(
                            "originatingRequest",
                            Map.of("absoluteUrl", event.getRequest().getAbsoluteUrl())))))
            .build();

    assertThat(actual, is(expected));
  }

  @Test
  public void omitsOriginatingRequestWhenTheJournalEntryHasNoAbsoluteUrl() {
    ServeEvent event = serveEvent();
    LoggedRequest request = event.getRequest().transform(builder -> builder.withAbsoluteUrl(null));
    SnapshotStubMappingGenerator generator =
        new SnapshotStubMappingGenerator(Map.of(), null, false);

    assertThat(generator.apply(event.withRequest(request)).getMetadata(), is(new Metadata()));
  }

  private static RequestPatternTransformer requestPatternTransformer(
      final RequestPatternBuilder requestPatternBuilder) {
    return new RequestPatternTransformer(null, null) {
      @Override
      public RequestPatternBuilder apply(Request request) {
        return requestPatternBuilder;
      }
    };
  }

  private static LoggedResponseDefinitionTransformer responseDefinitionTransformer(
      final ResponseDefinition responseDefinition) {
    return new LoggedResponseDefinitionTransformer() {
      @Override
      public ResponseDefinition apply(LoggedResponse response) {
        return responseDefinition;
      }
    };
  }

  private static ServeEvent serveEventWithPath(String path) {
    return ServeEvent.of(LoggedRequest.createFrom(aRequest().withUrl(path).build()));
  }

  private static ServeEvent serveEvent() {
    return new ServeEvent(
        null,
        LoggedRequest.createFrom(aRequest().build()),
        null,
        null,
        LoggedResponse.from(Response.notConfigured(), UNLIMITED),
        false,
        Timing.UNTIMED,
        new LinkedBlockingDeque<>());
  }
}
