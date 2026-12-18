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
package com.github.tomakehurst.wiremock.http.multipart;

import static com.github.tomakehurst.wiremock.matching.MockRequest.mockRequest;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.github.tomakehurst.wiremock.common.LocalNotifier;
import com.github.tomakehurst.wiremock.common.Notifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PartParserTest {

  final Notifier notifier = mock(Notifier.class);

  @AfterEach
  void cleanUp() {
    LocalNotifier.set(null);
  }

  @Test
  void anUnparseableBodyHasNoPartsAndIsReported() {
    LocalNotifier.set(notifier);

    var parts =
        PartParser.parseFrom(
            mockRequest().header("Content-Type", "multipart/form-data").body("not multipart"));

    assertThat(parts, empty());
    verify(notifier).info(startsWith("Multipart request body could not be parsed: "));
  }
}
