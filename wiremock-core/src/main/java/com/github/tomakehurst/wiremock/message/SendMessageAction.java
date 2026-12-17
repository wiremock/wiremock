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

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.github.tomakehurst.wiremock.common.entity.EntityDefinition;
import com.github.tomakehurst.wiremock.extension.Extension;
import com.github.tomakehurst.wiremock.extension.Parameters;
import com.github.tomakehurst.wiremock.matching.RequestPattern;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

@NullMarked
@JsonInclude(NON_EMPTY)
public class SendMessageAction implements MessageAction {

  private final MessageDefinition message;
  private final ChannelTarget channelTarget;
  private final List<String> transformers;
  private final Parameters transformerParameters;
  private final long delayMillis;

  @JsonCreator
  public SendMessageAction(
      @JsonProperty(value = "message", required = true) MessageDefinition message,
      @Nullable @JsonProperty("channelTarget") ChannelTarget channelTarget,
      @Nullable @JsonProperty("transformers") List<String> transformers,
      @Nullable @JsonProperty("transformerParameters") Parameters transformerParameters,
      @Nullable @JsonProperty("delayMillis") Long delayMillis) {
    this.message = message;
    this.channelTarget = channelTarget != null ? channelTarget : OriginatingChannelTarget.INSTANCE;
    this.transformers = transformers != null ? new ArrayList<>(transformers) : new ArrayList<>();
    this.transformerParameters =
        transformerParameters != null ? transformerParameters : Parameters.empty();
    this.delayMillis = delayMillis != null ? delayMillis : 0;
    if (this.delayMillis < 0) {
      throw new IllegalArgumentException("delayMillis must not be negative");
    }
  }

  public SendMessageAction(
      MessageDefinition message,
      @Nullable ChannelTarget channelTarget,
      @Nullable List<String> transformers,
      @Nullable Parameters transformerParameters) {
    this(message, channelTarget, transformers, transformerParameters, null);
  }

  public SendMessageAction withDelay(TimeUnit unit, long amount) {
    return new SendMessageAction(
        message, channelTarget, transformers, transformerParameters, unit.toMillis(amount));
  }

  public SendMessageAction withDelay(long delayMillis) {
    return withDelay(MILLISECONDS, delayMillis);
  }

  public static SendMessageAction toOriginatingChannel(EntityDefinition body) {
    return new SendMessageAction(
        new MessageDefinition(body), OriginatingChannelTarget.INSTANCE, null, null, null);
  }

  public static SendMessageAction toOriginatingChannel(@Nullable String messageBody) {
    return toOriginatingChannel(EntityDefinition.simple(messageBody));
  }

  public static SendMessageAction toMatchingChannels(
      EntityDefinition body, RequestPattern targetChannelPattern) {
    return new SendMessageAction(
        new MessageDefinition(body),
        RequestInitiatedChannelTarget.forPattern(targetChannelPattern),
        null,
        null,
        null);
  }

  public static SendMessageAction toMatchingChannels(
      String messageBody, RequestPattern targetChannelPattern) {
    return toMatchingChannels(EntityDefinition.simple(messageBody), targetChannelPattern);
  }

  public MessageDefinition getMessage() {
    return message;
  }

  @JsonIgnore
  public EntityDefinition getBody() {
    return message.getBody();
  }

  public ChannelTarget getChannelTarget() {
    return channelTarget;
  }

  @JsonInclude(NON_EMPTY)
  public List<String> getTransformers() {
    return Collections.unmodifiableList(transformers);
  }

  @JsonInclude(NON_EMPTY)
  public Parameters getTransformerParameters() {
    return transformerParameters;
  }

  @JsonInclude(Include.NON_DEFAULT)
  public long getDelayMillis() {
    return delayMillis;
  }

  @JsonIgnore
  public boolean isDelayed() {
    return delayMillis > 0;
  }

  @Override
  public boolean hasTransformer(Extension transformer) {
    return transformers.contains(transformer.getName());
  }

  @Override
  public boolean equals(Object o) {
    if (getClass() != o.getClass()) return false;
    SendMessageAction that = (SendMessageAction) o;
    return Objects.equals(message, that.message)
        && Objects.equals(channelTarget, that.channelTarget)
        && Objects.equals(transformers, that.transformers)
        && Objects.equals(transformerParameters, that.transformerParameters)
        && delayMillis == that.delayMillis;
  }

  @Override
  public int hashCode() {
    return Objects.hash(message, channelTarget, transformers, transformerParameters, delayMillis);
  }

  @Override
  public String toString() {
    return "SendMessageAction{"
        + "message='"
        + message
        + '\''
        + ", channelTarget="
        + channelTarget
        + ", transformers="
        + transformers
        + ", delayMillis="
        + delayMillis
        + '}';
  }
}
