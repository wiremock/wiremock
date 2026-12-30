/*
 * Copyright (C) 2011-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock.http;

import static com.github.tomakehurst.wiremock.common.LocalNotifier.notifier;
import static com.github.tomakehurst.wiremock.core.WireMockApp.ADMIN_CONTEXT_ROOT_SEGMENT;

import com.github.tomakehurst.wiremock.admin.AdminRoutes;
import com.github.tomakehurst.wiremock.admin.AdminTask;
import com.github.tomakehurst.wiremock.admin.NotFoundException;
import com.github.tomakehurst.wiremock.common.*;
import com.github.tomakehurst.wiremock.common.url.PathParams;
import com.github.tomakehurst.wiremock.common.url.PathTemplate;
import com.github.tomakehurst.wiremock.core.Admin;
import com.github.tomakehurst.wiremock.extension.requestfilter.RequestFilter;
import com.github.tomakehurst.wiremock.extension.requestfilter.RequestFilterV2;
import com.github.tomakehurst.wiremock.security.Authenticator;
import com.github.tomakehurst.wiremock.security.NotAuthorisedException;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.wiremock.url.Path;

public class AdminRequestHandler extends AbstractRequestHandler {

  private static final Set<CaseInsensitiveKey> CREDENTIAL_HEADERS =
      Set.of(
          CaseInsensitiveKey.from("Authorization"),
          CaseInsensitiveKey.from("Proxy-Authorization"),
          CaseInsensitiveKey.from("Cookie"));

  private final AdminRoutes adminRoutes;
  private final Admin admin;
  private final Authenticator authenticator;
  private final boolean requireHttps;

  public AdminRequestHandler(
      AdminRoutes adminRoutes,
      Admin admin,
      ResponseRenderer responseRenderer,
      Authenticator authenticator,
      boolean requireHttps,
      List<RequestFilter> requestFilters,
      List<RequestFilterV2> v2RequestFilters,
      DataTruncationSettings dataTruncationSettings) {
    super(responseRenderer, requestFilters, v2RequestFilters, dataTruncationSettings);
    this.adminRoutes = adminRoutes;
    this.admin = admin;
    this.authenticator = authenticator;
    this.requireHttps = requireHttps;
  }

  @Override
  public ServeEvent handleRequest(ServeEvent initialServeEvent) {
    final Request request = initialServeEvent.getRequest();

    if (requireHttps && !request.isSecure()) {
      notifier().info("HTTPS is required for admin requests, sending upgrade redirect");
      return initialServeEvent.withResponseDefinition(
          ResponseDefinition.notPermitted("HTTPS is required for accessing the admin API"));
    }

    if (!authenticator.authenticate(request)) {
      notifier()
          .info(
              "Authentication failed for "
                  + request.getMethod()
                  + " "
                  + request.getPathAndQueryWithoutPrefix());
      return initialServeEvent.withResponseDefinition(ResponseDefinition.notAuthorised());
    }

    notifier().info("Admin request received:\n" + formatRequest(request));
    Path path = withoutAdminRoot(request.getPathAndQueryWithoutPrefix().getPath());

    try {
      var requestSpec = adminRoutes.requestSpecFor(request.getMethod(), path);
      AdminTask adminTask = adminRoutes.taskFor(request.getMethod(), path);
      PathTemplate uriTemplate = requestSpec.getUriTemplate();
      PathParams pathParams = uriTemplate.parse(path);

      return initialServeEvent.withResponseDefinition(
          adminTask.execute(admin, initialServeEvent, pathParams));
    } catch (NotFoundException e) {
      return initialServeEvent.withResponseDefinition(ResponseDefinition.notConfigured());
    } catch (InvalidParameterException ipe) {
      return initialServeEvent.withResponseDefinition(
          ResponseDefinition.badRequest(ipe.getErrors()));
    } catch (InvalidInputException iie) {
      return initialServeEvent.withResponseDefinition(
          ResponseDefinition.badRequestEntity(iie.getErrors()));
    } catch (NotPermittedException npe) {
      return initialServeEvent.withResponseDefinition(
          ResponseDefinition.notPermitted(npe.getErrors()));
    } catch (NotAuthorisedException e) {
      return initialServeEvent.withResponseDefinition(
          ResponseDefinition.notPermitted("Access to this file is not permitted"));
    } catch (ConflictException ce) {
      return initialServeEvent.withResponseDefinition(ResponseDefinition.conflict(ce.getErrors()));
    } catch (Throwable t) {
      notifier().error("Unrecoverable error handling admin request", t);
      throw t;
    }
  }

  private static Path withoutAdminRoot(Path url) {
    return Path.of(
        url.getSegments().stream()
            .filter(segment -> !segment.equals(ADMIN_CONTEXT_ROOT_SEGMENT))
            .toList());
  }

  @Override
  protected HttpHeaders loggableHeaders(Request request) {
    return new HttpHeaders(
        request.getHeaders().all().stream()
            .map(
                header ->
                    CREDENTIAL_HEADERS.contains(header.caseInsensitiveKey())
                        ? new HttpHeader(header.key(), "<redacted>")
                        : header)
            .collect(Collectors.toList()));
  }
}
