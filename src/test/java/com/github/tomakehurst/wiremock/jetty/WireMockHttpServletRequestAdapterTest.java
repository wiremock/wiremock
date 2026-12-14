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
package com.github.tomakehurst.wiremock.jetty;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WireMockHttpServletRequestAdapterTest {

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void reportsWhatTheContainerSaysAboutSecurityWhenNotRunningInJetty(boolean containerSaysSecure) {
    HttpServletRequest nonJettyRequest = mock(HttpServletRequest.class);
    when(nonJettyRequest.isSecure()).thenReturn(containerSaysSecure);

    WireMockHttpServletRequestAdapter adapter =
        new WireMockHttpServletRequestAdapter(nonJettyRequest, "", false);

    assertThat(adapter.isSecure(), is(containerSaysSecure));
  }
}
