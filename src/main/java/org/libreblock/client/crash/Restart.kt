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

package org.libreblock.client.crash

import com.sun.jna.NativeLibrary
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.gui.eros.window.WindowProcess
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibC
import java.io.File
import java.lang.management.ManagementFactory
import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Path

/** How the window of a crash starts the client again. */
data class Restart(
    /** The process that crashed: the new one must not run beside it on the same folder */
    val pid: Long,
    /** See [started]: another process may get its number */
    val started: Long?,
    /** Those of Java */
    val options: List<String>,
    val arguments: List<String>,
    /** The terminals and files the client had as its input, output and error output; empty: another program, which only waits for the end of the client */
    val streams: List<String> = List(STREAMS) { "" },
) {

    internal val hasTerminals get() = PlatformInfo.OS == OSTypes.LINUX && streams.any(::onClient)

    private fun onClient(path: String) = path.startsWith("/proc/$pid/fd/") && PINNED.matches(path)

    /** Takes over the client's pins while it is still there. A PTY's name and even its inode number can be reused. */
    internal fun pinTerminals(): Restart {
        if (!hasTerminals) return this
        val original = started != null && started(pid) == started
        return copy(streams = streams.map { path ->
            if (!onClient(path)) path else if (original) pin(path) { terminal(it) && started(pid) == started } else ""
        })
    }

    companion object {
        const val MAIN = "org.libreblock.LibreBlock"

        /** Set for a client that was started again: it leaves out the options that join or open something. */
        const val RESTARTED = "LIBREBLOCK_RESTARTED"

        /** Names the file with the options and arguments of a client that was started again. */
        const val FILE = "LIBREBLOCK_RESTART_FILE"

        /** The folder of a start script that starts the client again when the window leaves [REQUEST] there: see [WindowProcess.bound]. */
        const val SCRIPT = "LIBREBLOCK_START_SCRIPT"
        const val REQUEST = "restart"
        const val STREAMS = 3

        /** Options for Java that it reads by itself, in the order it does. */
        val VARIABLES = listOf("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS")

        /** Those the client was started with, once `main` runs. */
        @Volatile var arguments: List<String>? = null
            private set

        val restarted = !System.getenv(RESTARTED).isNullOrEmpty()
        val script: File? get() = System.getenv(SCRIPT)?.takeIf { it.isNotEmpty() }?.let(::File)

        private val own by lazy { options(ManagementFactory.getRuntimeMXBean().inputArguments, System.getenv()) }
        private val started by lazy { started(ProcessHandle.current().pid()) }
        private val streams by lazy { List(STREAMS, ::stream) }

        /** Remembers the streams before printing a crash can close stdout. */
        internal fun rememberStreams() = streams

        /** The first thing `main` does. */
        fun begin(arguments: List<String>) {
            this.arguments = arguments
            System.getenv(FILE)?.let { File(it).delete() } // Java has read it, and it may have secrets
        }

        /** Null where a new start leads to no title screen or is not possible. */
        fun create(): Restart? {
            val arguments = arguments ?: return null
            if (RenderingOptions.disabled || WindowProcess.bound && script == null) return null
            return Restart(ProcessHandle.current().pid(), started, own, arguments, streams)
        }

        /** [given] without those that Java took from the [environment]: the new process gets them from there, and some are not allowed twice. */
        internal fun options(given: List<String>, environment: Map<String, String>): List<String> {
            val options = given.toMutableList()
            for (variable in VARIABLES) for (option in words(environment[variable].orEmpty())) {
                val index = if (variable == VARIABLES.last()) options.lastIndexOf(option) else options.indexOf(option)
                if (index >= 0) options.removeAt(index)
            }
            return options
        }

        private fun words(text: String): List<String> {
            val words = mutableListOf<String>()
            var word: StringBuilder? = null
            var quote: Char? = null
            for (char in text) when {
                quote != null -> if (char == quote) quote = null else word!!.append(char)
                char == '"' || char == '\'' -> { quote = char; word = word ?: StringBuilder() }
                char.isWhitespace() -> { word?.let { words += it.toString() }; word = null }
                else -> word = (word ?: StringBuilder()).append(char)
            }
            word?.let { words += it.toString() }
            return words
        }

        /** [command] for the program of Java in a file only the user can read, while everybody can read the arguments of a process. */
        internal fun file(command: List<String>): File {
            val file = Files.createTempFile("libreblock", ".args").toFile()
            val lines = command.map { word ->
                val text = StringBuilder("\"")
                for (char in word) when (char) {
                    '"', '\\' -> text.append('\\').append(char)
                    '\n' -> text.append("\\n")
                    '\r' -> text.append("\\r")
                    else -> text.append(char)
                }
                text.append("\"\n")
            }
            try {
                file.writeText(lines.joinToString(""), Charset.forName(System.getProperty("sun.jnu.encoding"))) // as for arguments
            } catch (error: Throwable) {
                file.delete()
                throw error
            }
            return file
        }

        /** The fields of a process behind its name, which may have spaces: its state, then numbers. */
        internal fun stat(pid: Long): List<String>? = try {
            Files.readString(Path.of("/proc/$pid/stat")).substringAfterLast(')').trim().split(' ')
        } catch (_: Exception) {
            null
        }

        /** Tells when the process [pid] started. Linux counts from its own start, while the time Java makes of that moves whenever the clock is set. */
        fun started(pid: Long): Long? {
            if (PlatformInfo.OS == OSTypes.LINUX) return stat(pid)?.getOrNull(STARTED)?.toLongOrNull()
            return ProcessHandle.of(pid).orElse(null)?.info()?.startInstant()?.orElse(null)?.toEpochMilli()
        }

        /** What the stream [number] of this process is, if it is a terminal or a file. */
        private fun stream(number: Int): String = try {
            when (PlatformInfo.OS) {
                OSTypes.LINUX -> {
                    val descriptor = "/proc/self/fd/$number"
                    val path = Files.readSymbolicLink(Path.of(descriptor)).toString()
                    when {
                        terminal(path) -> pin(descriptor) { it == path }
                        // A regular input file was read already.
                        number > 0 && Files.isRegularFile(Path.of(path)) -> path
                        else -> ""
                    }
                }
                OSTypes.WINDOWS -> ""
                else -> if (NativeLibrary.getInstance("c").getFunction("isatty").invokeInt(arrayOf(number)) == 1) TERMINAL else ""
            }
        } catch (_: Throwable) {
            ""
        }

        private fun pin(path: String, keep: (String) -> Boolean): String {
            val fd = runCatching { LibC.openPath(path) }.getOrDefault(-1)
            if (fd < 0) return ""
            val pinned = "/proc/${ProcessHandle.current().pid()}/fd/$fd"
            if (runCatching { keep(Files.readSymbolicLink(Path.of(pinned)).toString()) }.getOrDefault(false)) return pinned
            LibC.close(fd)
            return ""
        }

        private fun terminal(path: String) = !path.endsWith(" (deleted)") && (path.startsWith("/dev/pts/") || path.startsWith("/dev/tty"))

        /** Reopens the pinned device, if its name still points to it, or the output file as before. */
        internal fun target(stream: String): File? {
            val file = stream.takeIf { it.isNotEmpty() }?.let(::File) ?: return null
            if (PlatformInfo.OS != OSTypes.LINUX) return file
            if (terminal(stream)) return null // it was not pinned
            if (!PINNED.matches(stream)) return file
            return runCatching {
                val pinned = file.toPath()
                val name = Files.readSymbolicLink(pinned)
                file.takeIf { terminal(name.toString()) && Files.isSameFile(pinned, name) }
            }.getOrNull()
        }

        private const val STARTED = 19
        private const val TERMINAL = "/dev/tty"
        private val PINNED = Regex("""/proc/\d+/fd/\d+""")
    }
}
