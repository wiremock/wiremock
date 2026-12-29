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
package com.github.tomakehurst.wiremock;

import static com.github.tomakehurst.wiremock.client.WireMock.editMessageStub;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.findMessageStubsByMetadata;
import static com.github.tomakehurst.wiremock.client.WireMock.getMessageStub;
import static com.github.tomakehurst.wiremock.client.WireMock.listAllMessageStubMappings;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.message;
import static com.github.tomakehurst.wiremock.client.WireMock.messageStubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.removeMessageStubsByMetadata;
import static com.github.tomakehurst.wiremock.client.WireMock.sendMessage;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.common.Metadata.metadata;
import static com.github.tomakehurst.wiremock.matching.RequestPatternBuilder.newRequestPattern;
import static com.github.tomakehurst.wiremock.testsupport.WireMatchers.messageStubMappingWithName;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.awaitility.Awaitility.waitAtMost;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

import com.github.tomakehurst.wiremock.message.MessageStubMapping;
import com.github.tomakehurst.wiremock.message.SendMessageAction;
import com.github.tomakehurst.wiremock.testsupport.WebsocketTestClient;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

public class WebsocketMessageStubAcceptanceTest extends WebsocketAcceptanceTestBase {

  @Test
  void canGetMessageStubMappingById() {
    MessageStubMapping stub =
        messageStubFor(
            message()
                .withName("Get by ID stub")
                .withBody(equalTo("get-me"))
                .willTriggerActions(sendMessage("got-you").onOriginatingChannel()));

    MessageStubMapping retrieved = getMessageStub(stub.getId());

    assertThat(retrieved, is(notNullValue()));
    assertThat(retrieved.getId(), is(stub.getId()));
    assertThat(retrieved.getName(), is("Get by ID stub"));
  }

  @Test
  void getMessageStubReturnsFalseIsPresentWhenNotFound() {
    assertThat(wireMockServer.getMessageStubMapping(UUID.randomUUID()).isPresent(), is(false));
  }

  @Test
  void canEditMessageStubMappingById() {
    MessageStubMapping original =
        messageStubFor(
            message()
                .withName("Original name")
                .withBody(equalTo("original"))
                .willTriggerActions(sendMessage("original-response").onOriginatingChannel()));

    MessageStubMapping updated =
        MessageStubMapping.builder()
            .withId(original.getId())
            .withName("Updated name")
            .withBody(equalTo("updated"))
            .triggersAction(SendMessageAction.toOriginatingChannel("updated-response"))
            .build();

    MessageStubMapping result = editMessageStub(updated);

    assertThat(result, is(notNullValue()));
    assertThat(result.getId(), is(original.getId()));
    assertThat(result.getName(), is("Updated name"));

    assertThat(getMessageStub(original.getId()).getName(), is("Updated name"));
  }

  @Test
  void editMessageStubReturnsFalseIsPresentWhenNotFound() {
    MessageStubMapping nonExistent =
        MessageStubMapping.builder()
            .withName("Ghost")
            .withBody(equalTo("ghost"))
            .triggersAction(SendMessageAction.toOriginatingChannel("nothing"))
            .build();

    assertThat(wireMockServer.editMessageStubMapping(nonExistent).isPresent(), is(false));
  }

  @Test
  void messageStubMappingRespondsToOriginatingChannel() {
    MessageStubMapping stub =
        MessageStubMapping.builder()
            .withName("Echo stub")
            .withBody(equalTo("ping"))
            .triggersAction(SendMessageAction.toOriginatingChannel("pong"))
            .build();
    wireMockServer.addMessageStubMapping(stub);

    WebsocketTestClient testClient = new WebsocketTestClient();
    String url = websocketUrl("/echo");

    String response = testClient.sendMessageAndWaitForResponse(url, "ping");
    assertThat(response, is("pong"));
  }

