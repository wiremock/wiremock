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

import com.github.jknack.handlebars.Options;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

public class MathsHelper extends HandlebarsHelper<Object> {

  private static final MathContext DIVISION_PRECISION = new MathContext(16, RoundingMode.HALF_UP);

  @Override
  public Object apply(Object context, Options options) throws IOException {
    if (options.params.length != 2) {
      return handleError(
          "All maths functions require two operands and an operator as parameters e.g. 3 '+' 2");
    }

    BigDecimal left = coerceToBigDecimal(context);
    String operator = options.params[0].toString();
    BigDecimal right = coerceToBigDecimal(options.params[1]);

    BigDecimal result;
    switch (operator) {
      case "+" -> result = left.add(right);
      case "-" -> result = left.subtract(right);
      case "*", "x" -> result = left.multiply(right);
      case "/" -> result = divide(left, right);
      case "%" -> result = left.remainder(right);
      default -> {
        return handleError(operator + " is not a valid mathematical operator");
      }
    }

    return reduceToPrimitiveNumber(result);
  }

  // Rounding to the scale of the left operand made 10 / 4 yield 3, so round to 16 digits instead
  private static BigDecimal divide(BigDecimal left, BigDecimal right) {
    if (right.signum() == 0) {
      // Keeps the message of this error, which a MathContext division words differently
      throw new ArithmeticException("/ by zero");
    }
    BigDecimal quotient = left.divide(right, DIVISION_PRECISION);
    // Keeps at least the scale of the left operand, so 10 / 0.5 still yields 20 and not 2E+1,
    // and large whole results keep all their digits
    return quotient.scale() < left.scale() ? left.divide(right, RoundingMode.HALF_UP) : quotient;
  }

  private static BigDecimal coerceToBigDecimal(Object value) {
    if (value instanceof Integer) {
      return new BigDecimal((int) value);
    }

    if (value instanceof Long) {
      return new BigDecimal((long) value);
    }

    if (value instanceof Double) {
      return BigDecimal.valueOf((double) value);
    }

    if (value instanceof Float) {
      return BigDecimal.valueOf((float) value);
    }

    try {
      return new BigDecimal(value.toString());
    } catch (NumberFormatException e) {
      return new BigDecimal(0);
    }
  }

  private static Object reduceToPrimitiveNumber(BigDecimal value) {
    if (value == null) {
      return null;
    }

    if (value.scale() == 0) {
      long longValue = value.longValue();
      if (longValue <= Integer.MAX_VALUE && longValue >= Integer.MIN_VALUE) {
        return value.intValue();
      }

      return longValue;
    }

    return value.doubleValue();
  }
}
