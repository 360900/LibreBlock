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

package org.libreblock.gui.eros.util

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.FileUtil.readImage
import org.libreblock.gui.eros.crash.ErosCrashReport.Companion.crash
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.system.SystemUtil
import javafx.application.Application
import javafx.application.Platform
import javafx.stage.Stage
import kotlin.time.Duration.Companion.seconds


class JavaFXInitializer internal constructor() : Application() {

    override fun start(stage: Stage) {
        Platform.setImplicitExit(false)

        JavaFXUtil.JAVA_FX_THREAD = Thread.currentThread()
        JavaFXUtil.HOST_SERVICES = hostServices
        SystemUtil.api = JavaFXSystemAPI()

        JavaFXUtil.LIBREBLOCK_ICONS = SystemUtil.ICONS.map { IntegratedAssets.DEFAULT[it].readImage() }

        Log.log(LogMessageType.JAVAFX, LogLevels.VERBOSE) { "Initialized JavaFX Toolkit!" }
        LATCH.dec()
    }

    companion object {
        private val LATCH = SimpleLatch(2)

        val initialized: Boolean
            get() = LATCH.count == 0

        val initializing: Boolean
            get() = LATCH.count == 1

        @JvmStatic
        @Synchronized
        fun start() {
            check(!initializing && !initialized) { "Already initialized!" }
            Thread.setDefaultUncaughtExceptionHandler { _, exception ->
                if (ShutdownManager.shuttingDown) {
                    return@setDefaultUncaughtExceptionHandler
                }
                exception.printStackTrace(Log.FATAL_PRINT_STREAM)
                exception.crash()
            }

            ShutdownManager += { if (initialized) Platform.exit() }

            Log.log(LogMessageType.JAVAFX, LogLevels.VERBOSE) { "Initializing JavaFX Toolkit..." }
            Thread({ launch(JavaFXInitializer::class.java) }, "JavaFX Toolkit Initializing Thread").start()
            LATCH.dec()
        }

        @JvmStatic
        fun ensureStarted(): Boolean {
            if (!initialized) {
                try {
                    if (!initializing) start()
                    LATCH.await(10.seconds)
                } catch (error: Throwable) {
                    error.printStackTrace()
                }
            }
            return initialized
        }
    }
}
