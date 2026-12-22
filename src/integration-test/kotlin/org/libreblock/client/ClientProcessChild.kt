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

package org.libreblock.client

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.LibreBlockSIT
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReport
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MusicSettingsMenu
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.gui.rendering.sound.OpenALBackend
import org.libreblock.gui.rendering.sound.SoundBackend
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.terminal.RunConfiguration
import java.io.File
import java.io.PrintStream
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** A client in a process of its own, for what changes the whole process: the native libraries it loads and the crash sequence, which ends it. */
object ClientProcessChild {

    /** Starts the child in [mode] with [properties] and returns its exit code and output; OpenAL plays to its silent null device. */
    fun run(mode: String, home: Path, properties: Map<String, String> = emptyMap()): Pair<Int, String> {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val command = listOf(java, "-Xmx1G", "--enable-native-access=ALL-UNNAMED") + properties.map { "-D${it.key}=${it.value}" } + listOf("-cp", System.getProperty("java.class.path"), ClientProcessChild::class.java.name, mode, home.toString())
        val output = home.resolve("output.log").toFile()
        val process = ProcessBuilder(command).apply { environment()["ALSOFT_DRIVERS"] = "null" }.redirectErrorStream(true).redirectOutput(output).start()
        try {
            check(process.waitFor(180, TimeUnit.SECONDS)) { "The child process did not end:\n${output.readText()}" }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
        return process.exitValue() to output.readText()
    }

    private class Backend : SoundBackend {
        override val running = true
        override fun acquire(stream: Boolean) = null
        override fun service() = Unit
        override fun releaseAll() = println("sounds stopped, shutting down: ${ShutdownManager.shuttingDown}")
        override fun listener(position: Vec3d, forward: Vec3f, up: Vec3f) = Unit
    }

    @JvmStatic
    fun main(args: Array<String>) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        RunConfiguration.home = Path.of(args[1])
        val backend: (() -> Unit)? = when (args[0]) {
            "device-arrives" -> ::deviceArrives
            else -> null
        }
        if (backend != null) {
            backend()
            Runtime.getRuntime().halt(0)
        }
        val client = Client(createProfiles().apply { System.getProperty("libreblock.test.device")?.let { audio.device = it } })
        when (args[0]) {
            "audio" -> startWithAudio(client)
            "crash" -> crashOnTitle(client)
        }
        Runtime.getRuntime().halt(0)
    }

    /** A client started with sound; ends once the sound engine is running or was given up. */
    private fun startWithAudio(client: Client) {
        client.start(audio = true, assets = false)
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60)
        while (System.nanoTime() < end) {
            val audio = client.rendering.audioPlayer ?: break
            if (audio.initialized) break
            Thread.sleep(50)
        }
        println("client state: ${client.state}")
        println("audio player: ${client.rendering.audioPlayer?.let { "present" } ?: "none"}")
        println("audio devices: ${MusicSettingsMenu.devices()}")
        println("audio device option: ${client.environment.profiles.audio.device}")
        WidgetSound.playClick(client.context.renderer[GUIRenderer]!!)
        println("click played")
        client.stop()
    }

    /** Devices that exist only once [present] is set. */
    private class ArrivingDevices : OpenALBackend.Devices() {
        @Volatile
        var present = false

        /** Whether opening throws. */
        @Volatile
        var broken = false

        override fun list() = if (present) super.list() else emptyList()
        override fun default() = if (present) super.default() else null
        override fun open(name: String?): Long {
            if (broken) throw IllegalStateException("broken device")
            return if (present) super.open(name) else 0L
        }
    }

    /** No device at startup, then one arrives: the engine notices on its next poll and reopens. */
    private fun deviceArrives() {
        val devices = ArrivingDevices()
        val queue = Queue()
        val backend = OpenALBackend({ error("no assets") }, queue, system = devices)
        backend.open()
        println("running at startup: ${backend.running}")
        Thread.sleep(POLL)
        println("changed without a device: ${backend.deviceChanged()}")
        devices.present = true
        Thread.sleep(POLL)
        println("changed once a device arrived: ${backend.deviceChanged()}")
        var reopened = false
        backend.restart { reopened = true }
        println("changed while reopening: ${backend.deviceChanged()}")
        // stopping everything meanwhile keeps the reopening
        backend.releaseAll()
        queue.work()
        println("reopened: $reopened, running: ${backend.running}")
        Thread.sleep(POLL)
        println("changed after reopening: ${backend.deviceChanged()}")

        devices.broken = true
        reopened = false
        backend.restart { reopened = true }
        println("broken device restarting: ${backend.restarting}")
        queue.work()
        println("broken device ended: $reopened, running: ${backend.running}, restarting: ${backend.restarting}")
        Thread.sleep(POLL)
        println("changed with a broken device: ${backend.deviceChanged()}")
        devices.broken = false
        backend.restart()
        queue.work()
        println("running once repaired: ${backend.running}")
        backend.shutdown()
    }

    private const val POLL = 1100L

    /** A crash on the title screen, without a session, through the crash sequence; it ends the process. */
    private fun crashOnTitle(client: Client) {
        client.start(audio = false, assets = false)
        client.rendering.audioPlayer = AudioPlayer(client.rendering).apply { engine.backend = Backend() }
        println("crashing")
        ClientCrashes.crash(CrashReport("Title screen test crash", RuntimeException("test")), PrintStream(File(RunConfiguration.home.toFile(), "report.txt")), client)
    }
}
