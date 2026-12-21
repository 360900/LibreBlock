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

package org.libreblock.gui.narrator

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.File
import java.math.BigDecimal
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

interface NarratorBackend {
    val active: Boolean

    fun say(text: String, interrupt: Boolean, volume: Float)

    fun clear()

    object Inactive : NarratorBackend {
        override val active get() = false
        override fun say(text: String, interrupt: Boolean, volume: Float) = Unit
        override fun clear() = Unit
    }

    /** The speech dispatcher of the system, through its `spd-say` command; commands run one after another, so a cancel ends before the next line starts. */
    class SpeechDispatcher(private val command: String) : NarratorBackend {
        override val active get() = true
        private val commands = Executors.newSingleThreadExecutor { Thread(it, "Narrator").apply { isDaemon = true } }

        private fun run(vararg arguments: String) = commands.execute {
            try {
                ProcessBuilder(command, *arguments).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor(5, TimeUnit.SECONDS)
            } catch (error: Throwable) {
                Log.log(LogMessageType.GENERAL, LogLevels.VERBOSE) { "Narrator failed: $error" }
            }
        }

        override fun say(text: String, interrupt: Boolean, volume: Float) {
            if (interrupt) run("-C")
            if (volume <= 0.0f) return
            val level = (volume.coerceAtMost(1.0f) * 200.0f - 100.0f).toInt().toString()
            run("-i", level, "--", text)
        }

        override fun clear() = run("-C")
    }

    /** Speaks each line through an own process of [command], one after another; a clear ends the running one. */
    private class ProcessSpeech(private val command: (text: String, volume: Float) -> ProcessBuilder) : NarratorBackend {
        override val active get() = true
        private val lines = Executors.newSingleThreadExecutor { Thread(it, "Narrator").apply { isDaemon = true } }
        private var generation = 0
        private var current: Process? = null

        @Synchronized
        private fun start(generation: Int, text: String, volume: Float): Process? {
            if (generation != this.generation) return null
            return command(text, volume).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().also { current = it }
        }

        override fun say(text: String, interrupt: Boolean, volume: Float) {
            if (interrupt) clear()
            if (volume <= 0.0f) return
            val generation = synchronized(this) { generation }
            lines.execute {
                try {
                    start(generation, text, volume.coerceAtMost(1.0f))?.waitFor()
                } catch (error: Throwable) {
                    Log.log(LogMessageType.GENERAL, LogLevels.VERBOSE) { "Narrator failed: $error" }
                }
            }
        }

        @Synchronized
        override fun clear() {
            generation++
            current?.destroy()
            current = null
        }
    }

    companion object {

        private const val WINDOWS_SCRIPT = "Add-Type -AssemblyName System.Speech; \$speech = New-Object System.Speech.Synthesis.SpeechSynthesizer; \$speech.Volume = [int]\$env:NARRATOR_VOLUME; \$speech.Speak(\$env:NARRATOR_TEXT)"

        /** `say` reads the volume from a command in the text, so the text itself may not hold one. */
        private fun mac(command: String) = ProcessSpeech { text, volume -> ProcessBuilder(command, "[[volm ${BigDecimal(volume.toString()).toPlainString()}]] " + text.replace("[[", "[ [")) }

        private fun windows(command: String) = ProcessSpeech { text, volume ->
            ProcessBuilder(command, "-NoProfile", "-NonInteractive", "-Command", WINDOWS_SCRIPT).apply {
                environment()["NARRATOR_TEXT"] = text
                environment()["NARRATOR_VOLUME"] = (volume * 100.0f).toInt().toString()
            }
        }

        fun system(): NarratorBackend {
            if (System.getenv("LIBREBLOCK_NARRATOR") == "off") return Inactive
            return system(PlatformInfo.OS, System.getenv("PATH") ?: return Inactive)
        }

        internal fun system(os: OSTypes, path: String): NarratorBackend {
            val (name, backend) = when (os) {
                OSTypes.WINDOWS -> Pair("powershell.exe", ::windows)
                OSTypes.MAC -> Pair("say", ::mac)
                else -> Pair("spd-say", ::SpeechDispatcher)
            }
            for (directory in path.split(File.pathSeparatorChar)) {
                val file = File(directory, name)
                if (file.canExecute()) return backend(file.path)
            }
            return Inactive
        }
    }
}
