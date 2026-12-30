/*
 * Copyright (C) 2016-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock.verification;

import com.github.tomakehurst.wiremock.matching.MatchResult;
import com.github.tomakehurst.wiremock.matching.MemoizingMatchResult;
import com.github.tomakehurst.wiremock.matching.RequestMatcherExtension;
import com.github.tomakehurst.wiremock.matching.RequestPattern;
import com.github.tomakehurst.wiremock.stubbing.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public class NearMissCalculator {

  public static final int NEAR_MISS_COUNT = 3;

  public static final Comparator<NearMiss> NEAR_MISS_ASCENDING_COMPARATOR = Comparable::compareTo;

  private final StubMappings stubMappings;
  private final RequestJournal requestJournal;
  private final Scenarios scenarios;
  private final Map<String, RequestMatcherExtension> customMatchers;

  public NearMissCalculator(
      StubMappings stubMappings, RequestJournal requestJournal, Scenarios scenarios) {
    this(stubMappings, requestJournal, scenarios, Map.of());
  }

  public NearMissCalculator(
      StubMappings stubMappings,
      RequestJournal requestJournal,
      Scenarios scenarios,
      Map<String, RequestMatcherExtension> customMatchers) {
    this.stubMappings = stubMappings;
    this.requestJournal = requestJournal;
    this.scenarios = scenarios;
    this.customMatchers = customMatchers;
  }

  public List<NearMiss> findNearestTo(final LoggedRequest request) {
    List<NearMiss> nearest = new ArrayList<>(NEAR_MISS_COUNT);
    for (StubMapping stubMapping : stubMappings.getAll()) {
      MatchResult matchResult =
          new MemoizingMatchResult(stubMapping.getRequest().match(request, customMatchers));
      String actualScenarioState = getScenarioStateOrNull(stubMapping);
      retainNearest(nearest, new NearMiss(request, stubMapping, matchResult, actualScenarioState));
    }
    return nearest;
  }

  private String getScenarioStateOrNull(StubMapping stubMapping) {
    if (!stubMapping.isInScenario()) {
      return null;
    }

    Scenario scenario = scenarios.getByName(stubMapping.getScenarioName());
    return scenario != null ? scenario.getState() : null;
  }

  public List<NearMiss> findNearestTo(final RequestPattern requestPattern) {
    List<NearMiss> nearest = new ArrayList<>(NEAR_MISS_COUNT);
    for (ServeEvent event : requestJournal.getAllServeEvents()) {
      LoggedRequest request = event.getRequest();
      MatchResult matchResult =
          new MemoizingMatchResult(requestPattern.match(request, customMatchers));
      retainNearest(nearest, new NearMiss(request, requestPattern, matchResult));
    }
    return nearest;
  }

  private static void retainNearest(List<NearMiss> nearest, NearMiss candidate) {
    // Insert after equal distances to preserve encounter order, including ties at the cutoff.
    int index = nearest.size();
    while (index > 0
        && NEAR_MISS_ASCENDING_COMPARATOR.compare(candidate, nearest.get(index - 1)) < 0) {
      index--;
    }
    if (index == NEAR_MISS_COUNT) {
      return;
    }

    if (nearest.size() == NEAR_MISS_COUNT) {
      nearest.remove(NEAR_MISS_COUNT - 1);
    }
    nearest.add(index, candidate);
  }
}
