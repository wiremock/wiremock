/*
 * Copyright (C) 2012-2026 Thomas Akehurst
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

import static com.github.tomakehurst.wiremock.testsupport.TestFiles.filePath;
import static com.github.tomakehurst.wiremock.testsupport.WireMatchers.fileNamed;
import static com.github.tomakehurst.wiremock.testsupport.WireMatchers.hasExactlyIgnoringOrder;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.github.tomakehurst.wiremock.security.NotAuthorisedException;
import jakarta.servlet.*;
import jakarta.servlet.ServletRegistration.Dynamic;
import jakarta.servlet.descriptor.JspConfigDescriptor;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class ServletContextFileSourceTest {

  private ServletContextFileSource fileSource;

  @BeforeEach
  public void init() {
    fileSource = new ServletContextFileSource(new MockServletContext(), "filesource");
  }

  @SuppressWarnings("unchecked")
  @Test
  public void listsTextFilesRecursively() {
    List<TextFile> files = fileSource.listFilesRecursively();

    assertThat(
        files,
        hasExactlyIgnoringOrder(
            fileNamed("one"),
            fileNamed("two"),
            fileNamed("three"),
            fileNamed("four"),
            fileNamed("five"),
            fileNamed("six"),
            fileNamed("seven"),
            fileNamed("eight"),
            fileNamed("deepfile.json")));
  }

  @Test
  public void throwsUnsupportedExceptionWhenAttemptingToWrite() {
    assertThrows(
        UnsupportedOperationException.class,
        () -> fileSource.writeTextFile("filename", "filecontents"));
  }

  @Test
  public void refusesToCreateChildSourceForRelativePathOutsideRoot() {
    assertThrows(NotAuthorisedException.class, () -> fileSource.child("../anothersubdir"));
  }

  @Test
  public void refusesToCreateChildSourceForAbsolutePathOutsideRoot(@TempDir Path tempDir) {
    assertThrows(
        NotAuthorisedException.class, () -> fileSource.child(tempDir.toAbsolutePath().toString()));
  }

  @Test
  public void createsChildSourceForSubdirectoryUnderRoot() {
    assertDoesNotThrow(() -> fileSource.child("subdir"));
  }

  private static class MockServletContext implements ServletContext {

    @Override
    public ServletContext getContext(String uripath) {
      return null;
    }

    @Override
    public int getMajorVersion() {
      return 0;
    }

    @Override
    public int getMinorVersion() {
      return 0;
    }

    @Override
    public int getEffectiveMajorVersion() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public int getEffectiveMinorVersion() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public String getMimeType(String file) {
      return null;
    }

    @SuppressWarnings("rawtypes")
    @Override
    public Set getResourcePaths(String path) {
      return null;
    }

    @Override
    public URL getResource(String path) throws MalformedURLException {
      return null;
    }

    @Override
    public InputStream getResourceAsStream(String path) {
      return null;
    }

    @Override
    public RequestDispatcher getRequestDispatcher(String path) {
      return null;
    }

    @Override
    public RequestDispatcher getNamedDispatcher(String name) {
      return null;
    }

    @Override
    public Servlet getServlet(String name) throws ServletException {
      return null;
    }

    @SuppressWarnings("rawtypes")
    @Override
    public Enumeration getServlets() {
      return null;
    }

    @SuppressWarnings("rawtypes")
    @Override
    public Enumeration getServletNames() {
      return null;
    }

    @Override
    public void log(String msg) {}

    @Override
    public void log(Exception exception, String msg) {}

    @Override
    public void log(String message, Throwable throwable) {}

    @Override
    public String getRealPath(String path) {
      return filePath("filesource");
    }

    @Override
    public String getServerInfo() {
      return null;
    }

    @Override
    public String getInitParameter(String name) {
      return null;
    }

    @SuppressWarnings("rawtypes")
    @Override
    public Enumeration getInitParameterNames() {
      return null;
    }

    @Override
    public boolean setInitParameter(String name, String value) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public Object getAttribute(String name) {
      return null;
    }

    @SuppressWarnings("rawtypes")
    @Override
    public Enumeration getAttributeNames() {
      return null;
    }

    @Override
    public void setAttribute(String name, Object object) {}

    @Override
    public void removeAttribute(String name) {}

    @Override
    public String getServletContextName() {
      return null;
    }

    @Override
    public ServletRegistration.Dynamic addServlet(String servletName, String className) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public ServletRegistration.Dynamic addServlet(String servletName, Servlet servlet) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public ServletRegistration.Dynamic addServlet(
        String servletName, Class<? extends Servlet> servletClass) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public <T extends Servlet> T createServlet(Class<T> clazz) throws ServletException {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public ServletRegistration getServletRegistration(String servletName) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public Map<String, ? extends ServletRegistration> getServletRegistrations() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public FilterRegistration.Dynamic addFilter(String filterName, String className) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public FilterRegistration.Dynamic addFilter(String filterName, Filter filter) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public FilterRegistration.Dynamic addFilter(
        String filterName, Class<? extends Filter> filterClass) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public <T extends Filter> T createFilter(Class<T> clazz) throws ServletException {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public FilterRegistration getFilterRegistration(String filterName) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public Map<String, ? extends FilterRegistration> getFilterRegistrations() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public SessionCookieConfig getSessionCookieConfig() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public void setSessionTrackingModes(Set<SessionTrackingMode> sessionTrackingModes) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public Set<SessionTrackingMode> getDefaultSessionTrackingModes() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public Set<SessionTrackingMode> getEffectiveSessionTrackingModes() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public void addListener(String className) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public <T extends EventListener> void addListener(T t) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public void addListener(Class<? extends EventListener> listenerClass) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public <T extends EventListener> T createListener(Class<T> clazz) throws ServletException {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public JspConfigDescriptor getJspConfigDescriptor() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public ClassLoader getClassLoader() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public void declareRoles(String... roleNames) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public String getVirtualServerName() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public String getContextPath() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public Dynamic addJspFile(String servletName, String jspFile) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public int getSessionTimeout() {
      return 0;
    }

    @Override
    public void setSessionTimeout(int sessionTimeout) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public String getRequestCharacterEncoding() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public void setRequestCharacterEncoding(String encoding) {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public String getResponseCharacterEncoding() {
      throw new UnsupportedOperationException("not yet implemented");
    }

    @Override
    public void setResponseCharacterEncoding(String encoding) {
      throw new UnsupportedOperationException("not yet implemented");
    }
  }
}
