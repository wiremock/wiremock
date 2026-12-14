/*
 * Copyright (C) 2020-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock.http.ssl;

import java.net.InetAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;

public class TrustSpecificHostsStrategy implements TrustStrategy {

  private final List<String> trustedHosts;

  public TrustSpecificHostsStrategy(List<String> trustedHosts) {
    this.trustedHosts = new ArrayList<>(trustedHosts);
  }

  @Override
  public boolean isTrusted(X509Certificate[] chain, String authType) {
    return false;
  }

  @Override
  public boolean isTrusted(X509Certificate[] chain, String authType, Socket socket) {
    String tlsPeerHost = tlsPeerHostOf(socket);
    if (tlsPeerHost == null) {
      return false;
    }

    if (trustedHosts.contains(tlsPeerHost)) {
      return true;
    }

    // Via an upstream proxy the socket is connected to the proxy, so its address says nothing
    // about the host the TLS session is with.
    InetAddress connectedAddress = socket.getInetAddress();
    return isAnAddressOf(tlsPeerHost, connectedAddress)
        && (trustedHosts.contains(connectedAddress.getHostName())
            || trustedHosts.contains(connectedAddress.getHostAddress()));
  }

  private static String tlsPeerHostOf(Socket socket) {
    if (!(socket instanceof SSLSocket)) {
      return null;
    }

    SSLSession handshakeSession = ((SSLSocket) socket).getHandshakeSession();
    return handshakeSession != null ? handshakeSession.getPeerHost() : null;
  }

  private static boolean isAnAddressOf(String host, InetAddress address) {
    try {
      return Arrays.asList(InetAddress.getAllByName(host)).contains(address);
    } catch (UnknownHostException e) {
      return false;
    }
  }

  @Override
  public boolean isTrusted(X509Certificate[] chain, String authType, SSLEngine engine) {
    return false;
  }
}
