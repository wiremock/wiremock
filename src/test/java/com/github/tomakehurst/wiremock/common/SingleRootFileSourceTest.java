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
package com.github.tomakehurst.wiremock.common;

import static com.github.tomakehurst.wiremock.testsupport.TestFiles.filePath;
import static com.github.tomakehurst.wiremock.testsupport.WireMatchers.fileNamed;
import static com.github.tomakehurst.wiremock.testsupport.WireMatchers.hasExactlyIgnoringOrder;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.*;

import com.github.tomakehurst.wiremock.security.NotAuthorisedException;
import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class SingleRootFileSourceTest {

  public static final String EXIST_FILES_ROOT_PATH = filePath("filesource");

  @SuppressWarnings("unchecked")
  @Test
  void listsTextFilesRecursively() {
    SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);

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
  void writesTextFileEvenWhenRootIsARelativePath() {
    String relativeRootPath = "./target/tmp/";
    new File(String.valueOf(Paths.get(relativeRootPath).toAbsolutePath())).mkdirs();
    SingleRootFileSource fileSource = new SingleRootFileSource(relativeRootPath);
    Path fileAbsolutePath = Paths.get(relativeRootPath).toAbsolutePath().resolve("myFile");
    fileSource.writeTextFile(fileAbsolutePath.toString(), "stuff");

    assertThat(Files.exists(fileAbsolutePath), is(true));
  }

  @Test
  void lazilyCreatesTheRootDirectorWhenTextWriteAttempted(@TempDir Path tempDir) {
    SingleRootFileSource fileSource =
        new SingleRootFileSource(new File(tempDir.toFile(), "child-dir"));

    File childDir = tempDir.resolve("child-dir").toFile();

    assertFalse(childDir.exists(), "The child directory shouldn't exist yet");

    fileSource.writeTextFile("my-file", "My text");
    assertTrue(childDir.exists(), "The child directory should exist after write attempt");
  }

  @Test
  void lazilyCreatesTheRootDirectorWhenBinaryWriteAttempted(@TempDir Path tempDir) {
    SingleRootFileSource fileSource =
        new SingleRootFileSource(new File(tempDir.toFile(), "child-dir"));

    File childDir = tempDir.resolve("child-dir").toFile();

    assertFalse(childDir.exists(), "The child directory shouldn't exist yet");

    fileSource.writeBinaryFile("my-file", "My text".getBytes());
    assertTrue(childDir.exists(), "The child directory should exist after write attempt");
  }

  @Test
  void listFilesRecursivelyThrowsExceptionWhenRootIsNotDir() {
    assertThrows(
        RuntimeException.class,
        () -> {
          SingleRootFileSource fileSource =
              new SingleRootFileSource("src/test/resources/filesource/one");
          fileSource.listFilesRecursively();
        });
  }

  @Test
  void writeThrowsExceptionWhenRootIsNotDir() {
    assertThrows(
        RuntimeException.class,
        () -> {
          SingleRootFileSource fileSource =
              new SingleRootFileSource("src/test/resources/filesource/one");
          fileSource.writeTextFile("thing", "stuff");
        });
  }

  @Test
  void listFilesRecursivelyThrowsExceptionWhenLastPathNodeIsSimilarToRootButWithExtraCharacters() {
    assertThrows(
        NotAuthorisedException.class,
        () -> {
          SingleRootFileSource fileSource =
              new SingleRootFileSource("src/test/resources/security-filesource/root");
          fileSource.getBinaryFileNamed("../rootdir/file.json");
        });
  }

  @Test
  void writeTextFileThrowsExceptionWhenGivenRelativePathNotUnderRoot() {
    assertThrows(
        NotAuthorisedException.class,
        () -> {
          SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);
          fileSource.writeTextFile("..", "stuff");
        });
  }

  @Test
  void writeTextFileThrowsExceptionWhenGivenAbsolutePathNotUnderRoot() {
    assertThrows(
        NotAuthorisedException.class,
        () -> {
          SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);
          String badPath = Paths.get("..", "not-under-root").toAbsolutePath().toString();
          fileSource.writeTextFile(badPath, "stuff");
        });
  }

  @Test
  void writeBinaryFileThrowsExceptionWhenGivenRelativePathNotUnderRoot() {
    assertThrows(
        NotAuthorisedException.class,
        () -> {
          SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);
          fileSource.writeBinaryFile("..", "stuff".getBytes());
        });
  }

  @Test
  void writeBinaryFileThrowsExceptionWhenGivenAbsolutePathNotUnderRoot() {
    assertThrows(
        NotAuthorisedException.class,
        () -> {
          SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);
          String badPath = Paths.get("..", "not-under-root").toAbsolutePath().toString();
          fileSource.writeBinaryFile(badPath, "stuff".getBytes());
        });
  }

  @Test
  void deleteThrowsExceptionWhenGivenPathNotUnderRoot() {
    assertThrows(
        NotAuthorisedException.class,
        () -> {
          SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);
          String badPath = Paths.get("..", "not-under-root").toAbsolutePath().toString();
          fileSource.deleteFile(badPath);
        });
  }

  @Test
  void readBinaryFileThrowsExceptionWhenRelativePathIsOutsideRoot() {
    assertThrows(
        NotAuthorisedException.class,
        () -> {
          SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);
          fileSource.getBinaryFileNamed("../illegal.file");
        });
  }

  @Test
  void readTextFileThrowsExceptionWhenRelativePathIsOutsideRoot() {
    assertThrows(
        NotAuthorisedException.class,
        () -> {
          SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);
          fileSource.getTextFileNamed("../illegal.file");
        });
  }

  @Test
  public void readBinaryFileThrowsExceptionWhenAbsolutePathIsOutsideRoot() {
    assertThrows(
        NotAuthorisedException.class,
        () -> {
          SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);
          String badPath = new File(EXIST_FILES_ROOT_PATH, "../illegal.file").getCanonicalPath();
          fileSource.getBinaryFileNamed(badPath);
        });
  }

  @Test
  void readTextFileThrowsExceptionWhenAbsolutePathIsOutsideRoot() {
    assertThrows(
        NotAuthorisedException.class,
        () -> {
          SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);
          String badPath = new File(EXIST_FILES_ROOT_PATH, "../illegal.file").getCanonicalPath();
          fileSource.getTextFileNamed(badPath);
        });
  }

  @Test
  void throwsExceptionWhenAttemptingToGetStreamForNonExistentFile() {
    assertThrows(
        FileNotFoundException.class,
        () -> {
          SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);
          fileSource.getBinaryFileNamed("non-existent-file").getStream();
        });
  }

  @Test
  void childThrowsExceptionWhenGivenRelativePathNotUnderRoot() {
    SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH + "/subdir");

    assertThrows(NotAuthorisedException.class, () -> fileSource.child("../anothersubdir"));
  }

  @Test
  void childThrowsExceptionWhenGivenAbsolutePathNotUnderRoot(@TempDir Path tempDir) {
    SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);

    assertThrows(
        NotAuthorisedException.class, () -> fileSource.child(tempDir.toAbsolutePath().toString()));
  }

  @Test
  void childReadsFilesFromSubdirectoryUnderRoot() {
    SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);

    FileSource child = fileSource.child("subdir");

    assertThat(child.getTextFileNamed("deepfile.json").readContents().length > 0, is(true));
  }

  @Test
  void fileExistsThrowsExceptionWhenGivenRelativePathNotUnderRoot() {
    SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH + "/subdir");

    assertThrows(NotAuthorisedException.class, () -> fileSource.fileExists("../one"));
  }

  @Test
  void fileExistsThrowsExceptionWhenGivenAbsolutePathNotUnderRoot(@TempDir Path tempDir)
      throws Exception {
    Path outside = Files.createFile(tempDir.resolve("outside.txt"));
    SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);

    assertThrows(
        NotAuthorisedException.class,
        () -> fileSource.fileExists(outside.toAbsolutePath().toString()));
  }

  @Test
  void fileExistsReportsFilesUnderRoot() {
    SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);

    assertTrue(fileSource.fileExists("subdir/deepfile.json"));
    assertFalse(fileSource.fileExists("subdir/not-there.json"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"\\\\192.0.2.1\\share\\file.txt", "//192.0.2.1/share/file.txt"})
  @EnabledOnOs(
      value = OS.WINDOWS,
      disabledReason =
          "UNC paths only refer to remote hosts on Windows, where resolving one "
              + "makes an outbound SMB connection")
  void rejectsUncPathWithoutContactingTheRemoteHost(String uncPath) {
    SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);

    assertTimeoutPreemptively(
        Duration.ofSeconds(2),
        () ->
            assertThrows(
                NotAuthorisedException.class, () -> fileSource.getBinaryFileNamed(uncPath)),
        "Rejecting "
            + uncPath
            + " took long enough to suggest the unroutable host was contacted first");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "\\\\192.0.2.1\\share\\file.txt",
        "//192.0.2.1/share/file.txt",
        "\\\\?\\C:\\file.txt"
      })
  void rejectsUncStylePathsOnEveryOperatingSystem(String uncPath) {
    SingleRootFileSource fileSource = new SingleRootFileSource(EXIST_FILES_ROOT_PATH);

    assertThrows(NotAuthorisedException.class, () -> fileSource.getBinaryFileNamed(uncPath));
    assertThrows(NotAuthorisedException.class, () -> fileSource.getTextFileNamed(uncPath));
    assertThrows(NotAuthorisedException.class, () -> fileSource.fileExists(uncPath));
    assertThrows(NotAuthorisedException.class, () -> fileSource.child(uncPath));
  }
}
