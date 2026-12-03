/*
 * Copyright 2021-2024 Ona Systems, Inc
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *       http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.smartregister.fhircore.quest

import android.util.Log
import android.util.Log.ERROR
import io.sentry.Breadcrumb
import io.sentry.ScopeCallback
import io.sentry.Sentry
import io.sentry.SentryLevel
import timber.log.Timber

/**
 * Forwards Timber logs to Sentry for builds without logcat access (release / tester).
 *
 * WARN and above become Sentry events; INFO becomes a breadcrumb so the trail leading up to an
 * event is attached to it. VERBOSE/DEBUG are dropped.
 *
 * The log [message] is carried onto the event as the `log_message` extra: callers routinely put the
 * only useful context there (e.g. `Timber.e(throwable, "Failed to render questionnaire <id>")`),
 * and capturing the throwable alone would discard it.
 */
class ReleaseTree : Timber.Tree() {

  public override fun isLoggable(tag: String?, priority: Int): Boolean {
    if (priority == Log.VERBOSE || priority == Log.DEBUG) {
      return false
    }
    return true
  }

  public override fun log(priority: Int, tag: String?, message: String, throwable: Throwable?) {
    when {
      priority >= ERROR || priority == Log.WARN -> captureEvent(priority, tag, message, throwable)
      else ->
        Sentry.addBreadcrumb(
          Breadcrumb().apply {
            this.message = message
            this.category = tag
            this.level = SentryLevel.INFO
          },
        )
    }
  }

  private fun captureEvent(priority: Int, tag: String?, message: String, throwable: Throwable?) {
    val level = if (priority == Log.WARN) SentryLevel.WARNING else SentryLevel.ERROR
    val scopeCallback = ScopeCallback { scope ->
      scope.level = level
      if (message.isNotBlank()) scope.setExtra("log_message", message)
      if (!tag.isNullOrBlank()) scope.setTag("logger", tag)
    }
    if (throwable != null) {
      Sentry.captureException(throwable, scopeCallback)
    } else {
      // Message-only logs (missing config, invalid questionnaire response, ...) never throw, but
      // they are exactly the failures a content tester needs reported.
      Sentry.captureMessage(message, scopeCallback)
    }
  }
}