  @Test
  void messageStubMappingMatchesWithRegexPattern() {
    messageStubFor(
        message()
            .withName("Greeting stub")
            .withBody(matching("hello.*"))
            .willTriggerActions(sendMessage("hi there!").onOriginatingChannel()));

    WebsocketTestClient testClient = new WebsocketTestClient();
    String url = websocketUrl("/greet");

    String response = testClient.sendMessageAndWaitForResponse(url, "hello world");
    assertThat(response, is("hi there!"));
  }

  @Test
  void messageStubMappingWithChannelPatternMatchesSpecificChannels() {
    messageStubFor(
        message()
            .withName("VIP stub")
            .onWebsocketChannelFromRequestMatching(newRequestPattern().withUrl("/vip-channel"))
            .withBody(equalTo("request"))
            .willTriggerActions(sendMessage("VIP response").onOriginatingChannel()));

    WebsocketTestClient vipClient = new WebsocketTestClient();
    WebsocketTestClient regularClient = new WebsocketTestClient();
    String vipUrl = websocketUrl("/vip-channel");
    String regularUrl = websocketUrl("/regular-channel");

    String vipResponse = vipClient.sendMessageAndWaitForResponse(vipUrl, "request");
    assertThat(vipResponse, is("VIP response"));

    regularClient.sendMessage(regularUrl, "request");
    try {
      Thread.sleep(200);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    assertThat(regularClient.getMessages().isEmpty(), is(true));
  }

  @Test
  void messageStubMappingPriorityDeterminesMatchOrder() {
    messageStubFor(
        message()
            .withName("Low priority stub")
            .withPriority(10)
            .willTriggerActions(sendMessage("low priority").onOriginatingChannel()));

    messageStubFor(
        message()
            .withName("High priority stub")
            .withPriority(1)
            .withBody(equalTo("test"))
            .willTriggerActions(sendMessage("high priority").onOriginatingChannel()));

    messageStubFor(
        message()
            .withName("Medium priority stub")
            .withPriority(4)
            .withBody(equalTo("test"))
            .willTriggerActions(sendMessage("medium priority").onOriginatingChannel()));

    WebsocketTestClient testClient = new WebsocketTestClient();
    String url = websocketUrl("/priority-test");

    String response = testClient.sendMessageAndWaitForResponse(url, "test");
    assertThat(response, is("high priority"));
  }

  @Test
  void messageStubMappingWithSamePriorityMatchesMostRecentlyAdded() {
    messageStubFor(
        message()
            .withName("First stub")
            .withPriority(5)
            .willTriggerActions(sendMessage("first").onOriginatingChannel()));

    messageStubFor(
        message()
            .withName("Second stub")
            .withPriority(5)
            .willTriggerActions(sendMessage("second").onOriginatingChannel()));

    WebsocketTestClient testClient = new WebsocketTestClient();
    String url = websocketUrl("/same-priority-test");

    String response = testClient.sendMessageAndWaitForResponse(url, "test");
    assertThat(response, is("second"));
  }

  @Test
  void messageStubMappingCanSendToMatchingChannels() {
    messageStubFor(
        message()
            .withName("Broadcast stub")
            .withBody(equalTo("broadcast"))
            .willTriggerActions(
                sendMessage("broadcast message")
                    .onChannelsMatching(
                        newRequestPattern().withUrl(urlPathMatching("/broadcast/.*")))));

    WebsocketTestClient senderClient = new WebsocketTestClient();
    WebsocketTestClient receiverClient1 = new WebsocketTestClient();
    WebsocketTestClient receiverClient2 = new WebsocketTestClient();
    String senderUrl = websocketUrl("/sender");
    String receiverUrl1 = websocketUrl("/broadcast/user1");
    String receiverUrl2 = websocketUrl("/broadcast/user2");

    receiverClient1.withWebsocketSession(
        receiverUrl1,
        session1 ->
            receiverClient2.withWebsocketSession(
                receiverUrl2,
                session2 -> {
                  waitForOpenChannels("/broadcast/user1", 1);
                  waitForOpenChannels("/broadcast/user2", 1);
                  senderClient.sendMessage(senderUrl, "broadcast");
                  waitAtMost(5, SECONDS)
                      .until(() -> receiverClient1.getMessages().contains("broadcast message"));
                  waitAtMost(5, SECONDS)
                      .until(() -> receiverClient2.getMessages().contains("broadcast message"));
                  return null;
                }));
  }

  @Test
  void messageStubMappingCanBeRemoved() {
    MessageStubMapping stub =
        messageStubFor(
            message()
                .withName("Removable stub")
                .withBody(equalTo("test"))
                .willTriggerActions(sendMessage("response").onOriginatingChannel()));

    WebsocketTestClient testClient = new WebsocketTestClient();
    String url = websocketUrl("/remove-test");

    String response1 = testClient.sendMessageAndWaitForResponse(url, "test");
    assertThat(response1, is("response"));

    wireMockServer.removeMessageStubMapping(stub.getId());
    testClient.clearMessages();

    testClient.sendMessage(url, "test");
    try {
      Thread.sleep(200);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    assertThat(testClient.getMessages().isEmpty(), is(true));
  }

  @Test
  void messageStubMappingWithMultipleActions() {
    messageStubFor(
        message()
            .withName("Multi-action stub")
            .withBody(equalTo("multi"))
            .willTriggerActions(
                sendMessage("response1").onOriginatingChannel(),
                sendMessage("response2").onOriginatingChannel()));

    WebsocketTestClient testClient = new WebsocketTestClient();
    String url = websocketUrl("/multi-action");

    testClient.sendMessage(url, "multi");

    waitAtMost(5, SECONDS).until(() -> testClient.getMessages().contains("response1"));
    waitAtMost(5, SECONDS).until(() -> testClient.getMessages().contains("response2"));
    assertThat(testClient.getMessages().size(), is(2));
  }

  @Test
  void messageStubMappingCanBeCreatedUsingDsl() {
    messageStubFor(
        message()
            .withName("DSL stub")
            .withBody(equalTo("hello"))
            .willTriggerActions(sendMessage("world").onOriginatingChannel()));

    WebsocketTestClient testClient = new WebsocketTestClient();
    String url = websocketUrl("/dsl-test");

    String response = testClient.sendMessageAndWaitForResponse(url, "hello");
    assertThat(response, is("world"));
  }

  @Test
  void messageStubMappingDslSupportsMultipleActions() {
    messageStubFor(
        message()
            .onWebsocketChannelFromRequestMatching(newRequestPattern().withUrl("/dsl-multi"))
            .withName("DSL multi-action stub")
            .withBody(equalTo("trigger"))
            .willTriggerActions(
                sendMessage("first").onOriginatingChannel(),
                sendMessage("second").onOriginatingChannel()));

    WebsocketTestClient testClient = new WebsocketTestClient();
    String url = websocketUrl("/dsl-multi");

    testClient.sendMessage(url, "trigger");

    waitAtMost(5, SECONDS).until(() -> testClient.getMessages().contains("first"));
    waitAtMost(5, SECONDS).until(() -> testClient.getMessages().contains("second"));
    assertThat(testClient.getMessages().size(), is(2));
  }

  @Test
  void messageStubMappingDslSupportsBroadcastToMatchingChannels() {
    messageStubFor(
        message()
            .onWebsocketChannelFromRequestMatching("/dsl-broadcast")
            .withName("DSL broadcast stub")
            .withBody(equalTo("broadcast"))
            .willTriggerActions(
                sendMessage("broadcasted")
                    .onChannelsMatching(newRequestPattern().withUrl("/dsl-broadcast"))));

    WebsocketTestClient client1 = new WebsocketTestClient();
    WebsocketTestClient client2 = new WebsocketTestClient();
    String url = websocketUrl("/dsl-broadcast");

    client1.connect(url);
    client2.connect(url);

    waitForOpenChannels("/dsl-broadcast", 2);

    client1.sendMessage("broadcast");

    waitAtMost(5, SECONDS).until(() -> client1.getMessages().contains("broadcasted"));
    waitAtMost(5, SECONDS).until(() -> client2.getMessages().contains("broadcasted"));
  }

  @Test
  void canFindMessageStubsByMetadata() {
    wireMockServer.resetMessageStubMappings();

    messageStubFor(
        message()
            .withName("Stub with metadata 1")
            .withBody(equalTo("test1"))
            .withMetadata(metadata().attr("category", "important").attr("version", "1"))
            .willTriggerActions(sendMessage("response1").onOriginatingChannel()));

    messageStubFor(
        message()
            .withName("Stub with metadata 2")
            .withBody(equalTo("test2"))
            .withMetadata(metadata().attr("category", "important").attr("version", "2"))
            .willTriggerActions(sendMessage("response2").onOriginatingChannel()));

    messageStubFor(
        message()
            .withName("Stub without matching metadata")
            .withBody(equalTo("test3"))
            .withMetadata(metadata().attr("category", "unimportant"))
            .willTriggerActions(sendMessage("response3").onOriginatingChannel()));

    List<MessageStubMapping> found =
        findMessageStubsByMetadata(matchingJsonPath("$.category", equalTo("important")));

    assertThat(found, hasSize(2));
    assertThat(found, hasItem(messageStubMappingWithName("Stub with metadata 1")));
    assertThat(found, hasItem(messageStubMappingWithName("Stub with metadata 2")));
  }

  @Test
  void canRemoveMessageStubsByMetadata() {
    wireMockServer.resetMessageStubMappings();

    messageStubFor(
        message()
            .withName("Stub to remove 1")
            .withBody(equalTo("remove1"))
            .withMetadata(metadata().attr("toRemove", true))
            .willTriggerActions(sendMessage("response1").onOriginatingChannel()));

    messageStubFor(
        message()
            .withName("Stub to remove 2")
            .withBody(equalTo("remove2"))
            .withMetadata(metadata().attr("toRemove", true))
            .willTriggerActions(sendMessage("response2").onOriginatingChannel()));

    messageStubFor(
        message()
            .withName("Stub to keep")
            .withBody(equalTo("keep"))
            .withMetadata(metadata().attr("toRemove", false))
            .willTriggerActions(sendMessage("response3").onOriginatingChannel()));

    assertThat(listAllMessageStubMappings().getMessageMappings(), hasSize(3));

    removeMessageStubsByMetadata(equalToJson("{ \"toRemove\": true }"));

    assertThat(listAllMessageStubMappings().getMessageMappings(), hasSize(1));
    assertThat(
        listAllMessageStubMappings().getMessageMappings().get(0).getName(), is("Stub to keep"));
  }

  @Test
  void messageStubMappingCanDelayASendAction() {
    messageStubFor(
        message()
            .withName("Ack then update stub")
            .withBody(equalTo("subscribe"))
            .willTriggerActions(
                sendMessage("ack").onOriginatingChannel(),
                sendMessage("update").onOriginatingChannel().withDelay(500)));

    WebsocketTestClient testClient = new WebsocketTestClient();
    String url = websocketUrl("/updates");

    testClient.withWebsocketSession(
        url,
        session -> {
          try {
            session.getBasicRemote().sendText("subscribe");

            waitAtMost(2, SECONDS).until(() -> testClient.getMessages().contains("ack"));
            assertThat(
                "the delayed message must not be sent with the immediate one",
                testClient.getMessages(),
                not(hasItem("update")));

            waitAtMost(5, SECONDS).until(() -> testClient.getMessages().contains("update"));
            assertThat(testClient.getMessages(), contains("ack", "update"));
          } catch (Exception e) {
            throw new RuntimeException(e);
          }
          return null;
        });
  }

  @Test
  void messageStubMappingSendsAnActionWithZeroDelayImmediately() {
    messageStubFor(
        message()
            .withName("Zero delay stub")
            .withBody(equalTo("now"))
            .willTriggerActions(sendMessage("immediate").onOriginatingChannel().withDelay(0)));

    WebsocketTestClient testClient = new WebsocketTestClient();
    String url = websocketUrl("/zero-delay");

    String response = testClient.sendMessageAndWaitForResponse(url, "now");
    assertThat(response, is("immediate"));
  }
}
