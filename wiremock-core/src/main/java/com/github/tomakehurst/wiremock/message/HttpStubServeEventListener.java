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

import static com.github.tomakehurst.wiremock.extension.MessageServeEventListener.MessagePhase.MESSAGE_SENT;
import static com.github.tomakehurst.wiremock.extension.MessageServeEventListenerUtils.triggerListeners;

import com.github.tomakehurst.wiremock.extension.MessageActionTransformer;
import com.github.tomakehurst.wiremock.extension.MessageServeEventListener;
import com.github.tomakehurst.wiremock.extension.MessageServeEventListenerDefinition;
import com.github.tomakehurst.wiremock.extension.Parameters;
import com.github.tomakehurst.wiremock.extension.ServeEventListener;
import com.github.tomakehurst.wiremock.matching.RequestMatcherExtension;
import com.github.tomakehurst.wiremock.store.Stores;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.verification.MessageJournal;
import com.github.tomakehurst.wiremock.verification.MessageServeEvent;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import org.jspecify.annotations.Nullable;

public class HttpStubServeEventListener implements ServeEventListener {

  private final MessageStubMappings messageStubMappings;
  private final MessageChannels messageChannels;
  private final MessageJournal messageJournal;
  private final Stores stores;
  private final Map<String, RequestMatcherExtension> customMatchers;
  private final List<MessageActionTransformer> actionTransformers;
  private final Map<String, MessageServeEventListener> messageServeEventListeners;
  private final ScheduledExecutorService actionScheduler;

  public HttpStubServeEventListener(
      MessageStubMappings messageStubMappings,
      MessageChannels messageChannels,
      MessageJournal messageJournal,
      Stores stores,
      Map<String, RequestMatcherExtension> customMatchers,
      List<MessageActionTransformer> actionTransformers) {
    this(
        messageStubMappings,
        messageChannels,
        messageJournal,
        stores,
        customMatchers,
        actionTransformers,
        Collections.emptyMap());
  }

  public HttpStubServeEventListener(
      MessageStubMappings messageStubMappings,
      MessageChannels messageChannels,
      MessageJournal messageJournal,
      Stores stores,
      Map<String, RequestMatcherExtension> customMatchers,
      List<MessageActionTransformer> actionTransformers,
      Map<String, MessageServeEventListener> messageServeEventListeners) {
    this(
        messageStubMappings,
        messageChannels,
        messageJournal,
        stores,
        customMatchers,
        actionTransformers,
        messageServeEventListeners,
        null);
  }

  public HttpStubServeEventListener(
      MessageStubMappings messageStubMappings,
      MessageChannels messageChannels,
      MessageJournal messageJournal,
      Stores stores,
      Map<String, RequestMatcherExtension> customMatchers,
      List<MessageActionTransformer> actionTransformers,
      Map<String, MessageServeEventListener> messageServeEventListeners,
      @Nullable ScheduledExecutorService actionScheduler) {
    this.messageStubMappings = messageStubMappings;
    this.messageChannels = messageChannels;
    this.messageJournal = messageJournal;
    this.stores = stores;
    this.customMatchers = customMatchers != null ? customMatchers : Collections.emptyMap();
    this.actionTransformers =
        actionTransformers != null ? actionTransformers : Collections.emptyList();
    this.messageServeEventListeners =
        messageServeEventListeners != null ? messageServeEventListeners : Collections.emptyMap();
    this.actionScheduler = actionScheduler;
  }

  @Override
  public String getName() {
    return "http-stub-message-trigger";
  }

  @Override
  public boolean applyGlobally() {
    return true;
  }

  @Override
  public void afterMatch(ServeEvent serveEvent, Parameters parameters) {
    if (serveEvent == null || serveEvent.getStubMapping() == null) {
      return;
    }

    List<MessageStubMapping> matchingStubs = findMatchingMessageStubs(serveEvent);
    Optional<MessageStubMapping> firstMatch = matchingStubs.stream().findFirst();
    firstMatch.ifPresent(stub -> executeActions(stub, serveEvent));
  }

  private List<MessageStubMapping> findMatchingMessageStubs(ServeEvent serveEvent) {
    return messageStubMappings.getAllSortedByPriority().stream()
        .filter(stub -> matchesTrigger(stub, serveEvent))
        .toList();
  }

  private boolean matchesTrigger(MessageStubMapping stub, ServeEvent serveEvent) {
    MessageTrigger trigger = stub.getTrigger();
    if (trigger instanceof HttpStubTrigger httpStubTrigger) {
      return httpStubTrigger.matches(serveEvent);
    } else if (trigger instanceof HttpRequestTrigger httpRequestTrigger) {
      return httpRequestTrigger.matches(serveEvent, customMatchers);
    }
    return false;
  }

  private void executeActions(MessageStubMapping stub, ServeEvent httpServeEvent) {
    MessageActionContext context = MessageActionContext.forHttpTrigger(stub, httpServeEvent);
    for (MessageAction action : stub.getActions()) {
      MessageAction transformedAction = applyTransformations(action, context);
      executeAction(transformedAction, stub.getServeEventListeners());
    }
  }

  private MessageAction applyTransformations(MessageAction action, MessageActionContext context) {
    MessageAction result = action;
    for (MessageActionTransformer transformer : actionTransformers) {
      if (transformer.applyGlobally() || action.hasTransformer(transformer)) {
        result = transformer.transform(result, context);
      }
    }
    return result;
  }

  private void executeAction(
      MessageAction action, List<MessageServeEventListenerDefinition> listenerDefinitions) {
    if (action instanceof SendMessageAction sendAction) {
      executeSendMessageAction(sendAction, listenerDefinitions);
    }
  }

  private void executeSendMessageAction(
      SendMessageAction action, List<MessageServeEventListenerDefinition> listenerDefinitions) {
    MessageActionScheduling.runAfter(
        action.getDelayMillis(), actionScheduler, () -> dispatch(action, listenerDefinitions));
  }

  private void dispatch(
      SendMessageAction action, List<MessageServeEventListenerDefinition> listenerDefinitions) {
    MessageDefinition definition = action.getMessage();
    Message message = new Message(definition.getBody().resolve(stores), definition.getHeaders());
    ChannelTarget target = action.getChannelTarget();

    if (target instanceof RequestInitiatedChannelTarget requestTarget) {
      List<RequestInitiatedMessageChannel> matchingChannels;
      if (requestTarget.getChannelType() != null) {
        matchingChannels =
            messageChannels.findByTypeAndRequestPattern(
                requestTarget.getChannelType(), requestTarget.getRequestPattern(), customMatchers);
      } else {
        matchingChannels =
            messageChannels.findByRequestPattern(requestTarget.getRequestPattern(), customMatchers);
      }
      for (RequestInitiatedMessageChannel channel : matchingChannels) {
        sendAndRecord(channel, message, listenerDefinitions);
      }
    } else if (target instanceof FixedChannelTarget fixedTarget) {
      FixedChannel outboundChannel =
          messageChannels.requireFixed(fixedTarget.getProviderName(), fixedTarget.getChannelName());
      sendAndRecord(outboundChannel, message, listenerDefinitions);
    }
  }

  private void sendAndRecord(
      MessageChannel channel,
      Message message,
      List<MessageServeEventListenerDefinition> listenerDefinitions) {
    channel.sendMessage(message);
    MessageServeEvent sentEvent = MessageServeEvent.sent(channel, message);
    messageJournal.messageReceived(sentEvent);
    triggerListeners(messageServeEventListeners, MESSAGE_SENT, sentEvent, listenerDefinitions);
  }
}
