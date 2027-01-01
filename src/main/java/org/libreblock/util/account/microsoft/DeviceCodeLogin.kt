/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.util.account.microsoft

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.schedule.TaskScheduler.runLater
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.language.OwnText
import org.libreblock.data.language.OwnTextError
import org.libreblock.util.account.microsoft.code.MicrosoftDeviceCode
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.TimeoutException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** One sign-in with a device code: asks for the code, then for its answer until there is one, the code expires or [cancel] is called. */
class DeviceCodeLogin(
    private val onCode: (MicrosoftDeviceCode) -> Unit,
    private val onError: (Throwable) -> Unit,
    private val onSuccess: (AuthenticationResponse) -> Unit,
    private val obtain: () -> MicrosoftDeviceCode = MicrosoftOAuthUtils::obtainDeviceCode,
    private val check: (MicrosoftDeviceCode) -> AuthenticationResponse? = MicrosoftOAuthUtils::checkDeviceCode,
    private val async: (() -> Unit) -> Unit = { DefaultThreadPool += { it() } },
    private val later: (Duration, () -> Unit) -> Unit = { delay, task -> runLater(delay) { task() } },
) {
    @Volatile
    private var cancelled = false

    /** No request starts after this, and no callback runs for one that is still under way. */
    fun cancel() {
        cancelled = true
    }

    fun start() = async { run() }

    private fun run() {
        if (cancelled) return
        val code = try {
            obtain()
        } catch (exception: Throwable) {
            return fail(exception)
        }
        if (cancelled) return
        Log.log(LogMessageType.AUTHENTICATION, LogLevels.INFO) { "Obtained a device code" }
        onCode(code)
        poll(code, minOf(now() + MicrosoftOAuthUtils.MAX_CHECK_TIME, code.expires))
    }

    private fun poll(code: MicrosoftDeviceCode, end: ValueTimeMark) {
        if (cancelled) return
        try {
            val response = check(code)
            if (cancelled) return
            if (now() > end) throw SignInTimeout()
            if (response == null) return later(code.interval.seconds) { poll(code, end) }
            Log.log(LogMessageType.AUTHENTICATION, LogLevels.INFO) { "The device code was confirmed, logging in..." }
            onSuccess(response)
        } catch (exception: Throwable) {
            fail(exception)
        }
    }

    private fun fail(exception: Throwable) {
        if (cancelled) return
        Log.log(LogMessageType.AUTHENTICATION, LogLevels.VERBOSE) { exception }
        onError(exception)
    }
}

/** The player did not confirm the code before it expired. */
class SignInTimeout(override val text: OwnText = OwnText("main.account.error.timeout")) : TimeoutException(text.english), OwnTextError
