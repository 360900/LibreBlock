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

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.ProcessEnd
import org.libreblock.gui.rendering.system.window.glfw.DisplayLoss
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Two reasons to end at once: the client saves and is gone in time all the same. */
@Test(groups = ["client"])
class ShutdownTest {
    private lateinit var temp: Path
    private val processes = ArrayList<Process>()

    @BeforeMethod
    fun setup() {
        temp = Files.createTempDirectory("libreblock-shutdown")
    }

    @AfterMethod
    fun teardown() {
        processes.forEach { it.destroyForcibly().waitFor() }
        processes.clear()
        temp.toFile().deleteRecursively()
    }

    private fun start(vararg command: String, name: String) = ProcessBuilder(*command).redirectErrorStream(true).redirectOutput(temp.resolve(name).toFile()).start().also { processes += it }

    private fun child(mode: String, display: String = "") = start(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx256M", "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path"), ShutdownChild::class.java.name, mode, temp.resolve("saved").toString(), display, name = "log")

    private fun log() = temp.resolve("log").let { if (Files.exists(it)) Files.readString(it) else "" }

    private fun await(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
        while (!condition()) {
            assertTrue(System.nanoTime() < end, "$what: ${log()}")
            Thread.sleep(5)
        }
    }

    private fun Process.ends(code: Int) {
        assertTrue(waitFor(25, TimeUnit.SECONDS), "still running: ${log()}")
        assertEquals(exitValue(), code, log())
    }

    fun `a signal while the client closes waits for its saves, also behind a hook that fails`() {
        if (PlatformInfo.OS == OSTypes.WINDOWS) throw SkipException("No signals")
        val child = child("signal")
        await("The hooks") { "saving" in log() }
        child.destroy()
        child.ends(143)
        assertEquals(Files.readString(temp.resolve("saved")), "all")
    }

    private fun display(): Pair<Process, String> {
        if (PlatformInfo.OS != OSTypes.LINUX) throw SkipException("No X11")
        val output = temp.resolve("number")
        val server = try {
            ProcessBuilder("Xvfb", "-displayfd", "1", "-nolisten", "tcp", "-screen", "0", "64x64x24").redirectOutput(output.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD).start().also { processes += it }
        } catch (_: java.io.IOException) {
            throw SkipException("No Xvfb")
        }
        await("The display") { Files.readString(output).endsWith("\n") || !server.isAlive }
        if (!server.isAlive) throw SkipException("Xvfb does not start")
        return server to ":${Files.readString(output).trim()}"
    }

    fun `a lost display ends the client by its hooks`() {
        val (server, display) = display()
        val child = child("display", display)
        await("The connection") { "connected" in log() }
        server.destroyForcibly()
        child.ends(DisplayLoss.EXIT_CODE)
        assertEquals(Files.readString(temp.resolve("saved")), "all")
    }

    fun `a display lost while a signal ends the client changes nothing`() {
        val (server, display) = display()
        val child = child("display", display)
        await("The connection") { "connected" in log() }
        child.destroy()
        await("The hooks") { "saving" in log() }
        server.destroyForcibly()
        child.ends(DisplayLoss.EXIT_CODE)
        assertEquals(Files.readString(temp.resolve("saved")), "all")
    }

    fun `the system ends a process that nothing else ends`() {
        if (PlatformInfo.OS == OSTypes.WINDOWS) throw SkipException("No alarm")
        child("stuck").ends(142)
    }
}

internal object ShutdownChild {
    @JvmStatic
    fun main(args: Array<String>) {
        ProcessEnd.prepare()
        repeat(8) { ShutdownManager.addHook { throw IllegalStateException("broken") } }
        ShutdownManager.addHook {
            System.out.println("saving")
            System.out.flush()
            Thread.sleep(1500)
            Files.writeString(Path.of(args[1]), "all")
        }
        when (args[0]) {
            "signal" -> ShutdownManager.shutdown()
            "stuck" -> {
                ProcessEnd.limit(1000)
                Thread.sleep(Long.MAX_VALUE)
            }
            "display" -> {
                ClientCrashes.prepare()
                val type = Class.forName("com.sun.jna.NativeLibrary") // only the client itself is compiled with it
                val library = type.getMethod("getInstance", String::class.java).invoke(null, "libX11.so.6")
                fun call(name: String, result: String, vararg arguments: Any): Any? {
                    val function = type.getMethod("getFunction", String::class.java).invoke(library, name)
                    return function.javaClass.getMethod(result, Array<Any>::class.java).invoke(function, arguments)
                }
                val display = call("XOpenDisplay", "invokePointer", args[2])!!
                DisplayLoss.follow()
                System.out.println("connected")
                System.out.flush()
                while (true) { // like the render thread, with a call that waits for the server
                    call("XSync", "invokeInt", display, 0)
                    Thread.sleep(1)
                }
            }
        }
    }
}
