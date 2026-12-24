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
package com.github.tomakehurst.wiremock.stubbing;

import static com.github.tomakehurst.wiremock.common.ParameterUtils.getFirstNonNull;
import static java.util.Objects.requireNonNull;

import com.github.tomakehurst.wiremock.common.Pair;
import com.github.tomakehurst.wiremock.common.Prioritisable;
import com.github.tomakehurst.wiremock.http.Request;
import com.github.tomakehurst.wiremock.matching.RequestMatcherExtension;
import com.github.tomakehurst.wiremock.message.MessageStubMapping;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

public class InMemoryDerivedStubLayers implements DerivedStubLayers {

  private static final String UNGROUPED = "\u0000ungrouped";

  private final Scenarios scenarios;
  private final Map<String, Map<String, Group>> layers = new LinkedHashMap<>();
  private long insertionCounter = 0;
  private volatile Snapshot snapshot = Snapshot.EMPTY;

  public InMemoryDerivedStubLayers(Scenarios scenarios) {
    this.scenarios = scenarios;
  }

  @Override
  public DerivedStubLayer layer(String source) {
    return new Layer(requireNonNull(source, "source"));
  }

  public boolean hasStubMappings() {
    return !snapshot.stubs.isEmpty();
  }

  public List<StubMapping> getStubMappings() {
    return snapshot.stubs;
  }

  public Optional<StubMapping> getStubMapping(UUID id) {
    return id == null ? Optional.empty() : Optional.ofNullable(snapshot.stubsById.get(id));
  }

  public Optional<String> sourceOfStubMapping(UUID id) {
    return id == null ? Optional.empty() : Optional.ofNullable(snapshot.stubSources.get(id));
  }

  public boolean isDerivedStubMapping(UUID id) {
    return id != null && snapshot.stubSources.containsKey(id);
  }

  public List<MessageStubMapping> getMessageStubMappings() {
    return snapshot.messageStubs;
  }

  public Optional<MessageStubMapping> getMessageStubMapping(UUID id) {
    return id == null ? Optional.empty() : Optional.ofNullable(snapshot.messageStubsById.get(id));
  }

  public Optional<String> sourceOfMessageStubMapping(UUID id) {
    return id == null ? Optional.empty() : Optional.ofNullable(snapshot.messageStubSources.get(id));
  }

  public boolean isDerivedMessageStubMapping(UUID id) {
    return id != null && snapshot.messageStubSources.containsKey(id);
  }

  public Stream<StubMapping> findAllMatchingRequest(
      Request request,
      Map<String, RequestMatcherExtension> customMatchers,
      Consumer<SubEvent> subEventConsumer) {
    return snapshot.stubs.stream()
        .map(stub -> Pair.pair(stub, stub.getRequest().match(request, customMatchers)))
        .peek(stubAndResult -> stubAndResult.b.getSubEvents().forEach(subEventConsumer))
        .filter(stubAndResult -> stubAndResult.b.isExactMatch())
        .map(stubAndResult -> stubAndResult.a);
  }

  public synchronized void registerScenarios() {
    snapshot.stubs.forEach(scenarios::onStubMappingAdded);
  }

  public static <T extends Prioritisable> Stream<T> mergeByPriority(
      Stream<T> preferred, Stream<T> other) {
    Iterator<T> preferredIterator = preferred.iterator();
    Iterator<T> otherIterator = other.iterator();
    Iterator<T> merged =
        new Iterator<>() {
          private T nextPreferred;
          private T nextOther;

          @Override
          public boolean hasNext() {
            return nextPreferred != null
                || nextOther != null
                || preferredIterator.hasNext()
                || otherIterator.hasNext();
          }

          @Override
          public T next() {
            if (nextPreferred == null && preferredIterator.hasNext()) {
              nextPreferred = preferredIterator.next();
            }
            if (nextOther == null && otherIterator.hasNext()) {
              nextOther = otherIterator.next();
            }
            if (nextPreferred == null && nextOther == null) {
              throw new NoSuchElementException();
            }

            T result;
            if (nextOther == null
                || (nextPreferred != null && priorityOf(nextPreferred) <= priorityOf(nextOther))) {
              result = nextPreferred;
              nextPreferred = null;
            } else {
              result = nextOther;
              nextOther = null;
            }
            return result;
          }
        };

    return StreamSupport.stream(
            Spliterators.spliteratorUnknownSize(merged, Spliterator.ORDERED), false)
        .onClose(preferred::close)
        .onClose(other::close);
  }

  private static int priorityOf(Prioritisable prioritisable) {
    return getFirstNonNull(prioritisable.getPriority(), Prioritisable.DEFAULT_PRIORITY);
  }

  private static final Comparator<Prioritisable> MATCHING_ORDER =
      Comparator.comparingInt(InMemoryDerivedStubLayers::priorityOf)
          .thenComparing(Comparator.comparingLong(Prioritisable::getInsertionIndex).reversed());

  private synchronized void update(String source, Consumer<Map<String, Group>> mutation) {
    Snapshot before = snapshot;
    Map<String, Group> groups = layers.computeIfAbsent(source, key -> new LinkedHashMap<>());
    mutation.accept(groups);
    if (groups.isEmpty()) {
      layers.remove(source);
    }

    Snapshot after = buildSnapshot();
    snapshot = after;
    notifyScenarios(before, after);
  }

