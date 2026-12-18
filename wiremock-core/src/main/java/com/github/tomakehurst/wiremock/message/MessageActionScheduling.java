/*
 * Copyright (C) 2025-2026 Thomas Akehurst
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
package com.github.tomakehurst.wiremock.message;

import static com.github.tomakehurst.wiremock.common.LocalNotifier.notifier;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

import java.util.concurrent.ScheduledExecutorService;
import org.jspecify.annotations.Nullable;

final class MessageActionScheduling {

  private MessageActionScheduling() {}

  @SuppressWarnings("FutureReturnValueIgnored")
  static void runAfter(
      long delayMillis, @Nullable ScheduledExecutorService scheduler, Runnable action) {
    if (delayMillis <= 0 || scheduler == null) {
      action.run();
      return;
    }

    scheduler.schedule(
        () -> {
          try {
            action.run();
          } catch (Exception e) {
            notifier().error("Failed to run a delayed message action", e);
          }
        },
        delayMillis,
        MILLISECONDS);
  }
}
