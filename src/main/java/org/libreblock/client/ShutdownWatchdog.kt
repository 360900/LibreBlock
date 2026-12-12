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

package org.libreblock.client

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.util.crash.CrashReportUtil
import org.libreblock.util.crash.freeze.FreezeDumpUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File

/** The 15 s shutdown watchdogs of other/client-lifecycle-telemetry statements 9 and 29; only the real client enables them. */
object ShutdownWatchdog {
    const val TIMEOUT_MS = 15000L
    const val EXIT_CODE = -8
    const val NOT_EXITED = "Not exited ${TIMEOUT_MS / 1000} s after shutdown"
    var enabled = false

    @Volatile
    private var closing: Thread? = null

    /** A quit or window close request: logs, without forcing anything, when the process still runs [TIMEOUT_MS] later. */
    @Synchronized
    fun closeRequested() {
        if (!enabled || closing != null) return
        closing = start("Close watchdog") { Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Still running ${TIMEOUT_MS / 1000} s after the close request" } }
    }

    /** The client has shut down: the process [exit]s; when it has not exited [TIMEOUT_MS] later, a crash report is written and the process halts with [EXIT_CODE]. */
    fun closed(exit: () -> Unit = { ShutdownManager.shutdown() }): Thread? {
        if (!enabled) return null
        val watchdog = start("Shutdown watchdog") {
            val report = report()
            Log.log(LogMessageType.GENERAL, LogLevels.FATAL) { "$NOT_EXITED, halting (crash report: ${report?.path})" }
            Runtime.getRuntime().halt(EXIT_CODE)
        }
        exit()
        return watchdog
    }

    /** The crash report of a client still running [TIMEOUT_MS] after shutdown, with the thread dump. */
    fun report(folder: File = CrashReportUtil.folder()): File? {
        val notes = "$NOT_EXITED\n\n${catchAll { FreezeDumpUtil.dump() } ?: ""}"
        val details = catchAll { CrashReportUtil.createCrashReport(null, notes) } ?: notes
        return CrashReportUtil.save(details, folder)
    }

    fun start(name: String, delay: Long = TIMEOUT_MS, action: () -> Unit) = Thread({
        try {
            Thread.sleep(delay)
        } catch (_: InterruptedException) {
            return@Thread
        }
        action()
    }, name).apply {
        isDaemon = true
        start()
    }
}
