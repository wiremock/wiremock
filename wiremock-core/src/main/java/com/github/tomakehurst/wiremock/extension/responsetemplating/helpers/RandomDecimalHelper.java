/*
 * Copyright (C) 2021-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock.extension.responsetemplating.helpers;

import static com.github.tomakehurst.wiremock.extension.responsetemplating.helpers.HelperUtils.coerceToDouble;

import com.github.jknack.handlebars.Options;
import java.io.IOException;
import java.util.concurrent.ThreadLocalRandom;

public class RandomDecimalHelper extends HandlebarsHelper<Void> {

  @Override
  public Object apply(Void context, Options options) throws IOException {
    // Double.MIN_VALUE is the smallest positive double, so the lowest default is -Double.MAX_VALUE
    double lowerBound = coerceToDouble(options.hash("lower", -Double.MAX_VALUE));
    double upperBound = coerceToDouble(options.hash("upper", Double.MAX_VALUE));

    if (Double.isInfinite(upperBound - lowerBound)) {
      // Java 17 rejects a range whose width overflows, so pick from the halved range and scale back
      return ThreadLocalRandom.current().nextDouble(lowerBound / 2, upperBound / 2) * 2;
    }
    return ThreadLocalRandom.current().nextDouble(lowerBound, upperBound);
  }
}
