/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client.crash

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.lwjgl.system.Configuration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.PrintStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.function.Supplier
import kotlin.system.exitProcess

/**
 * The native library loading stage after the launch arguments are parsed; every failure ends the process with exit code -3.
 * The LWJGL libraries are only loaded when they are used: the core library with rendering or native memory, the others only with rendering.
 */
object NativeLibraries {
    const val EXIT = -3
    const val TITLE = "Loading native libraries"
    internal const val JNA_FOLDER = "jna.tmpdir"
    internal const val EXTRACT_FOLDER = "org.lwjgl.system.SharedLibraryExtractPath"
    internal const val NETTY_FOLDER = "io.netty.native.workdir"
    internal const val NOT_CAPTURING = "<LWJGL debug enabled, not capturing>"
    internal const val FOREIGN = "The window and the sound need a system with glibc, this one uses musl. Install the Flatpak, it brings glibc along, or start with --headless."
    private const val PROBE = "libreblock-probe"
    private const val LIBRARY_SIZE = 1 shl 20

    /** Why JNA could not be loaded, so nothing backed by it is tried again; null when it loaded or was not tried */
    @Volatile
    var jnaFailure: Throwable? = null
        internal set

    /** The folder JNA unpacks its library into by itself; tests replace it. */
    internal var cache: () -> File? = ::jnaCache

    /** A library of the load sequence, loaded by [load]. */
    internal class Library(val name: String, val load: () -> Unit)

    /** Whether the class [type] is part of this build, without initializing it */
    internal fun present(type: String) = try {
        Class.forName(type, false, NativeLibraries::class.java.classLoader)
        true
    } catch (_: ClassNotFoundException) {
        false
    }

    /** A library loaded by initializing [type]; null when [present] says it is not part of this build. */
    private fun library(name: String, type: String, present: (String) -> Boolean, prepare: () -> Unit = {}): Library? {
        if (!present(type)) return null
        return Library(name) { prepare(); Class.forName(type, true, NativeLibraries::class.java.classLoader) }
    }

    internal val SYSTEM = Library("LWJGL system") {
        // The default backend's warning can block on a full stderr
        if (Runtime.version().feature() >= 25 && Configuration.MEMORY_BACKEND.get() == null) {
            Configuration.MEMORY_BACKEND.set("ffm")
        }
        org.lwjgl.system.Library.initialize()
    }

    /** The libraries loaded after [SYSTEM], in random order: only with rendering, and only those of this build. */
    internal fun libraries(rendering: Boolean, present: (String) -> Boolean = ::present): List<Library> {
        if (!rendering) return emptyList()
        return listOfNotNull(
            library("GLFW", "org.lwjgl.glfw.GLFW", present) { if (PlatformInfo.OS == OSTypes.MAC) Configuration.GLFW_LIBRARY_NAME.set("glfw_async") },
            library("OpenGL", "org.lwjgl.opengl.GL", present),
            library("OpenAL", "org.lwjgl.openal.ALC", present),
            library("STB", "org.lwjgl.stb.LibSTB", present),
            library("freetype", "org.lwjgl.util.freetype.FreeType", present),
        )
    }

