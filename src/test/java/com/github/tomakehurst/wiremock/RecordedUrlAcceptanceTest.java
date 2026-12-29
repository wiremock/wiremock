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
package com.github.tomakehurst.wiremock;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.github.tomakehurst.wiremock.common.Metadata;
import com.github.tomakehurst.wiremock.common.SingleRootFileSource;
import com.github.tomakehurst.wiremock.common.filemaker.FilenameMaker;
import com.github.tomakehurst.wiremock.standalone.JsonFileMappingsSource;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.github.tomakehurst.wiremock.testsupport.WireMockTestClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RecordedUrlAcceptanceTest extends AcceptanceTestBase {
  @Test
  void mappingsSourceReceivesOriginalUrlsBeforeSavingAndCanReloadThem(@TempDir Path root)
      throws Exception {
    Path mappings = Files.createDirectory(root.resolve("mappings"));
    List<Metadata> received = new ArrayList<>();
    var source =
        new JsonFileMappingsSource(
            new SingleRootFileSource(mappings.toFile()), new FilenameMaker()) {
          @Override
          public void save(List<StubMapping> batch) {
            batch.forEach(mapping -> received.add(mapping.getMetadata()));
            super.save(batch);
          }
        };
    var proxy =
        new WireMockServer(
            wireMockConfig()
                .dynamicPort()
                .withRootDirectory(root.toString())
                .mappingSource(source));
    proxy.start();
    try {
      wireMockServer.stubFor(get(anyUrl()).willReturn(ok("recorded")));
      var client = new WireMockTestClient(proxy.port());
      var paths =
          List.of(
              "/resource/1",
              "/inventory?query=blue",
              "/resources?%24page=1&%24size=10",
              "/search?q=a+b&q=a%20b&slash=%2F&q=%25&empty=&&flag&unicode=%E2%9C%93");
      proxy.startRecording(wireMockServer.baseUrl());
      for (String path : paths) {
        assertEquals(200, client.get(path).statusCode());
      }
      proxy.stopRecording();

      Set<Metadata> expected =
          paths.stream()
              .map(
                  path ->
                      new Metadata(
                          Map.of(
                              "wiremock",
                              Map.of(
                                  "originatingRequest",
                                  Map.of("absoluteUrl", proxy.baseUrl() + path)))))
              .collect(Collectors.toSet());
      assertEquals(paths.size(), received.size());
      assertEquals(expected, new HashSet<>(received));

      proxy.resetToDefaultMappings();
      assertEquals(
          expected,
          proxy.getStubMappings().stream()
              .map(StubMapping::getMetadata)
              .collect(Collectors.toSet()));
      assertEquals("recorded", client.get("/resources?%24size=10&%24page=1").content());
    } finally {
      proxy.stop();
    }
  }
}
