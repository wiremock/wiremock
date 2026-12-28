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
package ignored;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.RegisterExtension;

public class ContextStoreLifecycleTestCases {

  public static class RecordingLifecycleExtension
      implements BeforeAllCallback, BeforeEachCallback, AfterEachCallback, AfterAllCallback {

    public static WireMockRuntimeInfo beforeAllInfo;
    public static WireMockRuntimeInfo beforeEachInfo;
    public static WireMockRuntimeInfo afterEachInfo;
    public static WireMockRuntimeInfo afterAllInfo;

    public static void reset() {
      beforeAllInfo = null;
      beforeEachInfo = null;
      afterEachInfo = null;
      afterAllInfo = null;
    }

    @Override
    public void beforeAll(ExtensionContext context) {
      beforeAllInfo = WireMockExtension.getRuntimeInfo(context).orElse(null);
    }

    @Override
    public void beforeEach(ExtensionContext context) {
      beforeEachInfo = WireMockExtension.getRuntimeInfo(context).orElse(null);
    }

    @Override
    public void afterEach(ExtensionContext context) {
      afterEachInfo = WireMockExtension.getRuntimeInfo(context).orElse(null);
    }

    @Override
    public void afterAll(ExtensionContext context) {
      afterAllInfo = WireMockExtension.getRuntimeInfo(context).orElse(null);
    }
  }

  @ExtendWith(RecordingLifecycleExtension.class)
  @WireMockTest
  public static class DeclarativeOuterProbeRunsAfterWireMockStops {
    @Test
    void test(WireMockRuntimeInfo runtimeInfo) {
      assertNotNull(runtimeInfo);
    }
  }

  @WireMockTest
  @ExtendWith(RecordingLifecycleExtension.class)
  public static class DeclarativeInnerProbeRunsWhileWireMockActive {
    @Test
    void test(WireMockRuntimeInfo runtimeInfo) {
      assertEquals(runtimeInfo, RecordingLifecycleExtension.beforeEachInfo);
    }
  }

  public static class NonStaticProgrammaticLifecycleCase {
    @Order(1)
    @RegisterExtension
    RecordingLifecycleExtension probe = new RecordingLifecycleExtension();

    @Order(2)
    @RegisterExtension
    WireMockExtension wm =
        WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    @Test
    void test() {
      assertTrue(wm.getPort() > 0);
    }
  }
}
