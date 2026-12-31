/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.eros.crash

import de.bixilon.kutil.collections.CollectionUtil.toSynchronizedSet
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.file.watcher.FileWatcherService
import de.bixilon.kutil.shutdown.AbstractShutdownReason
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReport
import org.libreblock.gui.eros.Eros
import org.libreblock.gui.eros.window.WindowProcess
import org.libreblock.gui.rendering.Rendering
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.crash.CrashReportUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType


object ErosCrashReport {

    /**
     * Creates, saves and prints a crash report, opens its window, then kills all connections, hides the game and ends the process.
     * Special: Does not use any general functions/translations/..., because when a crash happens, you can't rely on anything.
     */
    fun Throwable?.crash(notes: String = "-/-") {
        if (!CrashReportState.begin()) return
        ClientCrashes.release()
        ClientCrashes.arm() // whatever hangs from here on
        val activity = ClientCrashes.activity()
        val details = try {
            CrashReportUtil.createCrashReport(this, notes)
        } catch (error: Throwable) {
            CrashReport.least(notes, this, error)
        }
        val path = CrashReportUtil.save(details)
        ClientCrashes.printing {
            Log.SYSTEM_OUT_STREAM.println(details)
            Log.SYSTEM_OUT_STREAM.flush()
        }

        val shown = catchAll { ClientCrashes.show(activity, this, path, details) } == true
        if (!shown && !Eros.disabled) catchAll {
            Log.log(LogMessageType.WINDOWS, LogLevels.FATAL) { "Can not show the crash report${path?.let { ", it is in $it" } ?: ""}. Exit!" }
        }

        catchAll {
            for (session in PlaySession.ACTIVE_CONNECTIONS.toSynchronizedSet()) {
                session.terminate()
            }
            Rendering.current?.let { it.queue += { it.window.visible = false } } // only its own thread may touch it, and closes it at the exit
        }

        // Kill some stuff
        catchAll { FileWatcherService.stop() }

        val code = AbstractShutdownReason.CRASH.exitCode
        if (!shown || !WindowProcess.bound) ClientCrashes.exit(code)
        Thread({ ClientCrashes.exit(code) }, "Crash window").start() // it waits there until the window is closed
    }
}
