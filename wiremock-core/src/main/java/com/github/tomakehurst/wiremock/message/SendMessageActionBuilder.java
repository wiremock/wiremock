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

import static com.github.tomakehurst.wiremock.client.WireMock.entity;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

import com.github.tomakehurst.wiremock.common.entity.EntityDefinition;
import com.github.tomakehurst.wiremock.extension.Parameters;
import com.github.tomakehurst.wiremock.matching.RequestPattern;
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.NonNull;

public class SendMessageActionBuilder {

  private final EntityDefinition.Builder entityBuilder = entity();
  private final List<String> transformers = new ArrayList<>();
  private Parameters transformerParameters = Parameters.empty();
  private MessageHeaders headers = MessageHeaders.noHeaders();
  private long delayMillis = 0;

  public SendMessageActionBuilder() {}

  public SendMessageActionBuilder withBody(String message) {
    this.entityBuilder.setData(message);
    return this;
  }

  public SendMessageActionBuilder withBodyFromStore(
      @NonNull String storeName, @NonNull String key) {
    entityBuilder.setDataStoreRef(storeName, key);
    return this;
  }

  public SendMessageActionBuilder withBodyFromFile(String filePath) {
    entityBuilder.setFilePath(filePath);
    return this;
  }

  public SendMessageActionBuilder withHeader(String key, String... values) {
    this.headers = this.headers.plus(new MessageHeader(key, values));
    return this;
  }

  public SendMessageActionBuilder withHeaders(MessageHeaders headers) {
    this.headers = headers;
    return this;
  }

  public SendMessageActionBuilder withTransformer(String transformerName) {
    this.transformers.add(transformerName);
    return this;
  }

  public SendMessageActionBuilder withTransformers(String... transformerNames) {
    this.transformers.addAll(Arrays.asList(transformerNames));
    return this;
  }

  public SendMessageActionBuilder withTransformerParameters(Parameters parameters) {
    this.transformerParameters = parameters;
    return this;
  }

  public SendMessageActionBuilder withTransformerParameter(String key, Object value) {
    this.transformerParameters = this.transformerParameters.merge(Parameters.one(key, value));
    return this;
  }

  public SendMessageActionBuilder withDelay(TimeUnit unit, long amount) {
    this.delayMillis = unit.toMillis(amount);
    return this;
  }

  public SendMessageActionBuilder withDelay(long delayMillis) {
    return withDelay(MILLISECONDS, delayMillis);
  }

  private EntityDefinition resolveBody() {
    return entityBuilder.build();
  }

  private MessageDefinition resolveMessage() {
    return new MessageDefinition(resolveBody(), headers);
  }

  protected MessageHeaders headers() {
    return headers;
  }

  protected void replaceHeader(MessageHeader header) {
    this.headers = this.headers.withReplaced(header);
  }

  protected SendMessageAction buildAction(ChannelTarget channelTarget) {
    return new SendMessageAction(
        resolveMessage(), channelTarget, transformers, transformerParameters, delayMillis);
  }

  protected TargetedSendMessageActionBuilder targetedBuilder(ChannelTarget channelTarget) {
    return new TargetedSendMessageActionBuilder(
        channelTarget, transformers, transformerParameters, headers, delayMillis);
  }

  public SendMessageAction onOriginatingChannel() {
    return buildAction(OriginatingChannelTarget.INSTANCE);
  }

  public SendMessageAction onChannelsMatching(RequestPattern targetChannelPattern) {
    return buildAction(RequestInitiatedChannelTarget.forPattern(targetChannelPattern));
  }

  public SendMessageAction onChannelsMatching(RequestPatternBuilder targetChannelPatternBuilder) {
    return onChannelsMatching(targetChannelPatternBuilder.build());
  }

  public TargetedSendMessageActionBuilder toOriginatingChannel() {
    return targetedBuilder(OriginatingChannelTarget.INSTANCE);
  }

  public TargetedSendMessageActionBuilder toMatchingChannels(RequestPattern targetChannelPattern) {
    return targetedBuilder(RequestInitiatedChannelTarget.forPattern(targetChannelPattern));
  }

  public TargetedSendMessageActionBuilder toMatchingChannels(
      RequestPatternBuilder targetChannelPatternBuilder) {
    return toMatchingChannels(targetChannelPatternBuilder.build());
  }

  public SendMessageAction onChannel(String providerName, String channelName) {
    return buildAction(new FixedChannelTarget(providerName, channelName));
  }

  public static class TargetedSendMessageActionBuilder {
    private final ChannelTarget channelTarget;
    private final List<String> transformers;
    private final Parameters transformerParameters;
    private final MessageHeaders headers;
    private final long delayMillis;

    TargetedSendMessageActionBuilder(
        ChannelTarget channelTarget,
        List<String> transformers,
        Parameters transformerParameters,
        MessageHeaders headers,
        long delayMillis) {
      this.channelTarget = channelTarget;
      this.transformers = transformers;
      this.transformerParameters = transformerParameters;
      this.headers = headers;
      this.delayMillis = delayMillis;
    }

    public SendMessageAction withMessage(EntityDefinition body) {
      return new SendMessageAction(
          new MessageDefinition(body, headers),
          channelTarget,
          transformers,
          transformerParameters,
          delayMillis);
    }

    public TargetedSendMessageActionBuilder withDelay(TimeUnit unit, long amount) {
      return new TargetedSendMessageActionBuilder(
          channelTarget, transformers, transformerParameters, headers, unit.toMillis(amount));
    }

    public TargetedSendMessageActionBuilder withDelay(long delayMillis) {
      return withDelay(MILLISECONDS, delayMillis);
    }

    public SendMessageAction withMessage(EntityDefinition.Builder bodyBuilder) {
      return withMessage(bodyBuilder.build());
    }
  }
}
