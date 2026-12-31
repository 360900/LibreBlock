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

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.shutdown.ShutdownReason
import org.libreblock.util.crash.CrashReportUtil
import org.libreblock.util.crash.ReportPrivacy
import org.libreblock.util.crash.freeze.FreezeDumpUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

/** The 15 s close request and shutdown watchdogs of other/client-lifecycle-telemetry; only the real client enables them. */
object ShutdownWatchdog {
    const val TIMEOUT_MS = 15000L
    const val EXIT_CODE = -8
    const val POOL_WAIT_MS = 3000L
    const val NOT_EXITED = "Not exited ${TIMEOUT_MS / 1000} s after shutdown"
    var enabled = false

    /** What a client that closes by itself ends with. */
    @Volatile
    var code = 0

    @Volatile
    private var closing: Thread? = null

    /** A quit or window close request: logs, without forcing anything, when the process still runs [TIMEOUT_MS] later. */
    @Synchronized
    fun closeRequested() {
        if (!enabled || closing != null) return
        closing = start("Close watchdog") { Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Still running ${TIMEOUT_MS / 1000} s after the close request" } }
    }

    /**
     * The client has shut down: the background and I/O pools get [POOL_WAIT_MS] each to finish their tasks, then the process [exit]s.
     * When it has not exited [TIMEOUT_MS] after this call, a crash report is written and the process halts with [EXIT_CODE];
     * that watchdog starts before the pool waits, so they never delay the halt.
     */
    fun closed(exit: () -> Unit = {
        DefaultIOPool.shutdownNow()
        if (code == 0) ShutdownManager.shutdown() else ShutdownManager.shutdown(reason = ShutdownReason("closed", code))
    }): Thread? {
        if (!enabled) return null
        val watchdog = start("Shutdown watchdog") {
            val report = report()
            Log.log(LogMessageType.GENERAL, LogLevels.FATAL) { "$NOT_EXITED, halting (crash report: ${report?.path})" }
            Runtime.getRuntime().halt(EXIT_CODE)
        }
        try {
            for (pool in arrayOf(DefaultThreadPool, DefaultIOPool)) pool.awaitIdle(POOL_WAIT_MS.milliseconds)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        exit()
        return watchdog
    }

    /** The crash report of a client still running [TIMEOUT_MS] after shutdown, with the thread dump. */
    fun report(folder: File = CrashReportUtil.folder()): File? {
        val notes = "$NOT_EXITED\n\n${catchAll { FreezeDumpUtil.dump() } ?: ""}"
        val details = catchAll { CrashReportUtil.createCrashReport(null, notes) } ?: ReportPrivacy.hide(notes)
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
