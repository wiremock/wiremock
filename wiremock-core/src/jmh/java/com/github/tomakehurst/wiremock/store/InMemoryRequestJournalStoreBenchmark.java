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
package com.github.tomakehurst.wiremock.store;

import static com.github.tomakehurst.wiremock.http.RequestMethod.GET;

import com.github.tomakehurst.wiremock.http.ImmutableRequest;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 4, time = 1)
@Measurement(iterations = 6, time = 1)
@Fork(2)
public class InMemoryRequestJournalStoreBenchmark {
  @Param({"100", "10000"})
  public int capacity;

  private InMemoryRequestJournalStore store;
  private ImmutableRequest request;
  private ServeEvent oldest;

  @Setup
  public void setup() {
    request =
        ImmutableRequest.create()
            .withAbsoluteUrl("http://localhost/items")
            .withMethod(GET)
            .withProtocol("HTTP/1.1")
            .withClientIp("127.0.0.1")
            .build();
    store = new InMemoryRequestJournalStore(capacity);
    oldest = ServeEvent.of(request);
    store.add(oldest);
    for (int i = 1; i < capacity; i++) {
      store.add(ServeEvent.of(request));
    }
  }

  @Benchmark
  public void recordRequest() {
    ServeEvent event = ServeEvent.of(request);
    store.add(event);
    store.put(event.getId(), event);
  }

  @Benchmark
  public void completeOldestRequest() {
    store.put(oldest.getId(), oldest);
  }
}
