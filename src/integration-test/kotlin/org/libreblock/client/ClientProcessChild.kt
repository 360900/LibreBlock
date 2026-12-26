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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.concurrent.worker.tree.TaskTreeBuilder
import de.bixilon.kutil.concurrent.worker.tree.TreeWorker
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.LibreBlock
import org.libreblock.LibreBlockSIT
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReport
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.config.profile.profiles.audio.AudioProfileManager
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MusicSettingsMenu
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.gui.rendering.sound.OpenALBackend
import org.libreblock.gui.rendering.sound.SoundBackend
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.gui.rendering.system.window.WindowCreationException
import org.libreblock.gui.rendering.system.window.WindowFactory
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.system.window.glfw.GlfwWindow
import org.libreblock.main.BootTasks
import org.libreblock.main.LibreBlockBoot
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.cli.CLI
import org.libreblock.terminal.commands.ConnectCommand
import org.libreblock.util.KUtil
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.logging.LogOptions
import java.io.File
import java.io.PrintStream
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.seconds

/** A client in a process of its own, for what changes the whole process: the native libraries it loads and the crash sequence, which ends it. */
object ClientProcessChild {
    const val WINDOW_FAILURE = "Failed to create the GLFW window"
    const val DESTROYED = "The window was destroyed"
    const val SHUTDOWN_LOG = "Saving final settings during shutdown"

    /** Starts the child in [mode] with [properties] and returns its exit code and output; OpenAL plays to its silent null device. */
    fun run(mode: String, home: Path, properties: Map<String, String> = emptyMap()): Pair<Int, String> {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val command = listOf(java, "-Xmx1G", "--enable-native-access=ALL-UNNAMED", "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}") +
            properties.map { "-D${it.key}=${it.value}" } +
            listOf("-cp", System.getProperty("java.class.path"), ClientProcessChild::class.java.name, mode, home.toString())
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
        when (args[0]) {
            "window" -> failWindowAtStartup()
            "headless-display-error" -> runCatching(::headlessDisplayError).getOrElse {
                it.printStackTrace()
                exitProcess(1)
            }
            "shutdown" -> shutdown()
            "exit-while-drawing" -> runCatching(::exitWhileDrawing).getOrElse {
                it.printStackTrace()
                exitProcess(1)
            }
            "exit-while-frame-fails" -> runCatching { exitWhileDrawing(failing = true) }.getOrElse {
                it.printStackTrace()
                Runtime.getRuntime().halt(1)
            }
            "versions" -> failVersionLoad()
            "terminal-window" -> return connectWithoutWindow()
            "device-arrives" -> deviceArrives()
            "audio" -> startWithAudio(Client(createProfiles().apply { System.getProperty("libreblock.test.device")?.let { audio.device = it } }))
            "crash" -> crashOnTitle(Client(createProfiles()))
            else -> error("Unknown child mode: ${args[0]}")
        }
        Runtime.getRuntime().halt(0)
    }

    private fun headlessDisplayError() {
        val client = Client(createProfiles())
        val context = client.context
        val window = (context.window as DummyWindow).apply {
            fullscreenPixels = Vec2i(1200, 900)
            fullscreen = true
            onShowError = GlfwWindow(context)::showError
        }
        context::system.forceSet(object : RenderSystem by context.system {
            override val maxTextureSize = 1024
        })
        try {
            client.start(audio = false, assets = false)
            check(client.state == ClientStates.TITLE)
            check(!window.fullscreen)
            check(window.size == Vec2i(1024, 900))
        } finally {
            client.stop()
        }
    }

    private fun shutdown() {
        val home = RunConfiguration.home
        val options = GameOptions(home.resolve(GameOptionsManager.FILE))
        val server = ServerData("Test server", "localhost")
        ServerList(home).apply {
            add(server, hidden = false)
            save()
        }
        ShutdownManager.addHook {
            options.maxFps.set(60)
            options.save()
            server.resourcePackPolicy = ServerData.ResourcePackPolicy.DISABLED
            ServerList.saveSingle(server, home).get(5, TimeUnit.SECONDS)
        }
        LogOptions.async = true
        Log.log(LogMessageType.GENERAL) { SHUTDOWN_LOG }
        ShutdownWatchdog.enabled = true
        ShutdownWatchdog.closed()
        error("Shutdown returned instead of exiting")
    }

    /** Ends the process like a signal does, by its shutdown hooks only, while the render loop runs; its last frame can be [failing]. */
    private fun exitWhileDrawing(failing: Boolean = false) {
        KUtil.init()
        WindowFactory.factory = object : WindowFactory {
            override fun create(context: RenderContext): Window = object : DummyWindow(context) {
                override fun destroy() = println(DESTROYED)
            }
        }
        val client = Client(createProfiles())
        client.start(audio = false, assets = false)
        if (failing) {
            ClientCrashes.enabled = true
            ClientCrashes.prepare()
            val drawing = CountDownLatch(1)
            client.rendering.runOnRenderThread {
                client.context.renderer.register(object : Renderer {
                    override val context = client.context
                    override val framebuffer = null

                    override fun postDraw() {
                        drawing.countDown()
                        while (!ShutdownManager.shuttingDown) Thread.sleep(1)
                        error("last frame")
                    }
                })
            }
            drawing.await()
        }
        exitProcess(0)
    }

    private fun failWindowAtStartup() {
        val failStartup = LibreBlock::class.java.getDeclaredMethod("failStartup", Throwable::class.java).apply { isAccessible = true }
        failStartup.invoke(LibreBlock, IllegalStateException("Window initialization failed", WindowCreationException(WINDOW_FAILURE)))
        error("Window startup failure did not exit")
    }

    private fun failVersionLoad() {
        // Setup has already registered the version, so running its boot task again fails.
        val tree = TaskTreeBuilder().also(LibreBlockBoot::register)
        for (task in BootTasks.entries) {
            if (task != BootTasks.VERSIONS && task != BootTasks.LANGUAGE_FILES && task != BootTasks.CLIENT) tree -= task
        }
        TreeWorker(tree.build()).work(null)
        error("Version loading failure did not exit")
    }

    private fun connectWithoutWindow() {
        ProfileOptions.path = RunConfiguration.home.resolve("profiles")
        ProfileManagers.load(null)
        AccountProfileManager.selected.apply {
            val account = OfflineAccount("Tester", null)
            entries[account.id] = account
            selected = account
        }
        AudioProfileManager.selected.skipLoading = true
        WindowFactory.factory = object : WindowFactory {
            override fun create(context: RenderContext): Window = object : DummyWindow(context) {
                override fun init(profile: RenderingProfile, initialSize: Vec2i) {
                    throw IllegalStateException("Window initialization failed", WindowCreationException(WINDOW_FAILURE))
                }
            }
        }
        ShutdownWatchdog.enabled = true
        ClientCrashes.enabled = true
        DefaultThreadPool.errorHandler = ClientCrashes::poolError
        CLI.commands.addChild(ConnectCommand.node)
        CLI.execute("connect \"127.0.0.1\" \"${VersionLoader.VANILLA}\"")
        check(DefaultThreadPool.awaitIdle(30.seconds)) { "The connect command did not finish" }
        check(Client.active == null)
        ClientCrashes.check()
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
