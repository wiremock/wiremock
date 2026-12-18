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

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.Options;
import com.github.tomakehurst.wiremock.http.AdminRequestHandler;
import com.github.tomakehurst.wiremock.http.StubRequestHandler;
import com.github.tomakehurst.wiremock.message.MessageStubRequestHandler;
import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * In this build the admin assets are a plain directory on the classpath, but users get them from
 * the WireMock jar, which Jetty has to mount. These tests add a jar so that they cover that case.
 */
class ServerRestartAcceptanceTest {

  private static final String ASSET_IN_JAR = "/__admin/recorder/from-jar.txt";

  @TempDir Path tempDir;

  private ClassLoader originalContextClassLoader;
  private URLClassLoader assetsJarClassLoader;
  private WireMockServer wireMockServer;
  private ServletContextHandler adminContext;

  @BeforeEach
  void createServerWithAssetsInJar() throws Exception {
    originalContextClassLoader = Thread.currentThread().getContextClassLoader();
    URL assetsJar = createAssetsJar().toUri().toURL();
    assetsJarClassLoader = new URLClassLoader(new URL[] {assetsJar}, originalContextClassLoader);

    Thread.currentThread().setContextClassLoader(assetsJarClassLoader);
    wireMockServer =
        new WireMockServer(
            wireMockConfig()
                .dynamicPort()
                .dynamicHttpsPort()
                .httpServerFactory(AdminContextExposingHttpServer::new));
  }

  @AfterEach
  void cleanUp() throws Exception {
    Thread.currentThread().setContextClassLoader(originalContextClassLoader);
    if (wireMockServer != null) {
      wireMockServer.stop();
    }
    assetsJarClassLoader.close();
  }

  @Test
  void servesStubsAdminApiAndAdminAssetsAfterEachRestart() {
    wireMockServer.stubFor(get("/stubbed").willReturn(ok("still here")));

    wireMockServer.start();
    assertServerWorks();

    for (int restart = 1; restart <= 3; restart++) {
      wireMockServer.stop();
      wireMockServer.start();
      assertServerWorks();
    }
  }

  @Test
  void restartsFromAThreadWithADifferentContextClassLoader() {
    wireMockServer.stubFor(get("/stubbed").willReturn(ok("still here")));
    wireMockServer.start();
    wireMockServer.stop();

    Thread.currentThread().setContextClassLoader(null);
    wireMockServer.start();

    assertServerWorks();
  }

  @Test
  void doesNotAddAdminAliasChecksOnRestart() {
    wireMockServer.stubFor(get("/stubbed").willReturn(ok("still here")));
    wireMockServer.start();
    assertServerWorks();
    int aliasChecks = adminContext.getAliasChecks().size();

    for (int restart = 1; restart <= 3; restart++) {
      wireMockServer.stop();
      wireMockServer.start();
      assertServerWorks();
    }

    assertThat(adminContext.getAliasChecks(), hasSize(aliasChecks));
  }

  private void assertServerWorks() {
    WireMockTestClient client = new WireMockTestClient(wireMockServer.port());

    assertThat(client.get("/stubbed").content(), is("still here"));
    assertThat(client.get("/__admin/mappings").statusCode(), is(200));
    assertThat(client.get("/__admin/swagger-ui/").statusCode(), is(200));

    WireMockResponse assetInJar = client.get(ASSET_IN_JAR);
    assertThat(assetInJar.statusCode(), is(200));
    assertThat(assetInJar.content(), is("from the jar"));
  }

  private Path createAssetsJar() throws IOException {
    Path jar = tempDir.resolve("assets.jar");
    try (OutputStream out = Files.newOutputStream(jar);
        JarOutputStream jarOut = new JarOutputStream(out)) {
      jarOut.putNextEntry(new JarEntry("assets/"));
      jarOut.closeEntry();
      jarOut.putNextEntry(new JarEntry("assets/recorder/"));
      jarOut.closeEntry();
      jarOut.putNextEntry(new JarEntry("assets/recorder/from-jar.txt"));
      jarOut.write("from the jar".getBytes(UTF_8));
      jarOut.closeEntry();
    }
    return jar;
  }

  private class AdminContextExposingHttpServer extends CustomHttpServer {
    AdminContextExposingHttpServer(
        Options options,
        AdminRequestHandler adminRequestHandler,
        StubRequestHandler stubRequestHandler,
        MessageStubRequestHandler messageStubRequestHandler) {
      super(options, adminRequestHandler, stubRequestHandler, messageStubRequestHandler);
    }

    @Override
    protected void decorateAdminServiceContextAfterConfig(
        ServletContextHandler adminServiceContext) {
      adminContext = adminServiceContext;
    }
  }
}
