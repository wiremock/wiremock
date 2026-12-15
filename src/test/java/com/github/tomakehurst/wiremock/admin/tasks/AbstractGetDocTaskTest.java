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
package com.github.tomakehurst.wiremock.admin.tasks;

import static com.github.tomakehurst.wiremock.matching.MockRequest.mockRequest;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import com.github.tomakehurst.wiremock.common.url.PathParams;
import com.github.tomakehurst.wiremock.core.Admin;
import com.github.tomakehurst.wiremock.http.ResponseDefinition;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.net.HttpURLConnection;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class AbstractGetDocTaskTest {

  @Test
  void returnsNotFoundWhenDocIsNotOnTheClasspath() {
    AbstractGetDocTask task =
        new AbstractGetDocTask() {
          @Override
          protected String getMimeType() {
            return "text/html";
          }

          @Override
          protected String getFilePath() {
            return "not-packaged-doc.html";
          }
        };

    ResponseDefinition response =
        task.execute(Mockito.mock(Admin.class), ServeEvent.of(mockRequest()), PathParams.empty());

    assertThat(response.getStatus(), is(HttpURLConnection.HTTP_NOT_FOUND));
  }
}