    /** Probes the Vulkan loader; its failure is only logged, so rendering keeps its OpenGL fallback. */
    internal fun probeVulkan(
        rendering: Boolean,
        present: (String) -> Boolean = ::present,
        initialize: (String) -> Unit = { Class.forName(it, true, NativeLibraries::class.java.classLoader) },
    ) {
        if (!rendering) return
        val type = "org.lwjgl.vulkan.VK"
        try {
            if (present(type)) initialize(type)
        } catch (error: Throwable) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Vulkan loader probe failed: $error" }
        }
    }

    /** The native library stage; a failure ends the process with a startup report. */
    fun load(rendering: Boolean, nativeMemory: Boolean) {
        try {
            preflight(rendering, nativeMemory)
        } catch (error: Throwable) {
            if (rendering && foreign(error)) {
                Log.log(LogMessageType.RENDERING, LogLevels.FATAL) { FOREIGN }
                exitProcess(EXIT)
            }
            ClientCrashes.natives(error)
        }
    }

    /** Whether [error] is a library that can not load because this process runs on musl: the ones of LWJGL are built for glibc. */
    internal fun foreign(error: Throwable, maps: File = File("/proc/self/maps")): Boolean {
        if (generateSequence(error) { it.cause }.none { it is UnsatisfiedLinkError }) return false
        return try {
            maps.useLines { lines -> lines.any { "/ld-musl-" in it } }
        } catch (_: IOException) {
            false
        }
    }

    /** The folder checks, JNA and, when LWJGL is used, the load sequence; throws the error of the first failure. */
    internal fun preflight(rendering: Boolean, nativeMemory: Boolean, jna: () -> Unit = { Class.forName("com.sun.jna.Native", true, NativeLibraries::class.java.classLoader) }) {
        val lwjgl = rendering || nativeMemory
        val fallback = if (System.getProperty(JNA_FOLDER) == null) unpackFolder(cache()) else null
        if (fallback != null) System.setProperty(JNA_FOLDER, fallback.path)
        folder(System.getProperty(JNA_FOLDER))
        jna(if (fallback == null) System.getProperty(JNA_FOLDER) else null, jna) // the report does not list what others have in the temporary folder
        if (lwjgl) folder(System.getProperty(EXTRACT_FOLDER))
        folder(System.getProperty(NETTY_FOLDER))
        if (lwjgl) sequence(SYSTEM, {
            probeVulkan(rendering)
            libraries(rendering)
        })
    }

    /** Where JNA unpacks its library by itself; null where that is the temporary folder. */
    private fun jnaCache(): File? {
        val home = System.getProperty("user.home")
        val caches = when (PlatformInfo.OS) {
            OSTypes.LINUX -> System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() }?.let(::File) ?: File(home, ".cache")
            OSTypes.MAC -> File(home, "Library/Caches")
            else -> return null
        }
        return File(caches, "JNA/temp")
    }

    /** The temporary folder [temp] when a library does not fit into [cache], as on a full disk; null when it does, or fits into neither. */
    internal fun unpackFolder(cache: File?, temp: File = File(System.getProperty("java.io.tmpdir")), fits: (File) -> Boolean = ::fits) = if (cache == null || fits(cache) || !fits(temp)) null else temp

    private fun fits(folder: File) = try {
        Files.createDirectories(folder.toPath())
        val probe = File.createTempFile(PROBE, null, folder)
        try {
            probe.writeBytes(ByteArray(LIBRARY_SIZE))
        } finally {
            Files.delete(probe.toPath())
        }
        true
    } catch (_: IOException) {
        false
    }

    /** Creates the folder [path] when set and checks that a file in it can be written, locked, read back and deleted. */
    internal fun folder(path: String?) {
        if (path == null) return
        val folder = File(path)
        Files.createDirectories(folder.toPath())
        val probe = File.createTempFile(PROBE, null, folder)
        try {
            val data = PROBE.toByteArray(StandardCharsets.UTF_8)
            RandomAccessFile(probe, "rw").use { file ->
                file.channel.lock().use {
                    file.write(data)
                    file.seek(0)
                    val read = ByteArray(data.size).also { file.readFully(it) }
                    check(read.contentEquals(data)) { "The probe file $probe reads back differently" }
                }
            }
        } finally {
            Files.delete(probe.toPath())
        }
    }

    internal fun jna(folder: String? = System.getProperty(JNA_FOLDER), load: () -> Unit) {
        try {
            load()
        } catch (error: Throwable) {
            jnaFailure = error
            val report = CrashReport("Loading JNA", error)
            if (folder != null) report.section("Library directory contents")["Contents of JNA library directory"] = contents(folder)
            throw ReportedException(report)
        }
    }

    /**
     * Loads [system], then the libraries [discover] finds, in the order [shuffle] gives; discovering them is part of the sequence, so its failure is `Loading libraries`.
     * The loader's debug output is captured by the log [capture] starts while the sequence runs; without a loader to capture it stays empty.
     */
    internal fun sequence(system: Library, discover: () -> List<Library>, shuffle: (List<Library>) -> List<Library> = { it.shuffled() }, capture: () -> LoaderLog = LoaderLog::start) {
        val log = try {
            capture()
        } catch (_: Throwable) {
            LoaderLog(true)
        }
        var order: List<Library> = emptyList()
        var index = -1
        try {
            load(system, order, index, log)
            order = shuffle(discover())
            for ((position, library) in order.withIndex()) {
                index = position
                load(library, order, index, log)
            }
        } catch (error: ReportedException) {
            throw error
        } catch (error: Throwable) {
            val report = CrashReport("Loading libraries", error)
            loaded(report, order, index)
            throw ReportedException(report)
        } finally {
            log.stop()
        }
    }

    private fun load(library: Library, order: List<Library>, index: Int, log: LoaderLog) {
        try {
            library.load()
        } catch (error: Throwable) {
            val report = CrashReport("Loading library ${library.name}", error)
            val contents = report.section("Library directory contents")
            val shared = System.getProperty("java.library.path")
            val lwjgl = System.getProperty("org.lwjgl.librarypath")
            if (shared == lwjgl) {
                contents["Contents of shared library directory"] = contents(shared)
            } else {
                contents["Contents of java.library.path "] = contents(shared)
                contents["Contents of org.lwjgl.librarypath"] = contents(lwjgl)
            }
            contents.detail("LWJGL platform") { org.lwjgl.system.Platform.get().getName() }
            contents.detail("LWJGL architecture") { org.lwjgl.system.Platform.getArchitecture().name }
            report.section("LWJGL debug log")["Log"] = log.text()
            loaded(report, order, index)
            throw ReportedException(report)
        }
    }

    private fun loaded(report: CrashReport, order: List<Library>, index: Int) {
        val section = report.section("Libraries loaded")
        section["Loading order"] = order.joinToString(",") { it.name }
        section["Loading index"] = index
    }

    /** The entries of the folder [path], one line each with its kind, or why there are none; a list of folders (joined by `;` or by the host's [separator]) is not read. */
    internal fun contents(path: String?, separator: Char = File.pathSeparatorChar): String {
        if (path == null) return "<not set>"
        if (';' in path || separator in path) return "<multiple directories>"
        val folder = File(path)
        if (!folder.isDirectory) return "<not a directory>"
        val files = folder.listFiles()?.sortedBy { it.name } ?: emptyList()
        if (files.isEmpty()) return "<empty>"
        return files.joinToString("\n", prefix = "\n") { "\t\t${it.name}: ${kind(it)}" }
    }

    private fun kind(file: File) = when {
        Files.isSymbolicLink(file.toPath()) -> "link"
        file.isDirectory -> "directory"
        file.isFile -> "file"
        else -> "other"
    }

    /**
     * The library loader's debug output while the load sequence runs; [capturing] is false when that output was enabled before, so it goes where it was sent.
     * The loader keeps the stream it was given, so output after [stop] goes on to [after], the stream the debug output went to before, or is dropped when there was none.
     */
    internal class LoaderLog(val capturing: Boolean, private val after: OutputStream? = null) {
        /** Whether the loader writes to [stream]: only when there is a stream to pass its later output on to */
        val forwarding get() = capturing && after != null
        private val buffer = ByteArrayOutputStream()
        @Volatile
        private var open = capturing

        /** Takes the output while [open], then passes it on to [after] */
        val stream = PrintStream(object : OutputStream() {
            override fun write(byte: Int) {
                if (open) synchronized(buffer) { buffer.write(byte) } else after?.write(byte)
            }

            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                if (open) synchronized(buffer) { buffer.write(bytes, offset, length) } else after?.write(bytes, offset, length)
            }

            override fun flush() {
                if (!open) after?.flush()
            }
        }, true, StandardCharsets.UTF_8)

        fun stop() {
            open = false
        }

        fun text(): String = if (!capturing) NOT_CAPTURING else synchronized(buffer) { buffer.toString(StandardCharsets.UTF_8) }

        companion object {

            /**
             * Sends the loader's debug output to a new log when the user turned LWJGL's debug mode on without it; the loader only writes that output in debug mode.
             * Debug mode is never turned on here: LWJGL reads it once, so its debug checks would stay on for the whole session. Without it, the log stays empty.
             * LWJGL reads the debug stream once, too, so later debug messages go to the same stream and on to the one the user chose.
             */
            fun start(): LoaderLog {
                val log = of(Configuration.DEBUG.get() ?: false, Configuration.DEBUG_LOADER.get() ?: false, Configuration.DEBUG_STREAM.get())
                if (!log.forwarding) return log
                Configuration.DEBUG_LOADER.set(true)
                Configuration.DEBUG_STREAM.set(log.stream)
                return log
            }

            /** The log for LWJGL's [debug] and [loader] output settings and its configured debug [stream] */
            internal fun of(debug: Boolean, loader: Boolean, stream: Any?): LoaderLog = when {
                debug && loader -> LoaderLog(false)
                debug -> LoaderLog(true, previous(stream))
                else -> LoaderLog(true)
            }

            /** The stream LWJGL writes its debug output to for the configured [value]: a stream, a supplier of one or the name of a supplier class; standard error otherwise. */
            internal fun previous(value: Any?): PrintStream {
                val stream = when (value) {
                    is PrintStream -> value
                    is Supplier<*> -> value.get()
                    is String -> try {
                        (Class.forName(value).getConstructor().newInstance() as? Supplier<*>)?.get()
                    } catch (_: Exception) {
                        null
                    }
                    else -> null
                }
                return stream as? PrintStream ?: System.err
            }
        }
    }
}
