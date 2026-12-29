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

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.message;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.sendMessage;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.common.Metadata.metadata;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED;
import static net.javacrumbs.jsonunit.JsonMatchers.jsonEquals;
import static net.javacrumbs.jsonunit.JsonMatchers.jsonPartEquals;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;

import com.github.tomakehurst.wiremock.admin.model.ListMessageStubMappingsResult;
import com.github.tomakehurst.wiremock.admin.model.ListStubMappingsResult;
import com.github.tomakehurst.wiremock.common.Json;
import com.github.tomakehurst.wiremock.extension.WireMockServices;
import com.github.tomakehurst.wiremock.message.MessageStubMapping;
import com.github.tomakehurst.wiremock.stubbing.DerivedStubLayer;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.github.tomakehurst.wiremock.testsupport.WebsocketTestClient;
import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import com.github.tomakehurst.wiremock.verification.NearMiss;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class DerivedStubLayersAcceptanceTest {

  static final String SOURCE = "mcp-interactions";
  static final UUID DERIVED_ID = UUID.fromString("d0000000-0000-0000-0000-000000000001");
  static final UUID PERSISTED_ID = UUID.fromString("e0000000-0000-0000-0000-000000000001");

  // language=json
  static final String DERIVED_CONFLICT =
      """
      {
        "errors": [
          {
            "code": 409,
            "title": "Stub is derived",
            "detail": "Derived from mcp-interactions; edit the source instead"
          }
        ]
      }
      """;

  WireMockServer wm;
  WireMockTestClient client;
  AtomicReference<WireMockServices> services = new AtomicReference<>();
  DerivedStubLayer layer;
  @TempDir Path rootDir;

  @BeforeEach
  void init() {
    wm =
        new WireMockServer(
                wireMockConfig()
                    .dynamicPort()
                    .withRootDirectory(rootDir.toString())
                    .extensions(
                        wireMockServices -> {
                          services.set(wireMockServices);
                          return List.of();
                        }))
            .startServer();
    client = new WireMockTestClient(wm.port());
    layer = services.get().getDerivedStubLayers().layer(SOURCE);
  }

  @AfterEach
  void stop() {
    wm.stop();
  }

  @Test
  void extensionsAndAdminSeeTheSameLayers() {
    assertThat(services.get().getDerivedStubLayers(), sameInstance(wm.getDerivedStubLayers()));
  }

  @Test
  void derivedStubServesMatchingRequestsAndIsRecordedInTheJournal() {
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/derived", "derived")), List.of());

    WireMockResponse response = client.get("/derived");

    assertThat(response.statusCode(), is(200));
    assertThat(response.content(), is("derived"));
    ServeEvent serveEvent = wm.getAllServeEvents().get(0);
    assertThat(serveEvent.getStubMapping().getId(), is(DERIVED_ID));
  }

  @Test
  void persistedStubWinsOverDerivedStubAtEqualPriority() {
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/same", "derived")), List.of());
    wm.stubFor(get("/same").withId(PERSISTED_ID).willReturn(ok("persisted")));

    assertThat(client.get("/same").content(), is("persisted"));
  }

  @Test
  void derivedStubWinsOverPersistedStubWithLowerPriority() {
    wm.stubFor(get("/same").atPriority(5).willReturn(ok("persisted")));
    layer.replaceGroup(
        "i1",
        List.of(get("/same").withId(DERIVED_ID).atPriority(1).willReturn(ok("derived")).build()),
        List.of());

    assertThat(client.get("/same").content(), is("derived"));
  }

  @Test
  void earlierStubInAGroupWinsAtEqualPriority() {
    UUID second = UUID.randomUUID();
    layer.replaceGroup(
        "i1",
        List.of(derivedStub(DERIVED_ID, "/same", "first"), derivedStub(second, "/same", "second")),
        List.of());

    assertThat(client.get("/same").content(), is("first"));
  }

  @Test
  void listingShowsPersistedStubsThenDerivedStubsAndPaginatesOverBoth() {
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/derived", "derived")), List.of());
    wm.stubFor(get("/persisted").withId(PERSISTED_ID).willReturn(ok("persisted")));

    assertThat(listedIds("/__admin/mappings"), contains(PERSISTED_ID, DERIVED_ID));
    assertThat(listedIds("/__admin/mappings?limit=1&offset=1"), contains(DERIVED_ID));
    assertThat(client.get("/__admin/mappings?limit=1").content(), jsonPartEquals("meta.total", 2));
  }

  @Test
  void derivedStubCanBeRetrievedById() {
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/derived", "derived")), List.of());

    WireMockResponse response = client.get("/__admin/mappings/" + DERIVED_ID);

    assertThat(response.statusCode(), is(200));
    assertThat(response.content(), jsonPartEquals("id", DERIVED_ID.toString()));
  }

  @Test
  void lookingUpANullIdFindsNothingWithOrWithoutDerivedStubs() {
    assertThat(wm.getStubMapping(null).isPresent(), is(false));
    assertThat(wm.getMessageStubMapping(null).isPresent(), is(false));

    layer.replaceGroup(
        "i1",
        List.of(derivedStub(DERIVED_ID, "/derived", "derived")),
        List.of(
            message()
                .withId(UUID.randomUUID())
                .withBody(equalTo("ping"))
                .willTriggerActions(sendMessage("pong").onOriginatingChannel())));

    assertThat(wm.getStubMapping(null).isPresent(), is(false));
    assertThat(wm.getMessageStubMapping(null).isPresent(), is(false));
  }

  @Test
  void editingRemovingOrRecreatingADerivedStubIsAConflict() {
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/derived", "derived")), List.of());
    String body = Json.write(derivedStub(DERIVED_ID, "/derived", "changed"));

    WireMockResponse edit = client.putJson("/__admin/mappings/" + DERIVED_ID, body);
    WireMockResponse remove = client.delete("/__admin/mappings/" + DERIVED_ID);
    WireMockResponse create = client.postJson("/__admin/mappings", body);
    WireMockResponse oldEdit = client.postJson("/__admin/mappings/edit", body);

    for (WireMockResponse response : List.of(edit, remove, create, oldEdit)) {
      assertThat(response.statusCode(), is(409));
      assertThat(response.content(), jsonEquals(DERIVED_CONFLICT));
    }
    assertThat(client.get("/derived").content(), is("derived"));
  }

  @Test
  void importingADerivedIdIsAConflictForThatItem() {
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/derived", "derived")), List.of());
    // language=json
    String importBody =
        """
        {
          "mappings": [
            {
              "id": "e0000000-0000-0000-0000-000000000001",
              "request": { "url": "/persisted" },
              "response": { "status": 200 }
            },
            {
              "id": "d0000000-0000-0000-0000-000000000001",
              "request": { "url": "/derived" },
              "response": { "status": 200 }
            }
          ]
        }
        """;

    WireMockResponse response = client.postJson("/__admin/mappings/import", importBody);

    assertThat(response.statusCode(), is(409));
    // language=json
    String expected =
        """
        {
          "errors": [
            {
              "code": 409,
              "source": { "pointer": "/mappings/1" },
              "title": "Stub is derived",
              "detail": "Derived from mcp-interactions; edit the source instead"
            }
          ]
        }
        """;
    assertThat(response.content(), jsonEquals(expected));
    assertThat(client.get("/__admin/mappings/" + PERSISTED_ID).statusCode(), is(404));
  }

  @Test
  void resetsOnlyRemovePersistedStubs() {
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/derived", "derived")), List.of());
    wm.stubFor(get("/persisted").withId(PERSISTED_ID).willReturn(ok("persisted")));

    client.delete("/__admin/mappings");
    assertThat(listedIds("/__admin/mappings"), contains(DERIVED_ID));

    wm.stubFor(get("/persisted").withId(PERSISTED_ID).willReturn(ok("persisted")));
    client.post("/__admin/reset");
    assertThat(listedIds("/__admin/mappings"), contains(DERIVED_ID));

    client.post("/__admin/mappings/reset");
    assertThat(listedIds("/__admin/mappings"), contains(DERIVED_ID));
    assertThat(client.get("/derived").content(), is("derived"));
  }

  @Test
  void findAndRemoveByMetadataSeeDerivedStubsButSkipThemOnRemoval() {
    layer.replaceGroup(
        "i1",
        List.of(
            get("/derived")
                .withId(DERIVED_ID)
                .withMetadata(metadata().attr("tag", "shared"))
                .willReturn(ok())
                .build()),
        List.of());
    wm.stubFor(
        get("/persisted")
            .withId(PERSISTED_ID)
            .withMetadata(metadata().attr("tag", "shared"))
            .willReturn(ok()));
    // language=json
    String pattern = """
        { "matchesJsonPath": "$.tag" }
        """;

    WireMockResponse found = client.postJson("/__admin/mappings/find-by-metadata", pattern);
    assertThat(idsIn(found), contains(PERSISTED_ID, DERIVED_ID));

    WireMockResponse removed = client.postJson("/__admin/mappings/remove-by-metadata", pattern);
    assertThat(removed.statusCode(), is(200));
    // language=json
    String expected = """
        { "skippedDerived": 1 }
        """;
    assertThat(removed.content(), jsonEquals(expected));
    assertThat(listedIds("/__admin/mappings"), contains(DERIVED_ID));
  }

  @Test
  void bulkRemoveSkipsDerivedStubs() {
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/derived", "derived")), List.of());
    wm.stubFor(get("/persisted").withId(PERSISTED_ID).willReturn(ok("persisted")));
    // language=json
    String body =
        """
        {
          "mappings": [
            { "id": "e0000000-0000-0000-0000-000000000001", "request": { "url": "/persisted" } },
            { "id": "d0000000-0000-0000-0000-000000000001", "request": { "url": "/derived" } }
          ]
        }
        """;

    WireMockResponse response = client.postJson("/__admin/mappings/remove", body);

    assertThat(response.statusCode(), is(200));
    // language=json
    String expected = """
        { "skippedDerived": 1 }
        """;
    assertThat(response.content(), jsonEquals(expected));
    assertThat(listedIds("/__admin/mappings"), contains(DERIVED_ID));
  }

  @Test
  void saveMappingsDoesNotPersistDerivedStubs() throws Exception {
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/derived", "derived")), List.of());
    wm.stubFor(get("/persisted").withId(PERSISTED_ID).willReturn(ok("persisted")));

    WireMockResponse response = client.post("/__admin/mappings/save");

    assertThat(response.statusCode(), is(200));
    assertThat(listedIds("/__admin/mappings"), contains(PERSISTED_ID, DERIVED_ID));
    try (Stream<Path> files = Files.list(rootDir.resolve("mappings"))) {
      assertThat(
          files.map(file -> file.getFileName().toString()).toList(),
          contains("get-persisted-" + PERSISTED_ID + ".json"));
    }
  }

  @Test
  void scenariosOfDerivedStubsAreListedAdvancedAndReset() {
    layer.replaceGroup(
        "i1",
        List.of(
            get("/step")
                .withId(DERIVED_ID)
                .inScenario("derived-scenario")
                .whenScenarioStateIs(STARTED)
                .willSetStateTo("second")
                .willReturn(ok("first"))
                .build(),
            get("/step")
                .inScenario("derived-scenario")
                .whenScenarioStateIs("second")
                .willReturn(ok("second"))
                .build()),
        List.of());

    assertThat(client.get("/step").content(), is("first"));
    assertThat(scenarioState(), is("second"));
    assertThat(client.get("/step").content(), is("second"));

    client.post("/__admin/scenarios/reset");
    assertThat(scenarioState(), is(STARTED));

    client.get("/step");
    client.post("/__admin/reset");
    assertThat(scenarioState(), is(STARTED));
    assertThat(client.get("/step").content(), is("first"));
  }

  @Test
  void regeneratingAGroupKeepsScenarioState() {
    StubMapping stub =
        get("/step")
            .withId(DERIVED_ID)
            .inScenario("derived-scenario")
            .whenScenarioStateIs(STARTED)
            .willSetStateTo("second")
            .willReturn(ok("first"))
            .build();
    layer.replaceGroup("i1", List.of(stub), List.of());
    client.get("/step");

    layer.replaceGroup("i1", List.of(stub), List.of());

    assertThat(scenarioState(), is("second"));
  }

  @Test
  void nearMissesIncludeDerivedStubs() {
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/derived", "derived")), List.of());

    client.get("/derivedd");

    List<NearMiss> nearMisses = wm.findNearMissesForAllUnmatchedRequests();
    assertThat(
        nearMisses.stream().map(nearMiss -> nearMiss.getStubMapping().getId()).toList(),
        hasItem(DERIVED_ID));
  }

  @Test
  void replaceGroupSwapsOnlyThatGroupAndRemoveGroupAndClearRemoveStubs() {
    UUID other = UUID.randomUUID();
    UUID replacement = UUID.randomUUID();
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/one", "one")), List.of());
    layer.replaceGroup("i2", List.of(derivedStub(other, "/two", "two")), List.of());

    layer.replaceGroup("i1", List.of(derivedStub(replacement, "/one", "one-v2")), List.of());
    assertThat(client.get("/one").content(), is("one-v2"));
    assertThat(client.get("/two").content(), is("two"));
    assertThat(client.get("/__admin/mappings/" + DERIVED_ID).statusCode(), is(404));

    layer.removeGroup("i1");
    assertThat(client.get("/one").statusCode(), is(404));
    assertThat(client.get("/two").statusCode(), is(200));

    layer.clear();
    assertThat(listedIds("/__admin/mappings"), empty());
  }

  @Test
  void replaceAllReplacesTheWholeLayerAndReplaceGroupTakesOverItsIds() {
    layer.replaceGroup("i1", List.of(derivedStub(UUID.randomUUID(), "/old", "old")), List.of());

    layer.replaceAll(List.of(derivedStub(DERIVED_ID, "/one", "one")), List.of());
    assertThat(client.get("/old").statusCode(), is(404));
    assertThat(client.get("/one").content(), is("one"));

    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/one", "one-v2")), List.of());
    assertThat(listedIds("/__admin/mappings"), contains(DERIVED_ID));
    assertThat(client.get("/one").content(), is("one-v2"));
  }

  @Test
  void layersFromDifferentSourcesAreIndependent() {
    UUID other = UUID.randomUUID();
    layer.replaceGroup("i1", List.of(derivedStub(DERIVED_ID, "/one", "one")), List.of());
    wm.getDerivedStubLayers()
        .layer("other-source")
        .replaceGroup("i1", List.of(derivedStub(other, "/two", "two")), List.of());

    layer.clear();

    assertThat(listedIds("/__admin/mappings"), contains(other));
    WireMockResponse response = client.delete("/__admin/mappings/" + other);
    assertThat(
        response.content(),
        jsonPartEquals("errors[0].detail", "Derived from other-source; edit the source instead"));
  }

  @Test
  void derivedMessageStubsAreListedMatchedAndProtectedFromWrites() {
    wm.stubFor(get(urlPathEqualTo("/ws")).willReturn(aResponse().openWebsocketChannel()));
    MessageStubMapping derivedMessageStub =
        message()
            .withId(DERIVED_ID)
            .withBody(equalTo("ping"))
            .withMetadata(metadata().attr("tag", "shared"))
            .willTriggerActions(sendMessage("pong").onOriginatingChannel());
    layer.replaceGroup("i1", List.of(), List.of(derivedMessageStub));
    wm.messageStubFor(
        message()
            .withId(PERSISTED_ID)
            .withBody(equalTo("other"))
            .withMetadata(metadata().attr("tag", "shared"))
            .willTriggerActions(sendMessage("reply").onOriginatingChannel()));

    String reply =
        new WebsocketTestClient()
            .sendMessageAndWaitForResponse("ws://localhost:" + wm.port() + "/ws", "ping");
    assertThat(reply, is("pong"));

    assertThat(listedMessageIds(), contains(PERSISTED_ID, DERIVED_ID));
    assertThat(client.get("/__admin/message-mappings/" + DERIVED_ID).statusCode(), is(200));

    String body = Json.write(derivedMessageStub);
    for (WireMockResponse response :
        List.of(
            client.putJson("/__admin/message-mappings/" + DERIVED_ID, body),
            client.delete("/__admin/message-mappings/" + DERIVED_ID),
            client.postJson("/__admin/message-mappings", body))) {
      assertThat(response.statusCode(), is(409));
      assertThat(response.content(), jsonEquals(DERIVED_CONFLICT));
    }

    // language=json
    String pattern = """
        { "matchesJsonPath": "$.tag" }
        """;
    WireMockResponse removed =
        client.postJson("/__admin/message-mappings/remove-by-metadata", pattern);
    // language=json
    String expected = """
        { "skippedDerived": 1 }
        """;
    assertThat(removed.content(), jsonEquals(expected));
    assertThat(listedMessageIds(), contains(DERIVED_ID));

    wm.messageStubFor(
        message()
            .withId(PERSISTED_ID)
            .withBody(equalTo("other"))
            .willTriggerActions(sendMessage("reply").onOriginatingChannel()));
    client.delete("/__admin/message-mappings");
    client.post("/__admin/reset");
    assertThat(listedMessageIds(), contains(DERIVED_ID));
  }

  private static StubMapping derivedStub(UUID id, String url, String body) {
    return get(url).withId(id).willReturn(ok(body)).build();
  }

  private List<UUID> listedIds(String url) {
    return idsIn(client.get(url));
  }

  private static List<UUID> idsIn(WireMockResponse response) {
    return Json.read(response.content(), ListStubMappingsResult.class).getMappings().stream()
        .map(StubMapping::getId)
        .toList();
  }

  private List<UUID> listedMessageIds() {
    return Json.read(
            client.get("/__admin/message-mappings").content(), ListMessageStubMappingsResult.class)
        .getMessageMappings()
        .stream()
        .map(MessageStubMapping::getId)
        .toList();
  }

  private String scenarioState() {
    return wm.getAllScenarios().getScenarios().stream()
        .filter(scenario -> scenario.getName().equals("derived-scenario"))
        .map(Scenario::getState)
        .findFirst()
        .orElseThrow();
  }
}
