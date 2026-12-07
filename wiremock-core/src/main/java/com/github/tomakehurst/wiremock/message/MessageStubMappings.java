/*
 * Copyright (C) 2025-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock.message;

import com.github.tomakehurst.wiremock.common.Json;
import com.github.tomakehurst.wiremock.matching.StringValuePattern;
import com.github.tomakehurst.wiremock.store.MessageStubMappingStore;
import com.github.tomakehurst.wiremock.stubbing.DerivedStubException;
import com.github.tomakehurst.wiremock.stubbing.InMemoryDerivedStubLayers;
import com.github.tomakehurst.wiremock.stubbing.InMemoryScenarios;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class MessageStubMappings {

  private final MessageStubMappingStore store;
  private final Consumer<MessageStubMapping> validator;
  private final InMemoryDerivedStubLayers derivedStubLayers;

  public MessageStubMappings(MessageStubMappingStore store) {
    this(store, mapping -> {});
  }

  public MessageStubMappings(
      MessageStubMappingStore store, Consumer<MessageStubMapping> validator) {
    this(store, validator, new InMemoryDerivedStubLayers(new InMemoryScenarios()));
  }

  public MessageStubMappings(
      MessageStubMappingStore store,
      Consumer<MessageStubMapping> validator,
      InMemoryDerivedStubLayers derivedStubLayers) {
    this.store = store;
    this.validator = validator;
    this.derivedStubLayers = derivedStubLayers;
  }

  public void add(MessageStubMapping mapping) {
    rejectIfDerived(mapping.getId());
    validator.accept(mapping);
    store.add(mapping);
  }

  public Optional<MessageStubMapping> edit(MessageStubMapping updated) {
    rejectIfDerived(updated.getId());
    validator.accept(updated);
    return store.get(updated.getId()).map(existing -> store.replace(existing, updated));
  }

  public void remove(UUID id) {
    rejectIfDerived(id);
    store.remove(id);
  }

  public boolean isDerived(UUID id) {
    return derivedStubLayers.isDerivedMessageStubMapping(id);
  }

  private void rejectIfDerived(UUID id) {
    derivedStubLayers
        .sourceOfMessageStubMapping(id)
        .ifPresent(
            source -> {
              throw new DerivedStubException(source);
            });
  }

  public Optional<MessageStubMapping> get(UUID id) {
    return store.get(id).or(() -> derivedStubLayers.getMessageStubMapping(id));
  }

  public List<MessageStubMapping> getAll() {
    return allMessageStubMappings().collect(Collectors.toList());
  }

  private Stream<MessageStubMapping> allMessageStubMappings() {
    return Stream.concat(store.getAll(), derivedStubLayers.getMessageStubMappings().stream());
  }

  public List<MessageStubMapping> getAllSortedByPriority() {
    return allMessageStubMappings()
        .sorted(
            Comparator.comparingInt(
                m ->
                    m.getPriority() != null
                        ? m.getPriority()
                        : MessageStubMapping.DEFAULT_PRIORITY))
        .collect(Collectors.toList());
  }

  public void clear() {
    store.clear();
  }

  public int size() {
    return (int) allMessageStubMappings().count();
  }

  public Optional<MessageStubMapping> findMatchingStub(MessageChannel channel, Message message) {
    return getAllSortedByPriority().stream()
        .filter(stub -> stub.matches(channel, message))
        .findFirst();
  }

  public List<MessageStubMapping> findByMetadata(final StringValuePattern pattern) {
    return allMessageStubMappings()
        .filter(
            stubMapping -> {
              String metadataJson = Json.write(stubMapping.getMetadata());
              return pattern.match(metadataJson).isExactMatch();
            })
        .collect(Collectors.toList());
  }
}
