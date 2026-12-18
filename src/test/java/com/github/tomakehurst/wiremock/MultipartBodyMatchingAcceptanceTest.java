/*
 * Copyright (C) 2018-2026 Thomas Akehurst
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
import static com.github.tomakehurst.wiremock.common.Strings.randomAlphanumeric;
import static com.github.tomakehurst.wiremock.testsupport.MultipartBody.part;
import static java.util.Collections.singletonList;
import static org.apache.hc.core5.http.ContentType.MULTIPART_FORM_DATA;
import static org.apache.hc.core5.http.ContentType.TEXT_PLAIN;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import com.github.tomakehurst.wiremock.http.client.apache5.ApacheHttpClientFactory;
import com.github.tomakehurst.wiremock.testsupport.WireMockResponse;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.UUID;
import org.apache.hc.client5.http.entity.mime.*;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.*;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.http.io.support.ClassicRequestBuilder;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

public class MultipartBodyMatchingAcceptanceTest extends AcceptanceTestBase {

  CloseableHttpClient httpClient = ApacheHttpClientFactory.createClient();

  @Test
  public void acceptsAMultipartRequestContainingATextAndAFilePart() throws Exception {
    stubFor(
        post("/multipart")
            .withMultipartRequestBody(aMultipart().withName("text").withBody(containing("hello")))
            .withMultipartRequestBody(
                aMultipart().withName("file").withBody(binaryEqualTo("ABCD".getBytes())))
            .willReturn(ok()));

    ClassicHttpRequest request =
        ClassicRequestBuilder.post(wireMockServer.baseUrl() + "/multipart")
            .setEntity(
                MultipartEntityBuilder.create()
                    .addTextBody("text", "hello")
                    .addBinaryBody("file", "ABCD".getBytes())
                    .build())
            .build();

    ClassicHttpResponse response = httpClient.execute(request);

    assertThat(EntityUtils.toString(response.getEntity()), response.getCode(), is(200));
  }

  @Test
  public void matchesMultipartNameAndFileNameIndependently() throws Exception {
    String url = "/multipart-name-and-filename";
    stubFor(
        post(url)
            .withMultipartRequestBody(aMultipart().withName("avatar").withFileName("pic.png"))
            .willReturn(ok()));

    assertThat(postMultipartFile(url, "avatar", "pic.png"), is(200));
    assertThat(postMultipartFile(url, "not-avatar", "pic.png"), is(404));
    assertThat(postMultipartFile(url, "avatar", "not-pic.png"), is(404));

    String reversedUrl = "/multipart-filename-and-name";
    stubFor(
        post(reversedUrl)
            .withMultipartRequestBody(aMultipart().withFileName("pic.png").withName("avatar"))
            .willReturn(ok()));

    assertThat(postMultipartFile(reversedUrl, "avatar", "pic.png"), is(200));
    assertThat(postMultipartFile(reversedUrl, "not-avatar", "pic.png"), is(404));
    assertThat(postMultipartFile(reversedUrl, "avatar", "not-pic.png"), is(404));
  }

  @Test
  public void handlesAbsenceOfPartsInAMultipartRequest() throws Exception {
    stubFor(
        post("/empty-multipart")
            .withMultipartRequestBody(aMultipart().withName("bits").withBody(matching(".*")))
            .willReturn(ok()));

    ClassicHttpRequest request =
        ClassicRequestBuilder.post(wireMockServer.baseUrl() + "/empty-multipart")
            .setHeader(
                "Content-Type",
                "multipart/form-data; boundary=----WebKitFormBoundary7MA4YWxkTrZu0gW")
            .setEntity(new StringEntity("", MULTIPART_FORM_DATA))
            .build();

    HttpResponse response = httpClient.execute(request);

    assertThat(response.getCode(), is(404));
  }

  @Test
  public void treatsAMultipartRequestWithNoBoundaryAsHavingNoParts() throws Exception {
    stubFor(
        post("/no-boundary-multipart")
            .withMultipartRequestBody(aMultipart().withName("bits").withBody(matching(".*")))
            .willReturn(ok()));
    stubFor(post("/no-boundary-multipart").atPriority(10).willReturn(status(202)));

    ClassicHttpRequest request =
        ClassicRequestBuilder.post(wireMockServer.baseUrl() + "/no-boundary-multipart")
            .setHeader("Content-Type", "multipart/form-data")
            .setEntity(new StringEntity("x"))
            .build();

    ClassicHttpResponse response = httpClient.execute(request);

    assertThat(EntityUtils.toString(response.getEntity()), response.getCode(), is(202));
  }

  @Test
  public void treatsAMalformedMultipartRequestAsHavingNoParts() throws Exception {
    stubFor(
        post("/malformed-multipart")
            .withMultipartRequestBody(aMultipart().withName("bits").withBody(matching(".*")))
            .willReturn(ok()));
    stubFor(post("/malformed-multipart").atPriority(10).willReturn(status(202)));

    ClassicHttpRequest request =
        ClassicRequestBuilder.post(wireMockServer.baseUrl() + "/malformed-multipart")
            .setHeader("Content-Type", "multipart/form-data; boundary=abc")
            .setEntity(
                new StringEntity(
                    "--abc\r\nContent-Disposition: form-data; name=\"bits\"\r\n\r\ntruncated"))
            .build();

    ClassicHttpResponse response = httpClient.execute(request);

    assertThat(EntityUtils.toString(response.getEntity()), response.getCode(), is(202));
  }

  /**
   * @see <a href="https://github.com/tomakehurst/wiremock/issues/1047">#1047</a>
   */
  @Test
  public void acceptsAMultipartMixedRequestContainingATextAndAFilePart() throws Exception {
    stubFor(
        post("/multipart-mixed")
            .withMultipartRequestBody(aMultipart().withName("text").withBody(containing("hello")))
            .withMultipartRequestBody(
                aMultipart().withName("file").withBody(binaryEqualTo("ABCD".getBytes())))
            .willReturn(ok()));

    ClassicHttpRequest request =
        ClassicRequestBuilder.post(wireMockServer.baseUrl() + "/multipart-mixed")
            .setEntity(
                MultipartEntityBuilder.create()
                    .setMimeSubtype("mixed")
                    .addTextBody("text", "hello")
                    .addBinaryBody("file", "ABCD".getBytes())
                    .build())
            .build();

    ClassicHttpResponse response = httpClient.execute(request);

    assertThat(EntityUtils.toString(response.getEntity()), response.getCode(), is(200));
  }

  /**
   * @see <a href="https://github.com/tomakehurst/wiremock/issues/1047">#1047</a>
   */
  @Test
  public void acceptsAMultipartRelatedRequestContainingATextAndAFilePart() throws Exception {
    stubFor(
        post("/multipart-related")
            .withMultipartRequestBody(aMultipart().withName("text").withBody(containing("hello")))
            .withMultipartRequestBody(
                aMultipart().withName("file").withBody(binaryEqualTo("ABCD".getBytes())))
            .willReturn(ok()));

    ClassicHttpRequest request =
        ClassicRequestBuilder.post(wireMockServer.baseUrl() + "/multipart-related")
            .setEntity(
                MultipartEntityBuilder.create()
                    .setMimeSubtype("related")
                    .addTextBody("text", "hello")
                    .addBinaryBody("file", "ABCD".getBytes())
                    .build())
            .build();

    ClassicHttpResponse response = httpClient.execute(request);

    assertThat(EntityUtils.toString(response.getEntity()), response.getCode(), is(200));
  }

  // https://github.com/tomakehurst/wiremock/issues/1179
  @Test
  public void multipartBodiesCanBeMatchedWhenStubsWithOtherBodyMatchTypesArePresent() {
    stubFor(
        post("/multipart")
            .withMultipartRequestBody(
                aMultipart().withHeader("Content-Disposition", containing("wiremocktest")))
            .willReturn(ok()));

    stubFor(post("/json").withRequestBody(equalToJson("{ \"stuff\": 123 }")).willReturn(ok()));

    WireMockResponse response =
        testClient.postWithMultiparts(
            "/multipart", singletonList(part("wiremocktest", "Whatever", TEXT_PLAIN)));

    assertThat(response.statusCode(), is(200));
  }

  @Test
  @Timeout(2)
  void handlesLargeMultipartBody() {
    stubFor(
        post("/multipart")
            .withMultipartRequestBody(
                aMultipart().withHeader("Content-Disposition", containing("vlarge")))
            .willReturn(ok()));

    WireMockResponse response =
        testClient.postWithMultiparts(
            "/multipart", singletonList(part("vlarge", randomAlphanumeric(300000), TEXT_PLAIN)));

    assertThat(response.statusCode(), is(200));
  }

  @Test
  void acceptsAMultipartRequestWithCamelcasedContentTypeInformation() throws Exception {
    stubFor(
        post("/multipart-camelcased-content-type")
            .withMultipartRequestBody(aMultipart().withName("field1").withBody(containing("hello")))
            .withMultipartRequestBody(aMultipart().withName("field2").withBody(containing("world")))
            .willReturn(ok()));

    final URL url = new URL(wireMockServer.baseUrl() + "/multipart-camelcased-content-type");

    final String boundary = "uuid:" + UUID.randomUUID();

    // Test without leading Spaces
    HttpURLConnection connection = prepareUrlConnectionForCamelcasedContentTypeInformation(url);
    connection.setRequestProperty(
        "Content-Type", "Multipart/Form-Data; boundary=\"" + boundary + "\"");
    try (final OutputStream contentStream = connection.getOutputStream()) {
      contentStream.write(getRequestBodyForCamelcasedContentTypeInformationWithBoundary(boundary));
    }
    assertThat(connection.getResponseCode(), is(200));
  }

  private HttpURLConnection prepareUrlConnectionForCamelcasedContentTypeInformation(URL url)
      throws Exception {
    final HttpURLConnection connection = (HttpURLConnection) url.openConnection();
    connection.setDoInput(true);
    connection.setDoOutput(true);
    connection.setUseCaches(false);
    connection.setRequestMethod("POST");
    connection.setRequestProperty("Accept", "*/*");
    return connection;
  }

  private byte[] getRequestBodyForCamelcasedContentTypeInformationWithBoundary(String boundary) {
    return ("--"
            + boundary
            + "\r\n"
            + "Content-Disposition: form-data; name=\"field1\"\r\n"
            + "\r\n"
            + "hello\r\n"
            + "--"
            + boundary
            + "\r\n"
            + "Content-Disposition: form-data; name=\"field2\"\r\n"
            + "\r\n"
            + "world\r\n"
            + "--"
            + boundary
            + "--")
        .getBytes();
  }

  @Test
  void acceptsAMultipartRequestWithCamelcasedContentTypeInformationPrefixedWithSpaces()
      throws Exception {
    stubFor(
        post("/multipart-camelcased-content-type")
            .withMultipartRequestBody(aMultipart().withName("field1").withBody(containing("hello")))
            .withMultipartRequestBody(aMultipart().withName("field2").withBody(containing("world")))
            .willReturn(ok()));

    final URL url = new URL(wireMockServer.baseUrl() + "/multipart-camelcased-content-type");

    final String boundary = "uuid:" + UUID.randomUUID();

    // Test without leading Spaces
    HttpURLConnection connection = prepareUrlConnectionForCamelcasedContentTypeInformation(url);
    connection.setRequestProperty(
        "Content-Type", "    Multipart/Form-Data; boundary=\"" + boundary + "\"");
    try (final OutputStream contentStream = connection.getOutputStream()) {
      contentStream.write(getRequestBodyForCamelcasedContentTypeInformationWithBoundary(boundary));
    }
    assertThat(connection.getResponseCode(), is(200));
  }

  @Test
  void acceptsAMultipartRelatedSOAPWithAttachmentRequest() throws Exception {
    final String soapBody =
        """
            <soap:Envelope xmlns:soap="http://www.w3.org/2003/05/soap-envelope">
              <soap:Header></soap:Header>
              <soap:Body>
                <ns1:Test xmlns:ns1="http://www.test.org/some-test-namespace">
                  <ns1:Attachment>
                    <xop:Include xmlns:xop="http://www.w3.org/2004/08/xop/include" href="ref-to-attachment%40some.domain.org"/>
                  </ns1:Attachment>
                </ns1:Test>
              </soap:Body>
            </soap:Envelope>""";

    stubFor(
        post("/multipart-related")
            .withMultipartRequestBody(
                aMultipart()
                    .withHeader(
                        "content-type",
                        equalTo("application/xop+xml; type=\"application/soap+xml\""))
                    .withBody(equalTo(soapBody)))
            .withMultipartRequestBody(
                aMultipart()
                    .withHeader("content-type", equalTo("text/plain"))
                    .withHeader("content-id", equalTo("<ref-to-attachment@some.domain.org>"))
                    .withBody(equalTo("some text/plain content")))
            .willReturn(ok()));

    final ClassicHttpRequest request =
        ClassicRequestBuilder.post(wireMockServer.baseUrl() + "/multipart-related")
            .setEntity(
                MultipartEntityBuilder.create()
                    .setMimeSubtype("related")
                    .addPart(
                        MultipartPartBuilder.create()
                            .setBody(
                                new StringBody(
                                    soapBody,
                                    ContentType.create("application/xop+xml")
                                        .withParameters(
                                            new BasicNameValuePair(
                                                "type", "application/soap+xml"))))
                            .build())
                    .addPart(
                        MultipartPartBuilder.create()
                            .setHeader("content-id", "<ref-to-attachment@some.domain.org>")
                            .setBody(
                                new StringBody(
                                    "some text/plain content", ContentType.create("text/plain")))
                            .build())
                    .build())
            .build();

    ClassicHttpResponse response = httpClient.execute(request);

    assertThat(response.getCode(), is(200));
  }

  @Test
  public void acceptsQueryMethodRequestWithMultipartBody() {
    stubFor(
        query("/search")
            .withMultipartRequestBody(
                aMultipart().withName("filters").withBody(containing("active")))
            .withMultipartRequestBody(aMultipart().withName("data").withBody(containing("SEARCH")))
            .willReturn(ok().withBody("Search results")));

    WireMockResponse response =
        testClient.queryWithMultiparts(
            "/search",
            List.of(
                part("filters", "active users", TEXT_PLAIN),
                part("data", "SEARCH DATA", TEXT_PLAIN)));

    assertThat(response.statusCode(), is(200));
    assertThat(response.content(), is("Search results"));
  }

  private int postMultipartFile(String url, String name, String filename) throws Exception {
    ClassicHttpRequest request =
        ClassicRequestBuilder.post(wireMockServer.baseUrl() + url)
            .setEntity(
                MultipartEntityBuilder.create()
                    .addBinaryBody(name, "ABCD".getBytes(), ContentType.DEFAULT_BINARY, filename)
                    .build())
            .build();

    return httpClient.execute(request, response -> response.getCode());
  }
}
