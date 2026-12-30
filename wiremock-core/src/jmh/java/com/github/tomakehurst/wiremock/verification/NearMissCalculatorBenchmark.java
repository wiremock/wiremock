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
package com.github.tomakehurst.wiremock.verification;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.http.RequestMethod.GET;
import static com.github.tomakehurst.wiremock.matching.RequestPatternBuilder.newRequestPattern;

import com.github.tomakehurst.wiremock.http.ImmutableRequest;
import com.github.tomakehurst.wiremock.matching.RequestPattern;
import com.github.tomakehurst.wiremock.stubbing.InMemoryScenarios;
import com.github.tomakehurst.wiremock.stubbing.InMemoryStubMappings;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 4, time = 1)
@Measurement(iterations = 6, time = 1)
@Fork(2)
public class NearMissCalculatorBenchmark {
  @Param({"10", "1000", "10000"})
  public int candidates;

  private NearMissCalculator calculator;
  private LoggedRequest request;
  private RequestPattern pattern;

  @Setup
  public void setup() {
    var mappings = new InMemoryStubMappings();
    var journal = new InMemoryRequestJournal(null, Map.of());
    for (int i = 0; i < candidates; i++) {
      String path = "/items/" + i;
      mappings.addMapping(get(urlEqualTo(path)).willReturn(ok()).build());
      journal.requestReceived(ServeEvent.of(requestFor(path)));
    }

    calculator = new NearMissCalculator(mappings, journal, new InMemoryScenarios());
    request = requestFor("/items/123x");
    pattern = newRequestPattern(GET, urlEqualTo("/items/123x")).build();
  }

  private static LoggedRequest requestFor(String path) {
    return LoggedRequest.createFrom(
        ImmutableRequest.create()
            .withAbsoluteUrl("http://localhost" + path)
            .withMethod(GET)
            .withProtocol("HTTP/1.1")
            .withClientIp("127.0.0.1")
            .build());
  }

  @Benchmark
  public List<NearMiss> findNearestStubs() {
    return calculator.findNearestTo(request);
  }

  @Benchmark
  public List<NearMiss> findNearestRequests() {
    return calculator.findNearestTo(pattern);
  }
}
