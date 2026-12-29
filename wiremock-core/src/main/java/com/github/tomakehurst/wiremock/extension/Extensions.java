/*
 * Copyright (C) 2023-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock.extension;

import static com.github.tomakehurst.wiremock.common.Exceptions.throwUnchecked;
import static com.github.tomakehurst.wiremock.extension.ExtensionLoader.valueAssignableFrom;
import static java.util.stream.Collectors.toMap;

import com.github.jknack.handlebars.Helper;
import com.github.tomakehurst.wiremock.common.Exceptions;
import com.github.tomakehurst.wiremock.common.FileSource;
import com.github.tomakehurst.wiremock.core.Admin;
import com.github.tomakehurst.wiremock.core.Options;
import com.github.tomakehurst.wiremock.extension.responsetemplating.LazyTemplateEngine;
import com.github.tomakehurst.wiremock.extension.responsetemplating.MessageTemplateTransformer;
import com.github.tomakehurst.wiremock.extension.responsetemplating.ResponseTemplateTransformer;
import com.github.tomakehurst.wiremock.extension.responsetemplating.TemplateEngine;
import com.github.tomakehurst.wiremock.http.client.HttpClient;
import com.github.tomakehurst.wiremock.http.client.HttpClientFactory;
import com.github.tomakehurst.wiremock.http.client.LazyHttpClient;
import com.github.tomakehurst.wiremock.http.client.LazyHttpClientFactory;
import com.github.tomakehurst.wiremock.proxy.ProxiedHostnameRewriteResponseTransformer;
import com.github.tomakehurst.wiremock.store.Stores;
import com.github.tomakehurst.wiremock.stubbing.DerivedStubLayers;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.wiremock.webhooks.WebhookTransformer;
import org.wiremock.webhooks.Webhooks;

public class Extensions implements WireMockServices {

  public static final Extensions NONE =
      new Extensions(new ExtensionDeclarations(), null, null, null, null);

  private final ExtensionDeclarations extensionDeclarations;
  private final Admin admin;

  private final Options options;
  private final Stores stores;
  private final FileSource files;
  private final DerivedStubLayers derivedStubLayers;

  private TemplateEngine templateEngine;

  private HttpClientFactory httpClientFactory;

  private final Map<String, Extension> loadedExtensions;

  public Extensions(
      ExtensionDeclarations extensionDeclarations,
      Admin admin,
      Options options,
      Stores stores,
      FileSource files) {
    this(extensionDeclarations, admin, options, stores, files, null);
  }

  public Extensions(
      ExtensionDeclarations extensionDeclarations,
      Admin admin,
      Options options,
      Stores stores,
      FileSource files,
      DerivedStubLayers derivedStubLayers) {
    this.derivedStubLayers = derivedStubLayers;
    this.extensionDeclarations = extensionDeclarations;
    this.admin = admin;
    this.options = options;
    this.stores = stores;
    this.files = files;

    loadedExtensions = new LinkedHashMap<>();
  }

  public void load() {
    Stream.concat(
            extensionDeclarations.getClassNames().stream().map(Extensions::loadClass),
            extensionDeclarations.getClasses().stream())
        .map(Extensions::load)
        .forEach(
            extension -> {
              if (loadedExtensions.containsKey(extension.getName())) {
                throw new IllegalArgumentException(
                    "Duplicate extension name: " + extension.getName());
              }
              loadedExtensions.put(extension.getName(), extension);
            });

    loadedExtensions.putAll(extensionDeclarations.getInstances());

    if (options.isExtensionScanningEnabled()) {
      loadedExtensions.putAll(
          loadExtensionsAsServices()
              .collect(
                  toMap(
                      Extension::getName,
                      Function.identity(),
                      (e1, e2) -> {
                        throw new IllegalStateException(
                            "Duplicate extension name: " + e1.getName());
                      },
                      LinkedHashMap::new)));
    }

    final Stream<ExtensionFactory> declaredFactories =
        Stream.concat(
            extensionDeclarations.getFactories().stream(),
            extensionDeclarations.getFactoryClasses().stream()
                .map(Extensions::instantiateExtensionFactory));
    final Stream<ExtensionFactory> allFactories =
        options.isExtensionScanningEnabled()
            ? Stream.concat(declaredFactories, loadExtensionFactoriesAsServices())
            : declaredFactories;

    loadedExtensions.putAll(
        allFactories
            .map(factory -> factory.create(Extensions.this))
            .flatMap(List::stream)
            .collect(
                toMap(
                    Extension::getName,
                    Function.identity(),
                    (e1, e2) -> {
                      throw new IllegalStateException("Duplicate extension name: " + e1.getName());
                    },
                    LinkedHashMap::new)));

    configureTemplating();
    configureHttpClient();
    configureWebhooks();
    configureProxiedHostnameRewrite();
  }

  private Stream<Extension> loadExtensionsAsServices() {
    final ServiceLoader<Extension> loader = ServiceLoader.load(Extension.class);
    return loader.stream().map(ServiceLoader.Provider::get);
  }

  private Stream<ExtensionFactory> loadExtensionFactoriesAsServices() {
    final ServiceLoader<ExtensionFactory> loader = ServiceLoader.load(ExtensionFactory.class);
    return loader.stream().map(ServiceLoader.Provider::get).filter(ExtensionFactory::isLoadable);
  }

  private void configureTemplating() {
    final Map<String, Helper<?>> helpers =
        ofType(TemplateHelperProviderExtension.class).values().stream()
            .map(TemplateHelperProviderExtension::provideTemplateHelpers)
            .map(Map::entrySet)
            .flatMap(Set::stream)
            .collect(
                toMap(
                    Map.Entry::getKey,
                    Map.Entry::getValue,
                    (k1, k2) -> {
                      throw new IllegalStateException("Duplicate key");
                    },
                    LinkedHashMap::new));

    final List<TemplateModelDataProviderExtension> templateModelProviders =
        new ArrayList<>(ofType(TemplateModelDataProviderExtension.class).values());

    templateEngine =
        new TemplateEngine(
            helpers,
            options.getMaxTemplateCacheEntries(),
            options.getTemplatePermittedSystemKeys(),
            options.getTemplateEscapingDisabled(),
            templateModelProviders);

    if (options.getResponseTemplatingEnabled()) {
      final ResponseTemplateTransformer responseTemplateTransformer =
          new ResponseTemplateTransformer(
              getTemplateEngine(), options.getResponseTemplatingGlobal(), getFiles(), stores);
      loadedExtensions.put(responseTemplateTransformer.getName(), responseTemplateTransformer);

      final MessageTemplateTransformer messageTemplateTransformer =
          new MessageTemplateTransformer(getTemplateEngine());
      loadedExtensions.put(messageTemplateTransformer.getName(), messageTemplateTransformer);
    }
  }

  private void configureHttpClient() {
    httpClientFactory =
        new StaticExtensionLoader<>(HttpClientFactory.class)
            .setSpecificInstance(options.httpClientFactory())
            .setExtensions(this)
            .load();
  }

  private void configureWebhooks() {
    final List<WebhookTransformer> webhookTransformers =
        ofType(WebhookTransformer.class).values().stream().toList();

    final Webhooks webhooks =
        new Webhooks(
            this,
            Executors.newScheduledThreadPool(options.getWebhookThreadPoolSize()),
            webhookTransformers);
    loadedExtensions.put(webhooks.getName(), webhooks);
  }

  private void configureProxiedHostnameRewrite() {
    final ProxiedHostnameRewriteResponseTransformer proxiedHostnameRewriteTransformer =
        new ProxiedHostnameRewriteResponseTransformer();
    loadedExtensions.put(
        proxiedHostnameRewriteTransformer.getName(), proxiedHostnameRewriteTransformer);
  }

  @Override
  public Admin getAdmin() {
    return admin;
  }

  @Override
  public DerivedStubLayers getDerivedStubLayers() {
    if (derivedStubLayers == null) {
      return WireMockServices.super.getDerivedStubLayers();
    }
    return derivedStubLayers;
  }

  @Override
  public Stores getStores() {
    return stores;
  }

  @Override
  public FileSource getFiles() {
    return files;
  }

  @Override
  public Options getOptions() {
    return options;
  }

  @Override
  public Extensions getExtensions() {
    return this;
  }

  @Override
  public TemplateEngine getTemplateEngine() {
    return new LazyTemplateEngine(() -> templateEngine);
  }

  @Override
  public HttpClientFactory getHttpClientFactory() {
    return new LazyHttpClientFactory(() -> httpClientFactory);
  }

  @Override
  public HttpClient getDefaultHttpClient() {
    return new LazyHttpClient(
        () -> httpClientFactory.buildHttpClient(options, true, Collections.emptyList(), true));
  }

  public int getCount() {
    return loadedExtensions.size();
  }

  public Set<String> getAllExtensionNames() {
    return loadedExtensions.keySet();
  }

  @SuppressWarnings("unchecked")
  private static Class<? extends Extension> loadClass(String className) {
    try {
      return (Class<? extends Extension>) Class.forName(className);
    } catch (ClassNotFoundException e) {
      return throwUnchecked(e, Class.class);
    }
  }

  public static Extension load(Class<? extends Extension> extensionClass) {
    try {
      return extensionClass.getDeclaredConstructor().newInstance();
    } catch (Exception e) {
      return throwUnchecked(e, Extension.class);
    }
  }

  public void startAll() {
    loadedExtensions.values().forEach(Extension::start);
  }

  public void stopAll() {
    loadedExtensions.values().forEach(Extension::stop);
  }

  @SuppressWarnings("unchecked")
  public <T extends Extension> Map<String, T> ofType(Class<T> extensionType) {
    return (Map<String, T>)
        Collections.unmodifiableMap(
            loadedExtensions.entrySet().stream()
                .filter(valueAssignableFrom(extensionType))
                .collect(
                    Collectors.toMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (entry1, entry2) -> entry1,
                        LinkedHashMap::new)));
  }

  private static ExtensionFactory instantiateExtensionFactory(
      Class<? extends ExtensionFactory> factoryClass) {
    return Exceptions.uncheck(() -> factoryClass.getDeclaredConstructor().newInstance());
  }
}
