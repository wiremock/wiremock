/*
 * Copyright (C) 2021-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock.extension.responsetemplating.helpers;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.is;

import java.util.Date;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class MathsHelperTest extends HandlebarsHelperTestBase {

  MathsHelper helper;

  @BeforeEach
  public void init() {
    helper = new MathsHelper();
  }

  @Test
  public void returnsAnErrorIfNotExactlyTwoParameters() throws Exception {
    String expectedError =
        "[ERROR: All maths functions require two operands and an operator as parameters e.g. 3 '+' 2]";

    assertThat(renderHelperValue(helper, 5, "+"), is(expectedError));
    assertThat(renderHelperValue(helper, 5, "+", "6", true, 1), is(expectedError));
    assertThat(renderHelperValue(helper, 5), is(expectedError));
  }

  @Test
  public void returnsAnErrorIfOperatorNotRecognised() throws Exception {
    assertThat(
        renderHelperValue(helper, 2, "&", 3),
        is("[ERROR: & is not a valid mathematical operator]"));
  }

  @Test
  public void addsTwoIntegers() throws Exception {
    assertThat(renderHelperValue(helper, 2, "+", 3), is(5));
  }

  @Test
  public void addsTwoLongs() throws Exception {
    long left = ((long) Integer.MAX_VALUE) + 1;
    long right = ((long) Integer.MAX_VALUE) + 1;
    long expected = (((long) Integer.MAX_VALUE) * 2) + 2;
    assertThat(renderHelperValue(helper, left, "+", right), is(expected));
  }

  @Test
  public void addsAStringAndInteger() throws Exception {
    assertThat(renderHelperValue(helper, "2", "+", 3), is(5));
  }

  @Test
  public void addsADoubleAndInteger() throws Exception {
    assertThat(renderHelperValue(helper, 0.5, "+", 3), is(3.5));
  }

  @Test
  public void addsAStringDoubleAndDouble() throws Exception {
    assertThat(renderHelperValue(helper, "0.25", "+", "0.34"), is(0.59));
  }

  @Test
  public void addsADoubleAndFloat() throws Exception {
    assertThat(renderHelperValue(helper, 0.25f, "+", 0.34f), closeTo(0.59, 0.01));
  }

  @Test
  public void subtractsTwoIntegers() throws Exception {
    assertThat(renderHelperValue(helper, 10, "-", 3), is(7));
  }

  @Test
  public void multipliesTwoIntegers() throws Exception {
    assertThat(renderHelperValue(helper, 10, "*", 3), is(30));
    assertThat(renderHelperValue(helper, 10, "x", 3), is(30));
  }

  @Test
  public void dividesTwoIntegers() throws Exception {
    assertThat(renderHelperValue(helper, 15, "/", 3), is(5));
  }

  @Test
  public void dividesTwoIntegersWhoseQuotientIsNotWhole() throws Exception {
    assertThat(renderHelperValue(helper, 10, "/", 4), is(2.5));
    assertThat(renderHelperValue(helper, 1, "/", 2), is(0.5));
    assertThat(renderHelperValue(helper, -7, "/", 2), is(-3.5));
    assertThat(renderHelperValue(helper, 1, "/", 3), is(0.3333333333333333));
    assertThat(renderHelperValue(helper, 2, "/", 3), is(0.6666666666666667));
  }

  @Test
  public void dividesLargeIntegersExactly() throws Exception {
    assertThat(renderHelperValue(helper, 1767052800123456780L, "/", 10), is(176705280012345678L));
    assertThat(renderHelperValue(helper, 1767052800123456789L, "/", 100), is(17670528001234568L));
    assertThat(renderHelperValue(helper, 12345678901234567L, "/", 1), is(12345678901234567L));
  }

  @Test
  public void dividesByADecimal() throws Exception {
    assertThat(renderHelperValue(helper, 10, "/", 0.5), is(20));
    assertThat(renderHelperValue(helper, 1.0, "/", 3), is(0.3333333333333333));
  }

  @Test
  public void modsTwoIntegers() throws Exception {
    assertThat(renderHelperValue(helper, 11, "%", 3), is(2));
  }

  @Test
  void coercesEpochFormattedRenderableDateParameterCorrectly() throws Exception {
    Date date = new Date(1663258226792L);
    assertThat(
        renderHelperValue(helper, new RenderableDate(date, "epoch", null), "+", 0),
        is(1663258226792L));
  }

  @Test
  void handlesLargeNegativeIntegerResults() throws Exception {
    assertThat(renderHelperValue(helper, Long.MIN_VALUE, "+", 1), is(Long.MIN_VALUE + 1));
  }
}
