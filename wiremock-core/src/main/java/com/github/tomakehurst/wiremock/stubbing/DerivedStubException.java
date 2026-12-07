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
package com.github.tomakehurst.wiremock.stubbing;

import com.github.tomakehurst.wiremock.common.ConflictException;
import com.github.tomakehurst.wiremock.common.Errors;

public class DerivedStubException extends ConflictException {

  public static final String TITLE = "Stub is derived";

  public DerivedStubException(String source) {
    super(Errors.singleWithDetail(409, TITLE, detailFor(source)));
  }

  public DerivedStubException(Errors errors) {
    super(errors);
  }

  public static String detailFor(String source) {
    return "Derived from " + source + "; edit the source instead";
  }
}
