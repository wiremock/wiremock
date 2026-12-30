/*
 * Copyright (C) 2022-2026 Thomas Akehurst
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

import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.wiremock.annotations.Beta;

@Beta(justification = "Externalized State API: https://github.com/wiremock/wiremock/issues/2144")
public class InMemoryRequestJournalStore implements RequestJournalStore {

  private final Integer maxEntries;
  private final Deque<UUID> deque = new ConcurrentLinkedDeque<>();
  private final Map<UUID, ServeEvent> serveEvents = new ConcurrentHashMap<>();

  // Bounded journals count receipts, including duplicate IDs, without walking the deque.
  private long entryCount;

  public InMemoryRequestJournalStore(@Nullable Integer maxEntries) {
    if (maxEntries != null && maxEntries < 0) {
      throw new IllegalArgumentException(
          "Maximum number of entries of journal must be greater than zero");
    }
    this.maxEntries = maxEntries;
  }

  @Override
  public void add(ServeEvent event) {
    if (maxEntries == null) {
      record(event);
      return;
    }

    // Check the limit and evict under the same lock as other membership changes.
    // Reads and request completions can still proceed concurrently.
    synchronized (this) {
      record(event);
      entryCount++;
      if (entryCount <= maxEntries) {
        return;
      }

      UUID oldest = deque.removeLast();
      // Only look for another occurrence if the journal contains repeated IDs.
      if (entryCount == serveEvents.size() || !deque.contains(oldest)) {
        serveEvents.remove(oldest);
      }
      entryCount--;
    }
  }

  private void record(ServeEvent event) {
    UUID id = event.getId();
    serveEvents.put(id, event);
    deque.addFirst(id);
  }

  @Override
  public Stream<ServeEvent> getAll() {
    return deque.stream().map(serveEvents::get).filter(Objects::nonNull);
  }

  @Override
  public Stream<UUID> getAllKeys() {
    return getAll().map(ServeEvent::getId);
  }

  @Override
  public Optional<ServeEvent> get(UUID id) {
    return Optional.ofNullable(serveEvents.get(id));
  }

  @Override
  public void put(UUID id, ServeEvent event) {
    // A request can finish after its journal entry has been removed.
    serveEvents.replace(id, event);
  }

  @Override
  public synchronized void remove(UUID id) {
    boolean removed = deque.removeIf(id::equals);
    if (removed && maxEntries != null) {
      entryCount = deque.size();
    }
    serveEvents.remove(id);
  }

  @Override
  public synchronized void clear() {
    deque.clear();
    serveEvents.clear();
    entryCount = 0;
  }
}
