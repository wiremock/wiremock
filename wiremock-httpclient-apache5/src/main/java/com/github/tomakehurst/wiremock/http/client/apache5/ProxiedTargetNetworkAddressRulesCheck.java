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
package com.github.tomakehurst.wiremock.http.client.apache5;

import com.github.tomakehurst.wiremock.common.NetworkAddressRules;
import com.github.tomakehurst.wiremock.common.ProhibitedNetworkAddressException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.ExecChain;
import org.apache.hc.client5.http.classic.ExecChainHandler;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HttpException;

/**
 * Applies the network address rules to the target of a request routed via an upstream proxy.
 *
 * <p>On a direct connection the rules are enforced when the target is resolved. Via a proxy only
 * the proxy's own address is resolved, so the target has to be checked separately before the
 * request is handed over. A target with no locally resolvable IPv4 address cannot be checked
 * against address rules and is refused.
 */
class ProxiedTargetNetworkAddressRulesCheck implements ExecChainHandler {

  private final NetworkAddressRules networkAddressRules;
  private final DnsResolver rulesAdheringDnsResolver;

  ProxiedTargetNetworkAddressRulesCheck(
      NetworkAddressRules networkAddressRules, DnsResolver rulesAdheringDnsResolver) {
    this.networkAddressRules = networkAddressRules;
    this.rulesAdheringDnsResolver = rulesAdheringDnsResolver;
  }

  @Override
  public ClassicHttpResponse execute(
      ClassicHttpRequest request, ExecChain.Scope scope, ExecChain chain)
      throws IOException, HttpException {
    if (scope.route.getProxyHost() != null && !networkAddressRules.isAllowedAll()) {
      if (permittedAddressesOf(scope.route.getTargetHost().getHostName()).length == 0) {
        throw new ProhibitedNetworkAddressException();
      }
    }

    return chain.proceed(request, scope);
  }

  private InetAddress[] permittedAddressesOf(String targetHost) {
    try {
      return rulesAdheringDnsResolver.resolve(targetHost);
    } catch (UnknownHostException e) {
      return new InetAddress[0];
    }
  }
}
