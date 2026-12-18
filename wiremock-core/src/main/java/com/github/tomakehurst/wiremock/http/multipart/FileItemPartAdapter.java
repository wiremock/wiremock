/*
 * Copyright (C) 2019-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock.http.multipart;

import static com.github.tomakehurst.wiremock.common.Encoding.decodeBase64;
import static com.github.tomakehurst.wiremock.common.Exceptions.throwUnchecked;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.github.tomakehurst.wiremock.common.entity.Entity;
import com.github.tomakehurst.wiremock.common.entity.Format;
import com.github.tomakehurst.wiremock.http.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.function.Function;
import org.apache.commons.fileupload.FileItem;
import org.apache.commons.fileupload.FileItemHeaders;
import org.apache.commons.fileupload.disk.DiskFileItem;
import org.apache.commons.fileupload.util.FileItemHeadersImpl;

public class FileItemPartAdapter implements Request.Part {

  private final FileItem fileItem;

  public FileItemPartAdapter(FileItem fileItem) {
    this.fileItem = fileItem;
  }

  @JsonCreator
  public FileItemPartAdapter(
      @JsonProperty("name") String name,
      @JsonProperty("fileName") String fileName,
      @JsonProperty("headers") HttpHeaders headers,
      @JsonProperty("bodyAsBase64") String bodyAsBase64,
      @JsonProperty("body") String ignoredBodyOnlyUsedForBinding) {
    this(fileItemFrom(name, fileName, headers, decodeBase64(bodyAsBase64)));
  }

  private static FileItem fileItemFrom(
      String name, String fileName, HttpHeaders headers, byte[] body) {
    String contentType = null;
    FileItemHeadersImpl fileItemHeaders = null;
    if (headers != null) {
      ContentTypeHeader contentTypeHeader = headers.getContentTypeHeader();
      if (contentTypeHeader.isPresent()) {
        contentType = contentTypeHeader.firstValue();
      }
      fileItemHeaders = new FileItemHeadersImpl();
      for (HttpHeader header : headers.all()) {
        for (String value : header.values()) {
          fileItemHeaders.addHeader(header.key(), value);
        }
      }
    }

    final DiskFileItem fileItem =
        new DiskFileItem(name, contentType, false, fileName, Integer.MAX_VALUE, null);
    if (fileItemHeaders != null) {
      fileItem.setHeaders(fileItemHeaders);
    }
    try {
      fileItem.getOutputStream().write(body);
    } catch (IOException e) {
      return throwUnchecked(e, FileItem.class);
    }
    return fileItem;
  }

  @JsonProperty("name")
  @Override
  public String getName() {
    return fileItem.getFieldName();
  }

  @JsonProperty("fileName")
  @Override
  public String getFileName() {
    return fileItem.getName();
  }

  @JsonIgnore
  @Override
  public HttpHeader getHeader(String name) {
    Iterator<String> headerValues = fileItem.getHeaders().getHeaders(name);
    List<String> values = new ArrayList<>();
    headerValues.forEachRemaining(values::add);
    return new HttpHeader(name, values);
  }

  @JsonProperty("headers")
  @Override
  public HttpHeaders getHeaders() {
    FileItemHeaders headers = fileItem.getHeaders();
    Iterator<String> i = headers.getHeaderNames();
    List<HttpHeader> headersList = new ArrayList<>();
    while (i.hasNext()) {
      String name = i.next();
      headersList.add(getHeader(name));
    }

    return new HttpHeaders(Collections.unmodifiableList(headersList));
  }

  @JsonIgnore
  @Override
  public Entity getBodyEntity() {
    final ContentTypeHeader contentTypeHeader = new ContentTypeHeader(fileItem.getContentType());
    final Format format = Format.fromContentTypeHeader(contentTypeHeader);
    return Entity.builder().setFormat(format).setData(fileItem.get()).build();
  }

  @JsonProperty("body")
  public String getBodyAsString() {
    return getBodyEntity().asString();
  }

  @JsonProperty("bodyAsBase64")
  public String getBodyAsBase64() {
    return getBodyEntity().asBase64();
  }

  @JsonIgnore
  @Deprecated
  @Override
  public Body getBody() {
    return Request.Part.super.getBody();
  }

  public static final Function<FileItem, Request.Part> TO_PARTS = FileItemPartAdapter::new;
}
