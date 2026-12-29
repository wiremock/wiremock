/*
 * Copyright (C) 2017-2026 Thomas Akehurst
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

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.github.tomakehurst.wiremock.testsupport.TestHttpHeader.withHeader;
import static java.util.Collections.singletonList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.hamcrest.Matchers.anEmptyMap;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.common.FileSource;
import com.github.tomakehurst.wiremock.extension.Parameters;
import com.github.tomakehurst.wiremock.extension.StubMappingTransformer;
import com.github.tomakehurst.wiremock.http.RequestMethod;
import com.github.tomakehurst.wiremock.http.ResponseDefinition;
import com.github.tomakehurst.wiremock.matching.*;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.github.tomakehurst.wiremock.testsupport.WireMatchers;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.skyscreamer.jsonassert.JSONAssert;

public class SnapshotDslAcceptanceTest extends AcceptanceTestBase {

  private WireMockServer targetService;
  private WireMockServer proxyingService;
  private WireMockTestClient client;
  private WireMock adminClient;
  private StubMapping proxyStub;

  @BeforeEach
  public void init() {
    proxyingService =
        new WireMockServer(
            wireMockConfig()
                .dynamicPort()
                .extensions(new TestParameterisedTransformer(), new UrlPathTemplateTransformer())
                .withRootDirectory(setupTempFileRoot().getAbsolutePath()));
    proxyingService.start();
    proxyingService.stubFor(proxyAllTo("http://localhost:" + wireMockServer.port()));

    targetService = wireMockServer;
    proxyStub = targetService.stubFor(any(anyUrl()).willReturn(ok()));

    client = new WireMockTestClient(proxyingService.port());
    WireMock.configureFor(proxyingService.port());
    adminClient = WireMock.create().port(proxyingService.port()).build();
  }

  @AfterEach
  public void proxyServerShutdown() {
    proxyingService.resetMappings();
    proxyingService.stop();
  }

  @Test
  public void snapshotRecordsAllLoggedRequestsWhenNoParametersPassed() throws Exception {
    targetService.stubFor(
        get("/one")
            .willReturn(
                aResponse().withHeader("Content-Type", "text/plain").withBody("Number one")));

    client.get("/one");
    client.query("/two");
    client.postJson("/three", "{ \"counter\": 55 }");

    List<StubMapping> returnedMappings = proxyingService.snapshotRecord().getStubMappings();
    List<StubMapping> serverMappings = proxyingService.getStubMappings();

    assertTrue(
        serverMappings.containsAll(returnedMappings),
        "All of the returned mappings should be present in the server");
    assertThat(returnedMappings.size(), is(3));

    assertThat(returnedMappings.get(2).getRequest().getUrl(), is("/one"));
    assertThat(returnedMappings.get(2).getRequest().getHeaders(), anEmptyMap());
    assertThat(returnedMappings.get(2).getRequest().getMethod(), is(RequestMethod.GET));
    assertThat(
        returnedMappings.get(2).getResponse().getHeaders().getHeader("Content-Type").firstValue(),
        is("text/plain"));
    assertThat(
        returnedMappings.get(2).getResponse().getBodyEntity().getDataAsString(), is("Number one"));

    assertThat(returnedMappings.get(1).getRequest().getUrl(), is("/two"));
    assertThat(returnedMappings.get(1).getRequest().getMethod(), is(RequestMethod.QUERY));

    assertThat(returnedMappings.get(0).getRequest().getUrl(), is("/three"));

    ContentPattern bodyPattern = returnedMappings.get(0).getRequest().getBodyPatterns().get(0);
    assertThat(bodyPattern, instanceOf(EqualToJsonPattern.class));
    JSONAssert.assertEquals("{ \"counter\": 55 }", bodyPattern.getExpected(), true);

    EqualToJsonPattern equalToJsonPattern = (EqualToJsonPattern) bodyPattern;
    assertThat(equalToJsonPattern.isIgnoreArrayOrder(), is(true));
    assertThat(equalToJsonPattern.isIgnoreExtraElements(), is(true));
  }

  @Test
  public void supportsFilteringByCriteria() throws Exception {
    client.get("/things/1");
    client.get("/things/2");
    client.get("/stuff/1");
    client.get("/things/3");
    client.get("/stuff/2");

    List<StubMapping> mappings =
        proxyingService
            .snapshotRecord(
                recordSpec().onlyRequestsMatching(getRequestedFor(urlPathMatching("/things/.*"))))
            .getStubMappings();

    assertThat(mappings.size(), is(3));
    assertThat(mappings, everyItem(WireMatchers.stubMappingWithUrl(urlPathMatching("/things.*"))));
    assertThat(
        mappings, not(hasItem(WireMatchers.stubMappingWithUrl(urlPathMatching("/stuff.*")))));
  }

  @Test
  public void supportsFilteringByServeEventId() throws Exception {
    client.get("/1");
    client.get("/2");
    client.get("/3");

    UUID serveEventId =
        WireMatchers.findServeEventWithUrl(proxyingService.getAllServeEvents(), "/2").getId();

    List<StubMapping> mappings =
        adminClient.takeSnapshotRecording(recordSpec().onlyRequestIds(singletonList(serveEventId)));

    assertThat(mappings.size(), is(1));
    assertThat(mappings.get(0).getRequest().getUrl(), is("/2"));
  }

  @Test
  public void willAllowNonProxiedEventsIfSpecified() throws Exception {
    proxyingService.removeStub(proxyStub);

    client.postJson("/record-this-anyway", "{ \"things\": 123 }");

    List<StubMapping> mappings =
        adminClient.takeSnapshotRecording(recordSpec().allowNonProxied(true));

    assertThat(mappings.size(), is(1));
    assertThat(mappings.get(0).getRequest().getUrl(), is("/record-this-anyway"));
    assertThat(
        mappings.get(0).getRequest().getBodyPatterns().get(0).getExpected(),
        WireMatchers.equalToJson("{ \"things\": 123 }"));
  }

  @Test
  public void supportsRequestHeaderCriteria() {
    client.get("/one", withHeader("Yes", "1"), withHeader("No", "1"));
    client.get("/two", withHeader("Yes", "2"), withHeader("Also-Yes", "BBB"));

    List<StubMapping> mappings =
        snapshotRecord(recordSpec().captureHeader("Yes").captureHeader("Also-Yes", true));

    StringValuePattern yesValuePattern =
        ((SingleMatchMultiValuePattern) mappings.get(1).getRequest().getHeaders().get("Yes"))
            .getValuePattern();
    assertThat(yesValuePattern, instanceOf(EqualToPattern.class));
    assertThat(((EqualToPattern) yesValuePattern).getCaseInsensitive(), nullValue());
    assertFalse(mappings.get(0).getRequest().getHeaders().containsKey("No"));

    StringValuePattern alsoYesValuePattern =
        ((SingleMatchMultiValuePattern) mappings.get(0).getRequest().getHeaders().get("Also-Yes"))
            .getValuePattern();
    assertThat(alsoYesValuePattern, instanceOf(EqualToPattern.class));
    assertThat(((EqualToPattern) alsoYesValuePattern).getCaseInsensitive(), is(true));
  }

  @Test
  public void supportsBodyExtractCriteria() {
    targetService.stubFor(
        get("/small/text")
            .willReturn(aResponse().withHeader("Content-Type", "text/plain").withBody("123")));
    targetService.stubFor(
        get("/large/text")
            .willReturn(
                aResponse()
                    .withHeader("Content-Type", "text/plain")
                    .withBody("12345678901234567")));
    targetService.stubFor(
        get("/small/binary")
            .willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/octet-stream")
                    .withBody(new byte[] {1, 2, 3})));
    targetService.stubFor(
        get("/large/binary")
            .willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/octet-stream")
                    .withBody(new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9})));

    client.get("/small/text");
    client.get("/large/text");
    client.get("/small/binary");
    client.get("/large/binary");

    List<StubMapping> mappings =
        snapshotRecord(recordSpec().extractTextBodiesOver(10).extractBinaryBodiesOver(5));

    assertThat(mappings.size(), is(4));
    assertThat(
        WireMatchers.findMappingWithUrl(mappings, "/small/text")
            .getResponse()
            .getBodyEntity()
            .getFilePath(),
        nullValue());
    assertThat(
        WireMatchers.findMappingWithUrl(mappings, "/large/text")
            .getResponse()
            .getBodyEntity()
            .getFilePath(),
        startsWith("large_text"));
    assertThat(
        WireMatchers.findMappingWithUrl(mappings, "/small/binary")
            .getResponse()
            .getBodyEntity()
            .getFilePath(),
        nullValue());
    assertThat(
        WireMatchers.findMappingWithUrl(mappings, "/large/binary")
            .getResponse()
            .getBodyEntity()
            .getFilePath(),
        startsWith("large_binary"));
  }

  @Test
  public void supportsDisablingRecordedStubPersistence() {
    client.get("/transient");

    List<StubMapping> mappings = snapshotRecord(recordSpec().makeStubsPersistent(false));

    assertThat(WireMatchers.findMappingWithUrl(mappings, "/transient").isPersistent(), nullValue());
  }

  @Test
  void snapshotsKeepTheUrlOfEachRetainedRequestWhenMatchersAreEquivalent() {
    String first = "/lookup?%24page=1&size=10";
    String last = "/lookup?size=10&$page=1";
    client.get(first);
    client.get(last);

    List<StubMapping> scenario = snapshotRecord();
    assertThat(scenario.size(), is(2));
    assertThat(scenario, everyItem(WireMatchers.isInAScenario()));
    assertThat(scenario.get(1).getRequiredScenarioState(), is(Scenario.STARTED));
    assertThat(originatingUrl(scenario.get(1)), is(proxyingService.baseUrl() + first));
    assertThat(originatingUrl(scenario.get(0)), is(proxyingService.baseUrl() + last));

    List<StubMapping> deduplicated = snapshotRecord(recordSpec().ignoreRepeatRequests());
    assertThat(deduplicated.size(), is(1));
    assertThat(originatingUrl(deduplicated.get(0)), is(proxyingService.baseUrl() + last));
  }

  private static String originatingUrl(StubMapping mapping) {
    return mapping
        .getMetadata()
        .getMetadata("wiremock")
        .getMetadata("originatingRequest")
        .getString("absoluteUrl");
  }

  @Test
  public void buildsAScenarioForRepeatedIdenticalRequests() {
    targetService.stubFor(get("/stateful").willReturn(ok("One")));
    client.get("/stateful");

    targetService.stubFor(get("/stateful").willReturn(ok("Two")));
    client.get("/stateful");

    targetService.stubFor(get("/stateful").willReturn(ok("Three")));
    client.get("/stateful");

    // Scenario creation is the default
    List<StubMapping> mappings = snapshotRecord();

    assertThat(client.get("/stateful").content(), is("One"));
    assertThat(client.get("/stateful").content(), is("Two"));
    assertThat(client.get("/stateful").content(), is("Three"));

    assertThat(mappings, everyItem(WireMatchers.isInAScenario()));
    assertThat(mappings.get(2).getRequiredScenarioState(), is(Scenario.STARTED));
    assertThat(mappings.get(1).getRequiredScenarioState(), is("scenario-1-stateful-2"));
    assertThat(mappings.get(0).getRequiredScenarioState(), is("scenario-1-stateful-3"));
  }

  @Test
  public void
      buildsAScenarioForRepeatedRequestsWhenTransformerChangesUrlPatternToUrlPathTemplate() {
    targetService.stubFor(get("/stateful/1").willReturn(ok("One")));
    client.get("/stateful/1");

    targetService.stubFor(get("/stateful/2").willReturn(ok("Two")));
    client.get("/stateful/2");

    List<StubMapping> mappings =
        snapshotRecord(recordSpec().transformers("url-path-template-transformer"));

    assertThat(mappings, everyItem(WireMatchers.isInAScenario()));
  }

  @Test
  public void appliesTransformerWithParameters() {
    client.get("/transform-this");

    List<StubMapping> mappings =
        snapshotRecord(
            recordSpec()
                .transformers("test-transformer")
                .transformerParameters(
                    Parameters.from(Map.of("headerKey", "X-Key", "headerValue", "My value"))));

    assertThat(
        mappings.get(0).getResponse().getHeaders().getHeader("X-Key").firstValue(), is("My value"));
    StubMapping transformed = mappings.get(0);
    assertThat(originatingUrl(transformed), is(proxyingService.baseUrl() + "/transform-this"));
    assertThat(transformed.getMetadata().getBoolean("custom"), is(true));
    assertThat(
        transformed
            .getMetadata()
            .getMetadata("wiremock")
            .getMetadata("originatingRequest")
            .getString("label"),
        is("transformed"));
  }

  @Test
  public void supportsConfigurationOfAutoRequestBodyPatternFactory() {
    client.postJson("/some-json", "{}");
    client.postWithBody("/some-json", "<foo/>", "application/xml", "utf-8");
    client.postWithBody("/some-json", "foo", "application/text", "utf-8");

    List<StubMapping> mappings =
        snapshotRecord(recordSpec().chooseBodyMatchTypeAutomatically(false, false, true));

    EqualToJsonPattern jsonBodyPattern =
        (EqualToJsonPattern) mappings.get(2).getRequest().getBodyPatterns().get(0);
    assertThat(jsonBodyPattern.getEqualToJson(), is("{}"));
    assertThat(jsonBodyPattern.isIgnoreArrayOrder(), is(false));
    assertThat(jsonBodyPattern.isIgnoreExtraElements(), is(false));

    EqualToXmlPattern xmlBodyPattern =
        (EqualToXmlPattern) mappings.get(1).getRequest().getBodyPatterns().get(0);
    assertThat(xmlBodyPattern.getEqualToXml(), is("<foo/>"));

    EqualToPattern textBodyPattern =
        (EqualToPattern) mappings.get(0).getRequest().getBodyPatterns().get(0);
    assertThat(textBodyPattern.getEqualTo(), is("foo"));
    assertThat(textBodyPattern.getCaseInsensitive(), is(true));
  }

  @Test
  public void supportsConfigurationOfRequestBodyPatternFactoryWithEqualToJsonPattern() {
    client.postJson("/some-json", "{}");

    List<StubMapping> mappings =
        snapshotRecord(recordSpec().matchRequestBodyWithEqualToJson(false, true));

    EqualToJsonPattern bodyPattern =
        (EqualToJsonPattern) mappings.get(0).getRequest().getBodyPatterns().get(0);
    assertThat(bodyPattern.isIgnoreArrayOrder(), is(false));
    assertThat(bodyPattern.isIgnoreExtraElements(), is(true));
  }

  @Test
  public void supportsConfigurationOfRequestBodyPatternFactoryWithEqualToXmlPattern() {
    client.postWithBody("/some-json", "<foo/>", "application/xml", "utf-8");

    List<StubMapping> mappings = snapshotRecord(recordSpec().matchRequestBodyWithEqualToXml());

    assertThat(
        mappings.get(0).getRequest().getBodyPatterns().get(0), instanceOf(EqualToXmlPattern.class));
  }

  @Test
  public void supportsConfigurationOfRequestBodyPatternFactoryWithEqualToPattern() {
    client.postWithBody("/some-json", "foo", "application/text", "utf-8");

    List<StubMapping> mappings = snapshotRecord(recordSpec().matchRequestBodyWithEqualTo(true));

    EqualToPattern bodyPattern =
        (EqualToPattern) mappings.get(0).getRequest().getBodyPatterns().get(0);
    assertThat(bodyPattern.getCaseInsensitive(), is(true));
  }

  @Test
  public void defaultsToAutomaticRequestBodyPattern() {
    client.postJson("/some-json", "{}");

    List<StubMapping> mappings = snapshotRecord(recordSpec());

    EqualToJsonPattern bodyPattern =
        (EqualToJsonPattern) mappings.get(0).getRequest().getBodyPatterns().get(0);
    assertThat(bodyPattern, is(new EqualToJsonPattern("{}", true, true)));
  }

  @Test
  public void staticClientIsSupportedWithDefaultSpec() {
    client.get("/get-this");

    snapshotRecord();

    List<StubMapping> serverMappings = proxyingService.getStubMappings();
    assertThat(serverMappings, hasItem(WireMatchers.stubMappingWithUrl("/get-this")));
  }

  @Test
  public void staticClientIsSupportedWithSpecProvided() {
    client.get("/get-this");
    client.get("/but-not-this");

    snapshotRecord(recordSpec().onlyRequestsMatching(getRequestedFor(urlEqualTo("/get-this"))));

    List<StubMapping> serverMappings = proxyingService.getStubMappings();
    assertThat(serverMappings, hasItem(WireMatchers.stubMappingWithUrl("/get-this")));
    assertThat(serverMappings, not(hasItem(WireMatchers.stubMappingWithUrl("/but-not-this"))));
  }

  @Test
  public void instanceClientIsSupportedWithDefaultSpec() {
    client.get("/get-this-too");
    adminClient.takeSnapshotRecording();

    List<StubMapping> serverMappings = proxyingService.getStubMappings();
    assertThat(serverMappings, hasItem(WireMatchers.stubMappingWithUrl("/get-this-too")));
  }

  @Test
  public void instanceClientIsSupportedWithSpecProvided() {
    client.get("/get-this");
    client.get("/but-not-this");

    adminClient.takeSnapshotRecording(
        recordSpec().onlyRequestsMatching(getRequestedFor(urlEqualTo("/get-this"))));

    List<StubMapping> serverMappings = proxyingService.getStubMappings();
    assertThat(serverMappings, hasItem(WireMatchers.stubMappingWithUrl("/get-this")));
    assertThat(serverMappings, not(hasItem(WireMatchers.stubMappingWithUrl("/but-not-this"))));
  }

  public static class TestParameterisedTransformer extends StubMappingTransformer {

    @Override
    public StubMapping transform(StubMapping stubMapping, FileSource files, Parameters parameters) {
      ResponseDefinition newResponse =
          ResponseDefinitionBuilder.like(stubMapping.getResponse())
              .but()
              .withHeader(parameters.getString("headerKey"), parameters.getString("headerValue"))
              .build();
      return stubMapping.transform(
          b ->
              b.setResponse(newResponse)
                  .metadata(
                      metadata ->
                          metadata
                              .attr("custom", true)
                              .attr(
                                  "wiremock",
                                  system ->
                                      system.attr(
                                          "originatingRequest",
                                          origin -> origin.attr("label", "transformed")))));
    }

    @Override
    public boolean applyGlobally() {
      return false;
    }

    @Override
    public String getName() {
      return "test-transformer";
    }
  }

  public static class UrlPathTemplateTransformer extends StubMappingTransformer {

    @Override
    public StubMapping transform(StubMapping stubMapping, FileSource files, Parameters parameters) {
      String urlPath = stubMapping.getRequest().getUrl();
      String pathTemplate = urlPath.replaceAll("/[^/]+$", "/{state_id}");
      return stubMapping.transform(
          b ->
              b.setRequest(
                  stubMapping
                      .getRequest()
                      .transform(rb -> rb.setUrl(WireMock.urlPathTemplate(pathTemplate)))));
    }

    @Override
    public boolean applyGlobally() {
      return false;
    }

    @Override
    public String getName() {
      return "url-path-template-transformer";
    }
  }
}
