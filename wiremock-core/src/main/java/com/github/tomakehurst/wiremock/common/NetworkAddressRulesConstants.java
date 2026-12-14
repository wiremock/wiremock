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
package com.github.tomakehurst.wiremock.common;

import static com.github.tomakehurst.wiremock.common.NetworkAddressRange.ALL_RANGES;
import static java.util.Collections.emptySet;

/**
 * The constants of {@link NetworkAddressRules}. They are declared here because this interface has
 * no default methods, so initialising a {@link DefaultNetworkAddressRules} doesn't initialise it.
 * If they were on {@code NetworkAddressRules}, one thread initialising {@code NetworkAddressRules}
 * while another initialises {@code DefaultNetworkAddressRules} could deadlock.
 */
sealed interface NetworkAddressRulesConstants permits NetworkAddressRules {

  NetworkAddressRules ALLOW_ALL = new DefaultNetworkAddressRules(ALL_RANGES, emptySet());
}
