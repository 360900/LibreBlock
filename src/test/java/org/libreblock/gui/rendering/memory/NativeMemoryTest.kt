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

package org.libreblock.gui.rendering.memory

import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.sound.OpenALBackend
import org.libreblock.gui.rendering.sound.sounds.ResolvedSound
import org.libreblock.gui.rendering.system.window.glfw.GlfwWindow
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.system.MemoryUtil
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.PrintStream
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.io.path.readText
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Native memory in a process of its own: a fault there ends the process, and LWJGL's debug allocator only starts with it. */
class NativeMemoryTest {
    @TempDir
    lateinit var folder: Path

    private fun run(mode: String, vararg lines: String) {
        val output = folder.resolve("output.log")
        val process = ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx256M", "--enable-native-access=ALL-UNNAMED",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}", "-XX:ErrorFile=${folder.resolve("crash.log")}", "-Dorg.lwjgl.util.DebugAllocator=true",
            "-cp", System.getProperty("java.class.path"), NativeMemoryChild::class.java.name, mode,
        ).apply { environment()["ALSOFT_DRIVERS"] = "null" }.redirectErrorStream(true).redirectOutput(output.toFile()).start()
        try {
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), "The child process did not end")
        } finally {
            process.destroyForcibly()
        }
        val text = output.readText()
        assertEquals(0, process.exitValue(), text)
        for (line in lines) assertContains(text, line)
    }

    @Test
    fun `closing a window that was never created leaves GLFW alone`() = run("absent-window", "closed")

    @Test
    fun `a window is freed once with its monitor callback`() = run("window", "monitor callback left: false", "closed twice")

    @Test
    fun `sounds dropped while they are decoded free their memory`() = run("sound", "stream dropped before its start: 0 bytes left", "device closed while decoding: 0 bytes left")
}

object NativeMemoryChild {
    /** Not through the log, which may still hold lines when the process ends. */
    private val out = PrintStream(FileOutputStream(FileDescriptor.out), true)

    @JvmStatic
    fun main(args: Array<String>) {
        when (args[0]) {
            "absent-window" -> absentWindow()
            "window" -> window()
            "sound" -> sound()
            else -> error("Unknown child mode: ${args[0]}")
        }
        Runtime.getRuntime().halt(0)
    }

    private fun field(name: String) = GlfwWindow::class.java.getDeclaredField(name).apply { isAccessible = true }

    /** A window object on GLFW's null platform; the class starts GLFW on a pool thread first, which fails without a display. */
    private fun create(): GlfwWindow {
        val window = GlfwWindow(UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext)
        (field("initLatch").get(null) as SimpleLatch).await()
        field("initFailure").set(null, null)
        glfwTerminate()
        glfwInitHint(GLFW_PLATFORM, GLFW_PLATFORM_NULL)
        check(glfwInit())
        return window
    }

    private fun absentWindow() {
        val window = create()
        window.forceClose()
        window.destroy()
        out.println("closed")
    }

    private fun window() {
        val window = create()
        glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
        field("window").setLong(window, glfwCreateWindow(640, 360, "LibreBlock", 0, 0))
        GlfwWindow::class.java.getDeclaredMethod("initCallbacks").apply { isAccessible = true }.invoke(window)
        window.destroy()
        out.println("monitor callback left: ${glfwSetMonitorCallback(null) != null}")
        window.forceClose()
        window.destroy()
        out.println("closed twice")
    }

    private fun allocated(): Long {
        var bytes = 0L
        MemoryUtil.memReport { _, memory, _, _, _ -> bytes += memory }
        return bytes
    }

    /** Every asset is the same tone and waits for [read] once it is opened. */
    private fun sound() {
        val tone = NativeMemoryChild::class.java.getResourceAsStream("/sound/tone.ogg")!!.readAllBytes()
        val reading = Semaphore(0)
        val read = Semaphore(0)
        val assets = object : AssetsManager by IntegratedAssets.DEFAULT {
            override fun get(path: ResourceLocation) = tone.inputStream().also { reading.release(); read.acquire() }
        }
        val queue = Queue()
        val backend = OpenALBackend({ assets }, queue)
        val decoder = OpenALBackend::class.java.getDeclaredField("decoder").apply { isAccessible = true }.get(backend) as Executor
        fun decode() {
            reading.acquire()
            read.release()
            CompletableFuture.runAsync({}, decoder).join()
        }

        fun play(stream: Boolean) = backend.acquire(stream)!!.play(ResolvedSound(minecraft("tone"), minecraft("sounds/tone.ogg"), stream = stream), false)

        backend.open()
        check(backend.running)
        // what is loaded only once is loaded
        for (stream in listOf(false, true)) {
            play(stream)
            decode()
            queue.work()
            backend.releaseAll()
            queue.work()
        }
        backend.close()
        val before = allocated()

        backend.open()
        play(true)
        decode()
        backend.releaseAll()
        queue.work()
        out.println("stream dropped before its start: ${allocated() - before} bytes left")

        val stopped = allocated()
        backend.preload(setOf(minecraft("sounds/tone.ogg")))
        reading.acquire()
        backend.close()
        reading.release()
        decode()
        out.println("device closed while decoding: ${allocated() - stopped} bytes left")
        backend.shutdown()
    }
}