  private void notifyScenarios(Snapshot before, Snapshot after) {
    after.stubsById.forEach(
        (id, newStub) -> {
          StubMapping oldStub = before.stubsById.get(id);
          if (oldStub == null) {
            scenarios.onStubMappingAdded(newStub);
          } else if (!oldStub.equals(newStub)) {
            scenarios.onStubMappingUpdated(oldStub, newStub);
          }
        });
    before.stubsById.forEach(
        (id, oldStub) -> {
          if (!after.stubsById.containsKey(id)) {
            scenarios.onStubMappingRemoved(oldStub);
          }
        });
  }

  private Group newGroup(List<StubMapping> stubs, List<MessageStubMapping> messageStubs) {
    List<StubMapping> safeStubs = stubs != null ? stubs : List.of();
    List<MessageStubMapping> safeMessageStubs = messageStubs != null ? messageStubs : List.of();
    return new Group(
        withDescendingInsertionIndexes(safeStubs),
        withDescendingInsertionIndexes(safeMessageStubs));
  }

  private <T extends Prioritisable> List<T> withDescendingInsertionIndexes(List<T> items) {
    long base = insertionCounter + items.size();
    insertionCounter = base;
    List<T> result = new ArrayList<>(items.size());
    for (int i = 0; i < items.size(); i++) {
      T item = requireNonNull(items.get(i), "derived stub");
      result.add(item.withInsertionIndex(base - i));
    }
    return List.copyOf(result);
  }

  private static void removeIdsFromOtherGroups(
      Map<String, Group> groups, String groupKey, Group replacement) {
    List<UUID> stubIds = replacement.stubs.stream().map(StubMapping::getId).toList();
    List<UUID> messageStubIds =
        replacement.messageStubs.stream().map(MessageStubMapping::getId).toList();
    groups.replaceAll(
        (key, group) -> key.equals(groupKey) ? group : group.without(stubIds, messageStubIds));
    groups.values().removeIf(Group::isEmpty);
  }

  private Snapshot buildSnapshot() {
    List<StubMapping> stubs = new ArrayList<>();
    Map<UUID, String> stubSources = new LinkedHashMap<>();
    List<MessageStubMapping> messageStubs = new ArrayList<>();
    Map<UUID, String> messageStubSources = new LinkedHashMap<>();

    layers.forEach(
        (source, groups) ->
            groups
                .values()
                .forEach(
                    group -> {
                      group.stubs.forEach(
                          stub -> {
                            if (stubSources.putIfAbsent(stub.getId(), source) == null) {
                              stubs.add(stub);
                            }
                          });
                      group.messageStubs.forEach(
                          messageStub -> {
                            if (messageStubSources.putIfAbsent(messageStub.getId(), source)
                                == null) {
                              messageStubs.add(messageStub);
                            }
                          });
                    }));

    stubs.sort(MATCHING_ORDER);
    messageStubs.sort(MATCHING_ORDER);

    Map<UUID, StubMapping> stubsById = new LinkedHashMap<>();
    stubs.forEach(stub -> stubsById.put(stub.getId(), stub));
    Map<UUID, MessageStubMapping> messageStubsById = new LinkedHashMap<>();
    messageStubs.forEach(messageStub -> messageStubsById.put(messageStub.getId(), messageStub));

    return new Snapshot(
        List.copyOf(stubs),
        Map.copyOf(stubsById),
        Map.copyOf(stubSources),
        List.copyOf(messageStubs),
        Map.copyOf(messageStubsById),
        Map.copyOf(messageStubSources));
  }

  private class Layer implements DerivedStubLayer {

    private final String source;

    private Layer(String source) {
      this.source = source;
    }

    @Override
    public void replaceAll(List<StubMapping> stubs, List<MessageStubMapping> messageStubs) {
      update(
          source,
          groups -> {
            groups.clear();
            Group group = newGroup(stubs, messageStubs);
            if (!group.isEmpty()) {
              groups.put(UNGROUPED, group);
            }
          });
    }

    @Override
    public void replaceGroup(
        String groupKey, List<StubMapping> stubs, List<MessageStubMapping> messageStubs) {
      requireNonNull(groupKey, "groupKey");
      update(
          source,
          groups -> {
            Group group = newGroup(stubs, messageStubs);
            groups.remove(groupKey);
            if (!group.isEmpty()) {
              removeIdsFromOtherGroups(groups, groupKey, group);
              groups.put(groupKey, group);
            }
          });
    }

    @Override
    public void removeGroup(String groupKey) {
      requireNonNull(groupKey, "groupKey");
      update(source, groups -> groups.remove(groupKey));
    }

    @Override
    public void clear() {
      update(source, Map::clear);
    }
  }

  private record Group(List<StubMapping> stubs, List<MessageStubMapping> messageStubs) {

    boolean isEmpty() {
      return stubs.isEmpty() && messageStubs.isEmpty();
    }

    Group without(List<UUID> stubIds, List<UUID> messageStubIds) {
      return new Group(
          stubs.stream().filter(stub -> !stubIds.contains(stub.getId())).toList(),
          messageStubs.stream()
              .filter(messageStub -> !messageStubIds.contains(messageStub.getId()))
              .toList());
    }
  }

  private record Snapshot(
      List<StubMapping> stubs,
      Map<UUID, StubMapping> stubsById,
      Map<UUID, String> stubSources,
      List<MessageStubMapping> messageStubs,
      Map<UUID, MessageStubMapping> messageStubsById,
      Map<UUID, String> messageStubSources) {

    static final Snapshot EMPTY =
        new Snapshot(List.of(), Map.of(), Map.of(), List.of(), Map.of(), Map.of());
  }
}
