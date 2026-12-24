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
package com.github.tomakehurst.wiremock.junit5;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import com.github.tomakehurst.wiremock.http.client.apache5.ApacheHttpClientFactory;
import ignored.ContextStoreLifecycleTestCases;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.platform.testkit.engine.EngineTestKit;
import org.junit.platform.testkit.engine.Events;

class JUnitJupiterExtensionContextStoreTest {

  record StoreSnapshot(
      WireMockRuntimeInfo beforeAllInfo,
      WireMockRuntimeInfo beforeEachInfo,
      WireMockRuntimeInfo currentInfo,
      WireMockRuntimeInfo parentClassInfo) {}

  static class CollaboratingExtension
      implements BeforeAllCallback, BeforeEachCallback, ParameterResolver {

    private static final ExtensionContext.Namespace LOCAL_NAMESPACE =
        ExtensionContext.Namespace.create(CollaboratingExtension.class);

    @Override
    public void beforeAll(ExtensionContext context) {
      WireMockExtension.getRuntimeInfo(context)
          .ifPresent(info -> context.getStore(LOCAL_NAMESPACE).put("beforeAllInfo", info));
    }

    @Override
    public void beforeEach(ExtensionContext context) {
      WireMockRuntimeInfo directStoreLookup =
          context
              .getStore(ExtensionContext.Namespace.create(WireMockExtension.class))
              .get(WireMockRuntimeInfo.class, WireMockRuntimeInfo.class);
      WireMockRuntimeInfo helperLookup = WireMockExtension.getRuntimeInfo(context).orElse(null);
      assertThat(helperLookup, is(sameInstance(directStoreLookup)));
      if (helperLookup != null) {
        context.getStore(LOCAL_NAMESPACE).put("beforeEachInfo", helperLookup);
      }
    }

    @Override
    public boolean supportsParameter(
        ParameterContext parameterContext, ExtensionContext extensionContext) {
      return parameterContext.getParameter().getType().equals(StoreSnapshot.class);
    }

    @Override
    public Object resolveParameter(
        ParameterContext parameterContext, ExtensionContext extensionContext) {
      WireMockRuntimeInfo beforeAllInfo =
          extensionContext
              .getStore(LOCAL_NAMESPACE)
              .get("beforeAllInfo", WireMockRuntimeInfo.class);
      WireMockRuntimeInfo beforeEachInfo =
          extensionContext
              .getStore(LOCAL_NAMESPACE)
              .get("beforeEachInfo", WireMockRuntimeInfo.class);
      WireMockRuntimeInfo currentInfo =
          WireMockExtension.getRuntimeInfo(extensionContext).orElse(null);
      WireMockRuntimeInfo parentClassInfo =
          extensionContext
              .getParent()
              .flatMap(ExtensionContext::getParent)
              .flatMap(WireMockExtension::getRuntimeInfo)
              .orElse(null);
      return new StoreSnapshot(beforeAllInfo, beforeEachInfo, currentInfo, parentClassInfo);
    }
  }

  @Nested
  @WireMockTest
  @ExtendWith(CollaboratingExtension.class)
  class DeclarativeStoreAccessTest {

    @Test
    void other_extension_reads_declarative_runtime_info_from_store(
        WireMockRuntimeInfo injectedInfo, StoreSnapshot snapshot) throws Exception {
      assertThat(snapshot.currentInfo(), is(notNullValue()));
      assertThat(snapshot.currentInfo(), is(sameInstance(injectedInfo)));
      assertThat(snapshot.beforeAllInfo(), is(sameInstance(injectedInfo)));
      assertThat(snapshot.beforeEachInfo(), is(sameInstance(injectedInfo)));

      snapshot.currentInfo().getWireMock().register(get("/from-store").willReturn(ok()));
      try (CloseableHttpClient client = ApacheHttpClientFactory.createClient();
          CloseableHttpResponse response =
              client.execute(
                  new HttpGet(snapshot.currentInfo().getHttpBaseUrl() + "/from-store"))) {
        assertThat(response.getCode(), is(200));
      }
    }
  }

  @Nested
  @WireMockTest
  @ExtendWith(CollaboratingExtension.class)
  @TestMethodOrder(OrderAnnotation.class)
  class NestedStoreIsolationTest {

    @Test
    @Order(1)
    void outer_stores_runtime_info(WireMockRuntimeInfo info, StoreSnapshot snapshot) {
      assertThat(snapshot.currentInfo(), is(sameInstance(info)));
    }

    @Nested
    @WireMockTest
    @ExtendWith(CollaboratingExtension.class)
    class OverriddenNested {
      @Test
      void nested_declarative_has_its_own_runtime_info(
          WireMockRuntimeInfo nestedInfo, StoreSnapshot snapshot) {
        assertThat(snapshot.currentInfo(), is(sameInstance(nestedInfo)));
        assertThat(snapshot.parentClassInfo(), is(notNullValue()));
        assertThat(snapshot.currentInfo(), is(not(sameInstance(snapshot.parentClassInfo()))));
      }
    }

