/*
 * Copyright (C) 2011-2026 Thomas Akehurst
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

import static com.github.tomakehurst.wiremock.common.ParameterUtils.checkState;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.wiremock.url.Host.LOCALHOST;

import com.github.tomakehurst.wiremock.admin.model.*;
import com.github.tomakehurst.wiremock.client.CountMatchingStrategy;
import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.client.MessageStubMappingBuilder;
import com.github.tomakehurst.wiremock.client.VerificationException;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.common.*;
import com.github.tomakehurst.wiremock.core.Admin;
import com.github.tomakehurst.wiremock.core.Container;
import com.github.tomakehurst.wiremock.core.Options;
import com.github.tomakehurst.wiremock.core.WireMockApp;
import com.github.tomakehurst.wiremock.extension.StaticExtensionLoader;
import com.github.tomakehurst.wiremock.global.GlobalSettings;
import com.github.tomakehurst.wiremock.http.*;
import com.github.tomakehurst.wiremock.junit.Stubbing;
import com.github.tomakehurst.wiremock.matching.RequestPattern;
import com.github.tomakehurst.wiremock.matching.RequestPatternBuilder;
import com.github.tomakehurst.wiremock.matching.StringValuePattern;
import com.github.tomakehurst.wiremock.message.ChannelType;
import com.github.tomakehurst.wiremock.message.MessageDefinition;
import com.github.tomakehurst.wiremock.message.MessagePattern;
import com.github.tomakehurst.wiremock.message.MessageStubMapping;
import com.github.tomakehurst.wiremock.message.channel.ChannelProvider;
import com.github.tomakehurst.wiremock.message.channel.FixedChannelDefinition;
import com.github.tomakehurst.wiremock.recording.RecordSpec;
import com.github.tomakehurst.wiremock.recording.RecordSpecBuilder;
import com.github.tomakehurst.wiremock.recording.RecordingStatusResult;
import com.github.tomakehurst.wiremock.recording.SnapshotRecordResult;
import com.github.tomakehurst.wiremock.standalone.MappingsLoader;
import com.github.tomakehurst.wiremock.store.Stores;
import com.github.tomakehurst.wiremock.stubbing.DerivedStubLayers;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.github.tomakehurst.wiremock.stubbing.StubImport;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.github.tomakehurst.wiremock.verification.*;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.wiremock.annotations.PublishedAPI;
import org.wiremock.url.AbsoluteUrl;
import org.wiremock.url.BaseUrl;
import org.wiremock.url.HostAndPort;
import org.wiremock.url.Path;
import org.wiremock.url.Port;
import org.wiremock.url.RelativeUrl;
import org.wiremock.url.Scheme;
import org.wiremock.url.SchemeRegistry;

@PublishedAPI
public class WireMockServer implements Container, Stubbing, Admin {

  private final WireMockApp wireMockApp;
  private final StubRequestHandler stubRequestHandler;

  private final HttpServer httpServer;
  private final Notifier notifier;

  protected final Options options;

  protected final WireMock client;

  public WireMockServer(Options options) {
    this.options = options;
    this.notifier = options.notifier();

    wireMockApp = new WireMockApp(options, this);

    this.stubRequestHandler = wireMockApp.buildStubRequestHandler();

    HttpServerFactory httpServerFactory = getHttpServerFactory();

    httpServer =
        httpServerFactory.buildHttpServer(
            options,
            wireMockApp.buildAdminRequestHandler(),
            stubRequestHandler,
            wireMockApp.buildMessageStubRequestHandler());

    notifier.info("Using HTTP server impl: " + httpServer.getClass().getSimpleName());

    client = new WireMock(wireMockApp);
  }

  private HttpServerFactory getHttpServerFactory() {
    return new StaticExtensionLoader<>(HttpServerFactory.class)
        .setSpecificInstance(options.httpServerFactory())
        .setExtensions(wireMockApp.getExtensions())
        .load();
  }

  public WireMockServer(
      int port,
      Integer httpsPort,
      FileSource fileSource,
      boolean enableBrowserProxying,
      ProxySettings proxySettings,
      Notifier notifier) {
    this(
        wireMockConfig()
            .port(port)
            .httpsPort(httpsPort)
            .fileSource(fileSource)
            .enableBrowserProxying(enableBrowserProxying)
            .proxyVia(proxySettings)
            .notifier(notifier));
  }

  public WireMockServer(
      int port, FileSource fileSource, boolean enableBrowserProxying, ProxySettings proxySettings) {
    this(
        wireMockConfig()
            .port(port)
            .fileSource(fileSource)
            .enableBrowserProxying(enableBrowserProxying)
            .proxyVia(proxySettings));
  }

  public WireMockServer(int port, FileSource fileSource, boolean enableBrowserProxying) {
    this(
        wireMockConfig()
            .port(port)
            .fileSource(fileSource)
            .enableBrowserProxying(enableBrowserProxying));
  }

  public WireMockServer(int port) {
    this(wireMockConfig().port(port));
  }

  public WireMockServer(int port, Integer httpsPort) {
    this(wireMockConfig().port(port).httpsPort(httpsPort));
  }

  public WireMockServer() {
    this(wireMockConfig());
  }

  public WireMockServer(String filenameTemplate) {
    this(wireMockConfig().filenameTemplate(filenameTemplate));
  }

  public void loadMappingsUsing(final MappingsLoader mappingsLoader) {
    wireMockApp.loadMappingsUsing(mappingsLoader);
  }

  public void loadMessageMappingsUsing(final MappingsLoader mappingsLoader) {
    wireMockApp.loadMessageMappingsUsing(mappingsLoader);
  }

  public void addMockServiceRequestListener(RequestListener listener) {
    stubRequestHandler.addRequestListener(listener);
  }

  public void stop() {
    httpServer.stop();
  }

  public WireMockServer startServer() {
    start();
    return this;
  }

  public void start() {
    // Try to ensure this is warmed up on the main thread so that it's inherited by worker threads
    Json.getObjectMapper();
    try {
      httpServer.start();
    } catch (Exception e) {
      throw new FatalStartupException(e);
    }
  }

  /**
   * Gracefully shutdown the server.
   *
   * <p>This method assumes it is being called as the result of an incoming HTTP request.
   */
  @Override
  public void shutdown() {
    final WireMockServer server = this;
    Thread shutdownThread =
        new Thread(
            () -> {
              try {
                // We have to sleep briefly to finish serving the shutdown request before stopping
                // the server, as
                // there's no support in Jetty for shutting down after the current request.
                // See http://stackoverflow.com/questions/4650713
                Thread.sleep(100);
              } catch (InterruptedException e) {
                throw new RuntimeException(e);
              }
              server.stop();
            });
    shutdownThread.start();
  }

  public boolean isHttpEnabled() {
    return !options.getHttpDisabled();
  }

  public boolean isHttpsEnabled() {
    return options.httpsSettings().enabled();
  }

  @Override
  public int port() {
    checkState(
        isRunning() && !options.getHttpDisabled(),
        "Not listening on HTTP port. Either HTTP is not enabled or the WireMock server is stopped.");
    return httpServer.port();
  }

  public int httpsPort() {
    checkState(
        isRunning() && options.httpsSettings().enabled(),
        "Not listening on HTTPS port. Either HTTPS is not enabled or the WireMock server is stopped.");
    return httpServer.httpsPort();
  }

  public String url(String path) {
    return resolve(RelativeUrl.parse(path)).toString();
  }

  public AbsoluteUrl resolve(String pathAndQuery) {
    return resolve(RelativeUrl.parse(pathAndQuery));
  }

  public AbsoluteUrl resolve(RelativeUrl pathAndQuery) {
    return getBaseUrl().resolve(pathAndQuery);
  }

  public AbsoluteUrl resolve(Path path) {
    return getBaseUrl().resolve(path);
  }

  public String baseUrl() {
    return getBaseUrl().toString();
  }

  public BaseUrl getBaseUrl() {
    boolean https = options.httpsSettings().enabled();
    Scheme scheme = https ? SchemeRegistry.https : SchemeRegistry.http;
    int port = https ? httpsPort() : port();

    return BaseUrl.of(scheme, HostAndPort.of(LOCALHOST, Port.of(port)));
  }

  public boolean isRunning() {
    return httpServer.isRunning();
  }

  @Override
  public StubMapping givenThat(MappingBuilder mappingBuilder) {
    return client.register(mappingBuilder);
  }

  @Override
  public StubMapping stubFor(MappingBuilder mappingBuilder) {
    return givenThat(mappingBuilder);
  }

  @Override
  public void editStub(MappingBuilder mappingBuilder) {
    client.editStubMapping(mappingBuilder);
  }

  @Override
  public void removeStub(MappingBuilder mappingBuilder) {
    client.removeStubMapping(mappingBuilder);
  }

  @Override
  public void removeStub(StubMapping stubMapping) {
    client.removeStubMapping(stubMapping);
  }

  @Override
  public void removeStub(UUID id) {
    client.removeStubMapping(id);
  }

  @Override
  public List<StubMapping> getStubMappings() {
    return client.allStubMappings().getMappings();
  }

  @Override
  public StubMapping getSingleStubMapping(UUID id) {
    return client.getStubMapping(id).getItem();
  }

  @Override
  public List<StubMapping> findStubMappingsByMetadata(StringValuePattern pattern) {
    return client.findAllStubsByMetadata(pattern);
  }

  @Override
  public void removeStubMappingsByMetadata(StringValuePattern pattern) {
    client.removeStubsByMetadataPattern(pattern);
  }

  @Override
  public void removeStubMapping(StubMapping stubMapping) {
    wireMockApp.removeStubMapping(stubMapping);
  }

  @Override
  public void removeStubMapping(UUID id) {
    wireMockApp.removeStubMapping(id);
  }

  @Override
  public void verify(RequestPatternBuilder requestPatternBuilder) {
    client.verifyThat(requestPatternBuilder);
  }

  @Override
  public void verify(int count, RequestPatternBuilder requestPatternBuilder) {
    client.verifyThat(count, requestPatternBuilder);
  }

  @Override
  public void verify(
      CountMatchingStrategy countMatchingStrategy, RequestPatternBuilder requestPatternBuilder) {
    client.verifyThat(countMatchingStrategy, requestPatternBuilder);
  }

  @Override
  public List<LoggedRequest> findAll(RequestPatternBuilder requestPatternBuilder) {
    return client.find(requestPatternBuilder);
  }

  @Override
  public List<ServeEvent> getAllServeEvents() {
    return client.getServeEvents();
  }

  @Override
  public void setGlobalFixedDelay(int milliseconds) {
    client.setGlobalFixedDelayVariable(milliseconds);
  }

  @Override
  public List<LoggedRequest> findAllUnmatchedRequests() {
    return client.findAllUnmatchedRequests();
  }

  @Override
  public List<NearMiss> findNearMissesForAllUnmatchedRequests() {
    return client.findNearMissesForAllUnmatchedRequests();
  }

  @Override
  public List<NearMiss> findAllNearMissesFor(RequestPatternBuilder requestPatternBuilder) {
    return client.findAllNearMissesFor(requestPatternBuilder);
  }

  @Override
  public List<NearMiss> findNearMissesFor(LoggedRequest loggedRequest) {
    return client.findTopNearMissesFor(loggedRequest);
  }

  @Override
  public void addStubMapping(StubMapping stubMapping) {
    wireMockApp.addStubMapping(stubMapping);
  }

  @Override
  public void editStubMapping(StubMapping stubMapping) {
    wireMockApp.editStubMapping(stubMapping);
  }

  @Override
  public ListStubMappingsResult listAllStubMappings() {
    return wireMockApp.listAllStubMappings();
  }

  @Override
  public SingleStubMappingResult getStubMapping(UUID id) {
    return wireMockApp.getStubMapping(id);
  }

  @Override
  public void saveMappings() {
    wireMockApp.saveMappings();
  }

  @Override
  public void resetAll() {
    wireMockApp.resetAll();
  }

  @Override
  public void resetRequests() {
    wireMockApp.resetRequests();
  }

  @Override
  public void resetToDefaultMappings() {
    wireMockApp.resetToDefaultMappings();
  }

  @Override
  public GetServeEventsResult getServeEvents() {
    return wireMockApp.getServeEvents();
  }

  @Override
  public GetServeEventsResult getServeEvents(ServeEventQuery query) {
    return wireMockApp.getServeEvents(query);
  }

  @Override
  public SingleServedStubResult getServedStub(UUID id) {
    return wireMockApp.getServedStub(id);
  }

  @Override
  public void resetScenarios() {
    wireMockApp.resetScenarios();
  }

  @Override
  public void resetMappings() {
    wireMockApp.resetMappings();
  }

  @Override
  public VerificationResult countRequestsMatching(RequestPattern requestPattern) {
    return wireMockApp.countRequestsMatching(requestPattern);
  }

  @Override
  public FindRequestsResult findRequestsMatching(RequestPattern requestPattern) {
    return wireMockApp.findRequestsMatching(requestPattern);
  }

  @Override
  public FindRequestsResult findUnmatchedRequests() {
    return wireMockApp.findUnmatchedRequests();
  }

  @Override
  public void removeServeEvent(UUID eventId) {
    wireMockApp.removeServeEvent(eventId);
  }

  @Override
  public FindServeEventsResult removeServeEventsMatching(RequestPattern requestPattern) {
    return wireMockApp.removeServeEventsMatching(requestPattern);
  }

  @Override
  public FindServeEventsResult removeServeEventsForStubsMatchingMetadata(
      StringValuePattern metadataPattern) {
    return wireMockApp.removeServeEventsForStubsMatchingMetadata(metadataPattern);
  }

  @Override
  public void updateGlobalSettings(GlobalSettings newSettings) {
    wireMockApp.updateGlobalSettings(newSettings);
  }

  @Override
  public FindNearMissesResult findNearMissesForUnmatchedRequests() {
    return wireMockApp.findNearMissesForUnmatchedRequests();
  }

  @Override
  public GetScenariosResult getAllScenarios() {
    return wireMockApp.getAllScenarios();
  }

  @Override
  public void resetScenario(String name) {
    wireMockApp.resetScenario(name);
  }

  @Override
  public void setScenarioState(String name, String state) {
    wireMockApp.setScenarioState(name, state);
  }

  @Override
  public FindNearMissesResult findTopNearMissesFor(LoggedRequest loggedRequest) {
    return wireMockApp.findTopNearMissesFor(loggedRequest);
  }

  @Override
  public FindNearMissesResult findTopNearMissesFor(RequestPattern requestPattern) {
    return wireMockApp.findTopNearMissesFor(requestPattern);
  }

  @Override
  public void startRecording(String targetBaseUrl) {
    wireMockApp.startRecording(targetBaseUrl);
  }

  @Override
  public void startRecording(RecordSpec spec) {
    wireMockApp.startRecording(spec);
  }

  @Override
  public void startRecording(RecordSpecBuilder recordSpec) {
    wireMockApp.startRecording(recordSpec);
  }

  @Override
  public SnapshotRecordResult stopRecording() {
    return wireMockApp.stopRecording();
  }

  @Override
  public RecordingStatusResult getRecordingStatus() {
    return wireMockApp.getRecordingStatus();
  }

  @Override
  public SnapshotRecordResult snapshotRecord() {
    return wireMockApp.snapshotRecord();
  }

  @Override
  public SnapshotRecordResult snapshotRecord(RecordSpecBuilder spec) {
    return wireMockApp.snapshotRecord(spec);
  }

  @Override
  public SnapshotRecordResult snapshotRecord(RecordSpec spec) {
    return wireMockApp.snapshotRecord(spec);
  }

  @Override
  public Options getOptions() {
    return options;
  }

  public Stores getStores() {
    return wireMockApp.getStores();
  }

  @Override
  public void shutdownServer() {
    shutdown();
  }

  @Override
  public ListStubMappingsResult findUnmatchedStubs() {
    return wireMockApp.findUnmatchedStubs();
  }

  @Override
  public ListStubMappingsResult findAllStubsByMetadata(StringValuePattern pattern) {
    return wireMockApp.findAllStubsByMetadata(pattern);
  }

  @Override
  public void removeStubsByMetadata(StringValuePattern pattern) {
    wireMockApp.removeStubsByMetadata(pattern);
  }

  @Override
  public void importStubs(StubImport stubImport) {
    wireMockApp.importStubs(stubImport);
  }

  @Override
  public void removeStubMappings(List<StubMapping> stubMappings) {
    wireMockApp.removeStubMappings(stubMappings);
  }

  @Override
  public RemoveStubMappingsResult removeStubMappingsSkippingDerived(
      List<StubMapping> stubMappings) {
    return wireMockApp.removeStubMappingsSkippingDerived(stubMappings);
  }

  @Override
  public RemoveStubMappingsResult removeStubsByMetadataSkippingDerived(StringValuePattern pattern) {
    return wireMockApp.removeStubsByMetadataSkippingDerived(pattern);
  }

  @Override
  public RemoveStubMappingsResult removeMessageStubsByMetadataSkippingDerived(
      StringValuePattern pattern) {
    return wireMockApp.removeMessageStubsByMetadataSkippingDerived(pattern);
  }

  @Override
  public DerivedStubLayers getDerivedStubLayers() {
    return wireMockApp.getDerivedStubLayers();
  }

  @Override
  public GetGlobalSettingsResult getGlobalSettings() {
    return wireMockApp.getGlobalSettings();
  }

  public void checkForUnmatchedRequests() {
    List<LoggedRequest> unmatchedRequests = findAllUnmatchedRequests();
    if (!unmatchedRequests.isEmpty()) {
      List<NearMiss> nearMisses = findNearMissesForAllUnmatchedRequests();
      if (nearMisses.isEmpty()) {
        throw VerificationException.forUnmatchedRequests(unmatchedRequests);
      } else {
        throw VerificationException.forUnmatchedNearMisses(nearMisses);
      }
    }
  }

  public Set<String> getLoadedExtensionNames() {
    return wireMockApp.getLoadedExtensionNames();
  }

  @Override
  public SendChannelMessageResult sendChannelMessage(
      ChannelType type, RequestPattern requestPattern, MessageDefinition message) {
    return wireMockApp.sendChannelMessage(type, requestPattern, message);
  }

  @Override
  public ListMessageChannelsResult listAllMessageChannels() {
    return wireMockApp.listAllMessageChannels();
  }

  @Override
  public SingleMessageChannelResult getMessageChannel(UUID id) {
    return wireMockApp.getMessageChannel(id);
  }

  @Override
  public void removeMessageChannel(UUID id) {
    wireMockApp.removeMessageChannel(id);
  }

  @Override
  public ListChannelProvidersResult listAllChannelProviders() {
    return wireMockApp.listAllChannelProviders();
  }

  @Override
  public SingleChannelProviderResult getChannelProvider(String name) {
    return wireMockApp.getChannelProvider(name);
  }

  @Override
  public ChannelProvider updateChannelProvider(String currentName, ChannelProvider update) {
    return wireMockApp.updateChannelProvider(currentName, update);
  }

  @Override
  public void registerChannelProvider(ChannelProvider provider) {
    wireMockApp.registerChannelProvider(provider);
  }

  @Override
  public void removeChannelProvider(String name) {
    wireMockApp.removeChannelProvider(name);
  }

  @Override
  public LoggedMessageChannel createFixedChannel(FixedChannelDefinition channel) {
    return wireMockApp.createFixedChannel(channel);
  }

  @Override
  public void sendChannelMessage(
      String providerName, String channelName, MessageDefinition message) {
    wireMockApp.sendChannelMessage(providerName, channelName, message);
  }

  @Override
  public SingleMessageStubMappingResult getMessageStubMapping(UUID id) {
    return wireMockApp.getMessageStubMapping(id);
  }

  @Override
  public SingleMessageStubMappingResult editMessageStubMapping(
      MessageStubMapping messageStubMapping) {
    return wireMockApp.editMessageStubMapping(messageStubMapping);
  }

  @Override
  public void addMessageStubMapping(MessageStubMapping messageStubMapping) {
    wireMockApp.addMessageStubMapping(messageStubMapping);
  }

  @Override
  public void removeMessageStubMapping(UUID id) {
    wireMockApp.removeMessageStubMapping(id);
  }

  @Override
  public void resetMessageStubMappings() {
    wireMockApp.resetMessageStubMappings();
  }

  @Override
  public ListMessageStubMappingsResult findAllMessageStubsByMetadata(StringValuePattern pattern) {
    return wireMockApp.findAllMessageStubsByMetadata(pattern);
  }

  @Override
  public void removeMessageStubsByMetadata(StringValuePattern pattern) {
    wireMockApp.removeMessageStubsByMetadata(pattern);
  }

  @Override
  public ListMessageStubMappingsResult listAllMessageStubMappings() {
    return wireMockApp.listAllMessageStubMappings();
  }

  // Stubbing interface methods for message stubs

  @Override
  public MessageStubMapping messageStubFor(MessageStubMappingBuilder builder) {
    return messageStubFor(builder.build());
  }

  @Override
  public MessageStubMapping messageStubFor(MessageStubMapping messageStubMapping) {
    addMessageStubMapping(messageStubMapping);
    return messageStubMapping;
  }

  @Override
  public void removeMessageStub(UUID id) {
    removeMessageStubMapping(id);
  }

  @Override
  public List<MessageStubMapping> getMessageStubMappingsList() {
    return new ArrayList<>(listAllMessageStubMappings().getMessageMappings());
  }

  @Override
  public void resetMessageStubs() {
    resetMessageStubMappings();
  }

  // Message journal methods from Admin interface

  @Override
  public GetMessageServeEventsResult getMessageServeEvents() {
    return wireMockApp.getMessageServeEvents();
  }

  @Override
  public SingleMessageServeEventResult getMessageServeEvent(UUID id) {
    return wireMockApp.getMessageServeEvent(id);
  }

  @Override
  public int countMessageEventsMatching(MessagePattern pattern) {
    return wireMockApp.countMessageEventsMatching(pattern);
  }

  @Override
  public List<MessageServeEvent> findMessageEventsMatching(MessagePattern pattern) {
    return wireMockApp.findMessageEventsMatching(pattern);
  }

  @Override
  public void removeMessageServeEvent(UUID eventId) {
    wireMockApp.removeMessageServeEvent(eventId);
  }

  @Override
  public FindMessageServeEventsResult removeMessageServeEventsMatching(MessagePattern pattern) {
    return wireMockApp.removeMessageServeEventsMatching(pattern);
  }

  @Override
  public FindMessageServeEventsResult removeMessageServeEventsForStubsMatchingMetadata(
      StringValuePattern pattern) {
    return wireMockApp.removeMessageServeEventsForStubsMatchingMetadata(pattern);
  }

  @Override
  public void resetMessageJournal() {
    wireMockApp.resetMessageJournal();
  }

  @Override
  public Optional<MessageServeEvent> waitForMessageEvent(MessagePattern pattern, Duration maxWait) {
    return wireMockApp.waitForMessageEvent(pattern, maxWait);
  }

  @Override
  public List<MessageServeEvent> waitForMessageEvents(
      MessagePattern pattern, int count, Duration maxWait) {
    return wireMockApp.waitForMessageEvents(pattern, count, maxWait);
  }

  // Message journal methods from Stubbing interface

  @Override
  public List<MessageServeEvent> getAllMessageServeEvents() {
    return client.getMessageServeEvents();
  }

  @Override
  public List<MessageServeEvent> findAllMessageEvents(MessagePattern pattern) {
    return client.findMessageEvents(pattern);
  }

  @Override
  public void verifyMessageEvent(MessagePattern pattern) {
    client.verifyThatMessageEvent(pattern);
  }

  @Override
  public void verifyMessageEvent(int expectedCount, MessagePattern pattern) {
    client.verifyThatMessageEvent(expectedCount, pattern);
  }

  @Override
  public void verifyMessageEvent(CountMatchingStrategy expectedCount, MessagePattern pattern) {
    client.verifyThatMessageEvent(expectedCount, pattern);
  }
}