    @Nested
    class InheritedNested {
      @Test
      void nested_without_annotation_inherits_outer_runtime_info(
          WireMockRuntimeInfo outerInfo, StoreSnapshot snapshot) {
        assertThat(snapshot.currentInfo(), is(sameInstance(outerInfo)));
      }
    }
  }

  @Nested
  @ExtendWith(CollaboratingExtension.class)
  class StaticProgrammaticStoreAccessTest {

    @Order(1)
    @RegisterExtension
    static WireMockExtension wm =
        WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @Test
    void other_extension_reads_static_programmatic_runtime_info_from_store(StoreSnapshot snapshot) {
      assertThat(snapshot.currentInfo(), is(notNullValue()));
      assertThat(snapshot.currentInfo().getHttpPort(), is(wm.getPort()));
    }
  }

  @Nested
  class NonStaticProgrammaticStoreAccessTest {

    @Order(1)
    @RegisterExtension
    WireMockExtension wm =
        WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @Order(2)
    @RegisterExtension
    CollaboratingExtension collaborator = new CollaboratingExtension();

    @Test
    void other_extension_reads_non_static_programmatic_runtime_info_from_store(
        StoreSnapshot snapshot) {
      assertThat(snapshot.currentInfo(), is(notNullValue()));
      assertThat(snapshot.beforeEachInfo(), is(sameInstance(snapshot.currentInfo())));
      assertThat(snapshot.currentInfo().getHttpPort(), is(wm.getPort()));
    }
  }

  @Nested
  @WireMockTest
  @ExtendWith(CollaboratingExtension.class)
  class DeclarativeAndProgrammaticMixPrefersDeclarativeInStoreTest {

    @RegisterExtension
    static WireMockExtension wm =
        WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @Test
    void declarative_runtime_info_is_not_overwritten_by_programmatic_extension(
        WireMockRuntimeInfo declarativeInfo, StoreSnapshot snapshot) {
      assertThat(snapshot.currentInfo(), is(sameInstance(declarativeInfo)));
      assertThat(snapshot.currentInfo().getHttpPort(), is(not(wm.getPort())));
    }
  }

  @Test
  void clears_store_when_declarative_server_stops() {
    ContextStoreLifecycleTestCases.RecordingLifecycleExtension.reset();

    Events events =
        EngineTestKit.engine("junit-jupiter")
            .selectors(
                selectClass(
                    ContextStoreLifecycleTestCases.DeclarativeOuterProbeRunsAfterWireMockStops
                        .class))
            .execute()
            .testEvents();

    events.assertStatistics(stats -> stats.succeeded(1));
    assertThat(
        ContextStoreLifecycleTestCases.RecordingLifecycleExtension.beforeAllInfo, is(nullValue()));
    assertThat(
        ContextStoreLifecycleTestCases.RecordingLifecycleExtension.beforeEachInfo,
        is(notNullValue()));
    assertThat(
        ContextStoreLifecycleTestCases.RecordingLifecycleExtension.afterEachInfo,
        is(notNullValue()));
    assertThat(
        ContextStoreLifecycleTestCases.RecordingLifecycleExtension.afterAllInfo, is(nullValue()));
  }

  @Test
  void keeps_store_populated_for_after_callbacks_that_run_before_wiremock_stops() {
    ContextStoreLifecycleTestCases.RecordingLifecycleExtension.reset();

    Events events =
        EngineTestKit.engine("junit-jupiter")
            .selectors(
                selectClass(
                    ContextStoreLifecycleTestCases.DeclarativeInnerProbeRunsWhileWireMockActive
                        .class))
            .execute()
            .testEvents();

    events.assertStatistics(stats -> stats.succeeded(1));
    assertThat(
        ContextStoreLifecycleTestCases.RecordingLifecycleExtension.beforeAllInfo,
        is(notNullValue()));
    assertThat(
        ContextStoreLifecycleTestCases.RecordingLifecycleExtension.beforeEachInfo,
        is(notNullValue()));
    assertThat(
        ContextStoreLifecycleTestCases.RecordingLifecycleExtension.afterEachInfo,
        is(notNullValue()));
    assertThat(
        ContextStoreLifecycleTestCases.RecordingLifecycleExtension.afterAllInfo,
        is(notNullValue()));
  }

  @Test
  void clears_store_when_non_static_programmatic_server_stops() {
    ContextStoreLifecycleTestCases.RecordingLifecycleExtension.reset();

    Events events =
        EngineTestKit.engine("junit-jupiter")
            .selectors(
                selectClass(
                    ContextStoreLifecycleTestCases.NonStaticProgrammaticLifecycleCase.class))
            .execute()
            .testEvents();

    events.assertStatistics(stats -> stats.succeeded(1));
    assertThat(
        ContextStoreLifecycleTestCases.RecordingLifecycleExtension.beforeEachInfo, is(nullValue()));
    assertThat(
        ContextStoreLifecycleTestCases.RecordingLifecycleExtension.afterEachInfo, is(nullValue()));
  }
}
