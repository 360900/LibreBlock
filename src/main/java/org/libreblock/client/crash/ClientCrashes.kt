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

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.schedule.TaskScheduler
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.removeObserver
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.shutdown.ShutdownReason
import org.libreblock.client.Client
import org.libreblock.client.DisconnectReport
import org.libreblock.client.ShutdownWatchdog
import org.libreblock.gui.rendering.system.window.glfw.DisplayLoss
import org.libreblock.config.KeptFiles
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.eros.crash.CrashReportState
import org.libreblock.gui.eros.window.WindowContent
import org.libreblock.gui.eros.window.WindowProcess
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.system.opengl.GlDebugMessages
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.SurfaceState
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.gui.rendering.system.window.WindowCreationException
import org.libreblock.modding.loader.ModLoader
import org.libreblock.properties.LibreBlockP
import org.libreblock.properties.LibreBlockProperties
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.terminal.RunConfiguration
import org.libreblock.terminal.cli.CLI
import org.libreblock.util.crash.ReportPrivacy
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.Version
import java.io.File
import java.io.OutputStream
import java.io.PrintStream
import java.lang.management.ManagementFactory
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.LockSupport
import kotlin.reflect.jvm.isAccessible
import kotlin.system.exitProcess

/** Crash reports of the client, the stored crash and the crash sequence */
object ClientCrashes {
    val FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")
    const val STARTUP = "Startup"
    const val PRE_RENDER = "Pre render"
    const val RENDER = "Render"
    const val POST_RENDER = "Post render"
    private const val SHUTDOWN = "Game shutdown"

    /** Only the real client crashes the process; elsewhere errors propagate as before. */
    @Volatile var enabled = false
    @Volatile var phase = STARTUP
    @Volatile var ticks = 0L
    @Volatile var created = System.currentTimeMillis()
    /** LibreBlock's own size for the memory reserve; the reference names no size. */
    const val RESERVE_BYTES = 10 * 1024 * 1024
    /** After this long in the crash sequence the process halts, whatever still runs. */
    const val HALT_MS = 30000L
    /** And this long after that the system ends it, if the halt itself does not come through. */
    private const val NATIVE_MS = 5000L
    private const val PRINT_MS = 3000L
    const val MAX_SUPPRESSED = 8
    private val reload = ReloadRecord()
    private var stored: CrashReport? = null
    @Volatile private var reserve: ByteArray? = null
    private val fatal = AtomicReference<Throwable?>()
    @Volatile private var unrelayed: Throwable? = null
    @Volatile private var unrelayedThread: Thread? = null
    @Volatile private var armed = false
    @Volatile private var held = false
    @Volatile private var window: WindowProcess.Opened? = null
    @Volatile private var deadline = 0L
    @Volatile private var code = -2
    @Volatile private var forwarded = 0L
    /** The one of the process, where the log could not load. */
    @Volatile private var output: PrintStream? = null
    private var watchdog: Thread? = null
    private var stalled: Thread? = null

    val reserved get() = reserve != null

    fun reserve() {
        reserve = ByteArray(RESERVE_BYTES)
    }

    /** Allocates the memory reserve, starts the halt watchdog and routes the pools' errors, so the crash path allocates none of them once memory has run out. */
    fun prepare() {
        reserve()
        DefaultThreadPool += { WindowProcess.prepare(); ReportPrivacy.prepare() }
        if (watchdog == null) {
            stalled = Thread(::crashStalled, "Stalled main loop")
            limit()
            Runtime.getRuntime().addShutdownHook(Thread(::exiting, "Exit watchdog"))
        }
        Thread.setDefaultUncaughtExceptionHandler(::uncaught)
        DefaultThreadPool.errorHandler = ::poolError
        DefaultIOPool.errorHandler = ::poolError
        TaskScheduler.errorHandler = ::poolError
    }

    /** Starts what halts the process, see [watch]. */
    private fun limit() {
        watchdog = Thread(::watch, "Crash watchdog").apply { isDaemon = true; start() }
    }

    /** Released first when memory runs out: before the out-of-memory recovery and before the crash sequence fills its report. */
    fun release() {
        reserve = null
    }

    /** Halts [HALT_MS] after the crash sequence began; a forwarded error the main loop has not taken [HALT_MS] after it came (the main thread waits for something that never ends) starts the crash sequence on [stalled]. */
    private fun watch() {
        while (true) {
            val now = System.nanoTime()
            val since = forwarded
            when {
                held -> LockSupport.park()
                armed -> if (now - deadline >= 0) Runtime.getRuntime().halt(code) else LockSupport.parkNanos(deadline - now)
                fatal.get() != null && since != 0L -> if (now - since >= HALT_MS * 1_000_000) {
                    if (!ShutdownManager.shuttingDown) catchAll { stalled?.start() }
                    arm()
                } else LockSupport.parkNanos(since + HALT_MS * 1_000_000 - now)
                else -> LockSupport.park()
            }
        }
    }

    private fun crashStalled() {
        val error = fatal.get() ?: return
        crash(error)
    }

    /**
     * Any exit, a SIGTERM included, halts the process when its shutdown hooks still run [HALT_MS] later. That time starts only once the hosted
     * servers ended, which has its own limit: a halt before would leave them behind.
     */
    private fun exiting() {
        if (!armed) code = ShutdownWatchdog.EXIT_CODE
        try {
            SingleplayerManager.exit()
        } finally {
            arm()
        }
        ShutdownManager.await(HALT_MS)
        if (DisplayLoss.lost) ProcessEnd.leave(DisplayLoss.EXIT_CODE)
    }

    internal fun arm() {
        if (!armed) {
            deadline = System.nanoTime() + HALT_MS * 1_000_000
            armed = true
            ProcessEnd.limit(HALT_MS + NATIVE_MS)
        }
        watchdog?.let { LockSupport.unpark(it) }
        catchAll { quiet() }
    }

    /** What libraries print while the report is made goes to the log, or nowhere without one: it must not wait for a terminal. */
    private fun quiet() = try {
        Log.init()
    } catch (_: Throwable) {
        if (output == null) output = System.out
        val nowhere = PrintStream(OutputStream.nullOutputStream())
        System.setOut(nowhere)
        System.setErr(nowhere)
    }

    /** Whether [error] is a fatal error kind that the real client hands to its main loop. */
    fun fatalKind(error: Throwable) = enabled && error !is Exception

    /** A fatal error kind raised off the main thread by work 26.4 does on it (packet decoding and handling, joining the server): it is thrown on the main thread at its next frame, reaching the main loop (the first out-of-memory error then recovers, a later one crashes). */
    fun forward(error: Throwable): Boolean {
        if (!fatalKind(error)) return false
        if (fatal.get() == null) {
            forwarded = System.nanoTime()
            fatal.compareAndSet(null, error)
            watchdog?.let { LockSupport.unpark(it) }
        }
        return true
    }

    /** A fatal error kind ending any other thread (a network event loop, a library's thread) goes to the main loop as [forward] does, so the client never waits for a thread that is gone; anything else is printed as before. */
    fun uncaught(thread: Thread, error: Throwable) {
        if (forward(error)) return
        catchAll {
            System.err.print("Exception in thread \"${thread.name}\" ")
            error.printStackTrace()
        }
    }

    /** Drops a forwarded error not thrown yet: the out-of-memory recovery left the session it came from. */
    fun dropForwarded() {
        fatal.set(null)
    }

    /** The error handler of the shared worker and IO pools and of the task scheduler: in the real client every error is relayed, elsewhere it is printed. Never throws, so the pool thread survives; a relay that cannot allocate is finished on the main thread. */
    fun poolError(error: Throwable) = poolError(Thread.currentThread(), error)

    fun poolError(thread: Thread, error: Throwable) {
        try {
            if (enabled) relayWorker(thread, error) else error.printStackTrace()
        } catch (_: Throwable) {
            if (enabled && unrelayed == null) {
                unrelayedThread = thread
                unrelayed = error
            }
        }
    }

    class ReloadRecord {
        var number = 0
        var reason: String? = null
        var finished = false
        var packs: List<String> = emptyList()
        var recovery: Throwable? = null
    }

    @Synchronized
    fun reloadStarted(reason: String, packs: List<String>, recovery: Throwable? = null) {
        reload.number++
        reload.reason = reason
        reload.finished = false
        reload.packs = packs
        reload.recovery = recovery
    }

    @Synchronized
    fun reloadFinished() {
        reload.finished = true
    }

    /** A crash of a worker thread, relayed to the main thread. */
    @Synchronized
    fun relayWorker(thread: Thread, error: Throwable) {
        var cause = error
        if (cause is CompletionException && cause.cause != null) cause = cause.cause!!
        val report = CrashReport.of(cause, "Exception on worker thread")
        report.section("ThreadInfo")["Name"] = thread.name
        relay(report)
    }

    @Synchronized
    fun relay(report: CrashReport) {
        val current = stored
        if (current == null) stored = report else if (current.error !== report.error && current.error.suppressed.size < MAX_SUPPRESSED) current.error.addSuppressed(report.error)
    }

    /** A crash recorded by the client, filled at once and replacing any stored one. */
    fun record(title: String, error: Throwable) {
        val report = CrashReport.of(error, title)
        fill(report, hostEntries = false)
        synchronized(this) { stored = report }
    }

    /** Stores [report] as is, to be thrown at the main thread's next task run. */
    @Synchronized
    fun store(report: CrashReport) {
        stored = report
    }

    /** The stored crash, thrown on the main thread when it runs [tasks]; a fatal error handed over by [forward] is thrown first, as it is, in every frame. */
    fun check(tasks: Boolean = true) {
        // taken in one step: a pool thread checking at the same time would hand the same error over again
        if (fatal.get() != null) fatal.getAndSet(null)?.let { throw it }
        if (!tasks) return
        unrelayed?.let {
            unrelayed = null
            relayWorker(unrelayedThread ?: Thread.currentThread(), it)
        }
        val report = synchronized(this) { stored ?: return }
        throw ReportedException(report)
    }

    @Synchronized
    fun clear() {
        stored = null
        fatal.set(null)
        unrelayed = null
    }

    private val TERMINAL = setOf("finish_configuration", "start_configuration")

    /** The `Incoming Packet` and `Connection` sections of a crash while handling a packet. */
    fun packet(report: CrashReport, name: String, state: ProtocolStates?, session: PlaySession? = null) {
        val packet = report.section("Incoming Packet", 1)
        packet["Type"] = "clientbound/${if (':' in name) name else "minecraft:$name"}"
        packet["Is Terminal"] = name.substringAfter(':') in TERMINAL
        packet["Is Skippable"] = false
        connection(report, state, session)
    }

    fun connection(report: CrashReport, state: ProtocolStates?, session: PlaySession?) {
        val connection = report.section("Connection", 1)
        connection["Protocol"] = state?.name?.lowercase()
        connection["Flow"] = "CLIENTBOUND"
        if (session == null) return
        for ((key, value) in DisconnectReport.connection(session)) connection[key] = value
        if (session.reportDetails.isNotEmpty()) {
            val details = report.section("Custom Server Details", 1)
            for ((key, value) in session.reportDetails) details[key] = value
        }
    }

    /** A scheduled main-thread task: ordinary exceptions are logged and dropped, fatal errors and reported out-of-memory or stack overflow pass. */
    fun runTask(task: Runnable) {
        if (!enabled) return ignoreAll { task.run() } ?: Unit
        try {
            task.run()
        } catch (error: Exception) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { error }
            if (error is ReportedException && fatal(error)) throw error
        }
    }

    fun fatal(error: ReportedException): Boolean {
        var cause = error.report.error
        while (cause is ReportedException) cause = cause.report.error
        return cause is OutOfMemoryError || cause is StackOverflowError
    }

    /** A main loop error: a reported error keeps its report, anything else (a completion wrapper too) is an `Unexpected error`. */
    fun mainLoop(error: Throwable) = (error as? ReportedException)?.report ?: CrashReport("Unexpected error", error)

    /** The render step wrapper: the `Render Frame` report with its `Render Frame Details` section. */
    fun renderFrame(error: Throwable, postEffects: List<Any>): CrashReport {
        val report = CrashReport.of(error, "Render Frame")
        val section = report.section("Render Frame Details", 1)
        section["Modules"] = ""
        section["Post effects"] = "[${postEffects.joinToString(", ")}]"
        return report
    }

    /** The level tick wrapper: the `Exception in world tick` report with its `Affected level` section; [session] is null once the level is gone. */
    fun worldTick(error: Throwable, session: PlaySession?): CrashReport {
        val report = CrashReport.of(error, "Exception in world tick")
        affectedLevel(report, session)
        return report
    }

    fun clientTicks(ticks: Long) = String.format(Locale.ROOT, "%d ticks / %.3fs", ticks, ticks / 20.0)

    private fun seconds(seconds: Double) = String.format(Locale.ROOT, "%.3fs", seconds)

    /** The location text of a block position in a level from [minY] to [maxY]. */
    fun location(x: Int, y: Int, z: Int, minY: Int, maxY: Int): String {
        val cx = x shr 4
        val cz = z shr 4
        val rx = x shr 9
        val rz = z shr 9
        return "World: ($x,$y,$z), Section: (at ${x and 15},${y and 15},${z and 15} in $cx,${y shr 4},$cz; chunk contains blocks ${cx * 16},$minY,${cz * 16} to ${cx * 16 + 15},$maxY,${cz * 16 + 15}), " +
            "Region: ($rx,$rz; contains chunks ${rx * 32},${rz * 32} to ${rx * 32 + 31},${rz * 32 + 31}, blocks ${rx * 512},$minY,${rz * 512} to ${rx * 512 + 511},$maxY,${rz * 512 + 511})"
    }

    fun permission(level: Int) = when {
        level >= 4 -> "owner"
        level == 3 -> "admin"
        level == 2 -> "gamemaster"
        level == 1 -> "moderator"
        else -> "none"
    }

    fun player(type: String, name: String, id: Int?, x: Double, y: Double, z: Double, mode: String?, permission: Int) =
        String.format(Locale.ROOT, "%s{name=%s, id=%s, pos=[%.2f,%.2f,%.2f], mode=%s, permission=%s}", type, name, id, x, y, z, mode, permission(permission))

    fun players(texts: List<String>) = "${texts.size} total; ${texts.joinToString(", ")}"

    fun renderDistance(effective: Int, option: Int) = "$effective/$option chunks"

    fun uptime(report: CrashReport) {
        val section = report.section("Uptime", 1)
        section["JVM uptime"] = seconds(ManagementFactory.getRuntimeMXBean().uptime / 1000.0)
        section["Wall uptime"] = seconds((System.currentTimeMillis() - created) / 1000.0)
        section["High-res time"] = seconds(System.nanoTime() / 1.0E9)
        section["Client ticks"] = clientTicks(ticks)
    }

    /** The level entries of a crash report for [session]'s level. */
    fun level(section: CrashReportSection, session: PlaySession) {
        val world = session.world
        section.detail("Players in level") {
            players(world.entities.snapshot().filterIsInstance<PlayerEntity>().map { player ->
                val position = player.physics.position
                val permission = if (player === session.player) session.player.permissionLevel else 0
                player(player.javaClass.simpleName, player.additional.name, world.entities.getId(player), position.x, position.y, position.z, player.listGamemode?.name, permission)
            })
        }
        section.detail("Chunk stats") { "${world.chunks.capacity}, ${world.chunks.chunks.size}" }
        section.detail("Level dimension") { world.name ?: world.dimension.effects }
        section.detail("Level time") { "${world.time.age} game time, ${session.clocks.total(minecraft("overworld"))} day time" }
        spawn(section) {
            val position = session.player.compass.position
            location(position.x, position.y, position.z, world.dimension.minY, world.dimension.maxY)
        }
        section.detail("Server brand") { session.serverInfo.brand }
        section["Server type"] = if (SingleplayerSessions.manager(session) != null) "Integrated singleplayer server" else "Non-integrated multiplayer server"
        section.detail("Tracked entity count") { world.entities.size }
        section.detail("Client weather") { "Raining: ${world.raining}, thundering: ${world.thundering}" }
    }

    fun spawn(section: CrashReportSection, location: () -> String?) {
        try {
            section["Level spawn location"] = location()
        } catch (error: Throwable) {
            section["Level Data Unobtainable"] = CrashReportSection.error(error)
        }
    }

    fun affectedLevel(report: CrashReport, session: PlaySession?) {
        val section = report.section("Affected level", 1)
        if (session == null) section["Problem"] = "Level is null!" else level(section, session)
    }

    @Synchronized
    private fun lastReload(report: CrashReport) {
        val section = report.section("Last reload", 1)
        section["Reload number"] = reload.number
        val reason = reload.reason ?: return
        section["Reload reason"] = reason
        section["Finished"] = if (reload.finished) "Yes" else "No"
        section["Packs"] = reload.packs.joinToString(", ")
        reload.recovery?.let {
            section["Recovery"] = "Yes"
            section["Recovery reason"] = CrashReport.stackTrace(it, "")
        }
    }

    /**
     * The sections and system entries the crash sequence attaches, in fill order; a failure stops filling silently. A recorded crash is
     * filled again by the crash sequence, so its first fill leaves out the host entries ([hostEntries] false) and the second writes them.
     */
    fun fill(report: CrashReport, client: Client? = Client.active, hostEntries: Boolean = true) {
        try {
            uptime(report)
            report.section("Window", 1)["Error section"] = phase
            val session = client?.session?.takeIf { it.world.loaded }
            if (session != null) level(report.section("Affected level", 1), session)
            lastReload(report)
            if (hostEntries) host(report)
            clientDetails(report.system, client)
        } catch (_: Throwable) {
        }
    }

    /** The client entries of the system section, which need the session; without the processor text, whose first read may wait for another program. */
    internal fun fillClient(report: CrashReport, client: Client? = Client.active) {
        catchAll { clientEntries(report.system, client) }
    }

    /** The rest of the system section after [fillClient]; other programs tell some of it, so this may take long. */
    internal fun fillHost(report: CrashReport) {
        catchAll { host(report) }
        catchAll { processor(report.system) }
    }

    /** The host entries, placed right after the version entries, so they precede the client entries of an earlier fill. Entries written before a failure stay. */
    private fun host(report: CrashReport) {
        val host = CrashReportSection(report.system.title)
        try {
            CrashSystemDetails.fill(host)
        } finally {
            report.system.entries.addAll(minOf(CrashReport.VERSION_ENTRIES, report.system.entries.size), host.entries)
        }
    }

    fun surface(dxgi: Boolean, acquired: Boolean, suboptimal: Boolean, configuration: Triple<String, Int, Int>?): String {
        val builder = StringBuilder()
        if (dxgi) builder.append("DXGI, ")
        if (acquired) builder.append("acquired, ")
        if (suboptimal) builder.append("suboptimal, ")
        if (configuration == null) builder.append("unconfigured") else builder.append(configuration.first).append(", ").append(configuration.second).append(" x ").append(configuration.third)
        return builder.toString()
    }

    fun surface(state: SurfaceState) = surface(false, false, false, state.presentMode?.let { Triple(it, state.width, state.height) })

    /**
     * The client entries of the system details; without [client] the conditional ones are left out. [language] is the selected language
     * code, null while no language is loaded; [optionsLoaded] whether the options entries are written.
     */
    fun clientDetails(section: CrashReportSection, client: Client?, language: String? = selectedLanguage(client), optionsLoaded: Boolean = GameOptionsManager.enabled) {
        clientEntries(section, client, language, optionsLoaded)
        processor(section)
    }

    private fun clientEntries(section: CrashReportSection, client: Client?, language: String? = selectedLanguage(client), optionsLoaded: Boolean = GameOptionsManager.enabled) {
        section["Launched Version"] = launchedVersion()
        section.detail("Backend library") { "LWJGL version ${Version.getVersion()}" }
        val context = client?.context
        section.detail("Window size") { context?.window?.size?.let { "${it.x}x${it.y}" } ?: "<not initialized>" }
        section.detail("Surface Info") { context?.window?.let { surface(it.surface) } ?: "<no surface>" }
        section.detail("SDL Platform") { context?.window?.platform ?: "unknown platform" }
        val system = context?.system
        if (system == null || !system.active) {
            section["Graphics Device"] = "<none>"
        } else {
            section["Graphics Device"] = system.gpuType
            section["Graphics Backend"] = "OpenGL"
            section["Graphics Vendor"] = system.vendorString
            section["Graphics Drivers"] = system.version
            section["Graphics Device Extensions"] = system.extensions.joinToString(", ")
            section["Graphics Device Type"] = system.deviceType
            section["Graphics Device Features"] = system.deviceFeatures.text()
        }
        section["GL debug messages"] = if (system == null || !system.active) "<no renderer available>" else GlDebugMessages.active?.text() ?: "<debugging unavailable>"
        section.detail("Is Modded") { ModLoader.mods.mods.size.let { if (it > 0) "Definitely; $it mods loaded" else "Probably not. No mods loaded" } }
        section["Universe"] = if (client != null) "400921fb54442d18" else "404"
        section["Type"] = "Client"
        val options = GameOptionsManager.options
        if (optionsLoaded) {
            if (client != null && system != null && system.active) {
                val warnings = GpuWarnings.evaluate(system.gpuType, system.version, system.vendorString, GpuWarnings.NONE)
                if (warnings.isNotEmpty()) section["GPU Warnings"] = warnings
            }
            section["Transparency"] = if (options.improvedTransparency.value) "shader" else "regular"
            section.detail("Render Distance") {
                val option = options.renderDistance.value
                renderDistance(OptionsSpec.effectiveRenderDistance(option, client?.session?.world?.view?.serverViewDistance ?: 0), option)
            }
            section.detail("Narrator config") { NarratorModes.byId(options.narrator.value).name }
        }
        if (client != null) {
            section.detail("Narrator status") { context?.narrator?.active }
            section.detail("Resource Packs") {
                val incompatible = options.incompatibleResourcePacks.value.toSet()
                options.resourcePacks.value.joinToString(", ") { if (it in incompatible) "$it (incompatible)" else it }
            }
            section.detail("Sound Cache") { (client.rendering.audioPlayer?.cacheStats() ?: (0 to 0L)).let { "${it.second} bytes in ${it.first} buffers" } }
        }
        if (language != null) section["Current Language"] = language
        section["Locale"] = Locale.getDefault()
        section["System encoding"] = System.getProperty("sun.jnu.encoding") ?: "<not set>"
        section["File encoding"] = System.getProperty("file.encoding") ?: "<not set>"
    }

    private fun processor(section: CrashReportSection) {
        section["CPU"] = if (NativeLibraries.jnaFailure != null) "<unknown>" else CPU
    }

    private fun selectedLanguage(client: Client?): String? = catchAll {
        val session = client?.session?.takeIf { it.languageOrNull != null } ?: return@catchAll client?.profiles?.eros?.general?.language
        session.settingsManager.language
    }

    private const val UNKNOWN_VERSION = "unknown"

    /** The version name of this build; read from the build info when a crash comes before it was loaded */
    fun launchedVersion(): String {
        val loaded: LibreBlockP? = LibreBlockProperties
        loaded?.let { return it.general.name }
        return catchAll { (LibreBlockPropertiesLoader.read() ?: LibreBlockPropertiesLoader.UNKNOWN).general.name } ?: UNKNOWN_VERSION
    }

    /** The processor text, read once; not read once JNA, which the reading needs, failed to load */
    private val CPU: String by lazy {
        try {
            "${Runtime.getRuntime().availableProcessors()}x ${oshi.SystemInfo().hardware.processor.processorIdentifier.name.replace(Regex("\\s+"), " ")}"
        } catch (_: Throwable) {
            "<unknown>"
        }
    }

    fun folder(home: File = RunConfiguration.home.toFile()) = File(home, "crash-reports")

    fun fileName(time: LocalDateTime) = "crash-${FILE_TIME.format(time)}-client.txt"

    /** Saves [report] once, with its [text] if that is there already; null on failure. */
    fun save(report: CrashReport, folder: File = folder(), time: LocalDateTime = LocalDateTime.now(), text: String? = null): File? {
        report.file?.let { return it }
        return try {
            val file = KeptFiles.report(folder.toPath(), fileName(time).removeSuffix(".txt")).toFile()
            Files.writeString(file.toPath(), text ?: report.text(), StandardCharsets.UTF_8)
            report.file = file
            file
        } catch (error: Throwable) {
            null
        }
    }

    /** The text that is printed, saved and shown; the smallest one where the full one can not be made. */
    internal fun text(report: CrashReport): String = try {
        report.text()
    } catch (error: Throwable) {
        CrashReport.least(report.title, report.error, error)
    }

    /**
     * Runs [action], which prints, but waits only [PRINT_MS] for it: a terminal that is stopped or a pipe nobody reads takes nothing. Without
     * memory for its thread nothing is printed. Never throws.
     */
    internal fun printing(action: () -> Unit) {
        catchAll { Thread({ catchAll(action) }, "Crash output").apply { isDaemon = true; start() }.join(PRINT_MS) }
    }

    /**
     * Saves [text], then writes it and the launcher marker to [stream], else to standard output, and closes that; the [trace] goes to the log.
     * Each step survives running out of memory. The log may be what failed: it is only asked for its stream once the file is there.
     */
    private fun print(report: CrashReport, text: String, stream: PrintStream?, folder: File = folder(), trace: Throwable? = null): File? {
        val file = save(report, folder, text = text)
        catchAll { if (WindowProcess.available()) Restart.rememberStreams() }
        printing {
            val out = stream ?: catchAll { Log.SYSTEM_OUT_STREAM } ?: output ?: System.out
            catchAll { trace?.printStackTrace() }
            catchAll { Log.log(LogMessageType.GENERAL, LogLevels.FATAL) { "Game crashed: ${report.title}" } }
            catchAll { out.println(text) }
            catchAll { if (file != null) out.println("#@!@# Game crashed! Crash report saved to: #@!@# ${file.absolutePath}") else out.println("#@?@# Game crashed! Crash report could not be saved. #@?@#") }
            catchAll { out.flush() }
            catchAll { out.close() }
        }
        return file
    }

    /**
     * The crash sequence up to the exit: the reserve is released before anything allocates, the halt watchdog armed, the report filled, saved and
     * printed, its window opened by [show], then [stop] runs; the exit code. Never throws.
     */
    fun sequence(
        report: CrashReport,
        out: PrintStream?,
        fill: (CrashReport) -> Unit,
        stop: () -> Unit,
        folder: File = folder(),
        show: (File?, String) -> Unit = { _, _ -> },
    ): Int {
        release()
        arm()
        catchAll { fill(report) }
        val text = text(report)
        val file = catchAll { print(report, text, out, folder) }
        code = if (file != null) -1 else -2
        catchAll { show(file, text) } // before what may hang
        catchAll { stop() }
        return code
    }

    /** A main loop crash: the reserve is released and the halt watchdog armed before the report is made; the process ends even when nothing can be allocated. */
    fun crash(error: Throwable?): Nothing { // nullable: Kotlin's check of a parameter allocates its name, before the reserve is released
        release()
        arm()
        catchAll { crash(mainLoop(error!!)) }
        Runtime.getRuntime().halt(code)
        throw error!!
    }

    /** The crash sequence; ends the process, at the latest [HALT_MS] after it began. Another thread crashing meanwhile waits for that end. */
    fun crash(report: CrashReport, out: PrintStream? = null, client: Client? = Client.active, fill: Boolean = true): Nothing {
        release()
        begin { report }
        exit(sequence(
            report, out,
            fill = { if (fill) fill(it, client) },
            stop = { stop(client) },
            show = { file, text -> show(activity(client), report.error, file, text) },
        ))
    }

    /** Returns for the first crash only. Another thread stays here until the process ends, a crash within the crash goes back to it. */
    private fun begin(report: () -> CrashReport) {
        if (CrashReportState.begin()) return
        if (CrashReportState.own) throw ReportedException(report())
        while (true) LockSupport.park()
    }

    /** Opens the window of the only report a process ends with, or, not [reported], that of a start that fails with [text]; whether there is one. */
    internal fun show(activity: CrashActivity, error: Throwable?, file: File?, text: String?, reported: Boolean = true): Boolean {
        if (!WindowProcess.available()) return false // the names of all worlds and players take time
        if (WindowProcess.bound) {
            catchAll { (Rendering.current?.rendering ?: Client.active?.rendering)?.stopAudio() }
            catchAll { CLI.closeForCrash() }
        }
        val content = WindowContent.crash(activity, CrashActivity.memory(error), file?.absolutePath).copy(reported = reported)
        window = WindowProcess.open(content, if (file == null) text else null)
        return window != null
    }

    /** What [client] is doing now. */
    fun activity(client: Client? = Client.active): CrashActivity = CrashActivity.of(client, reload.number > 0 && !reload.finished)

    /**
     * Where the window can not outlive this process, waits until it is closed. The own window goes first, which only its thread can do.
     * The watchdogs stay on until the window is there: one that hangs while it opens must not keep the client.
     */
    private fun hold() {
        val window = window ?: return
        if (!WindowProcess.bound) return
        if (Rendering.currentContext != null) catchAll { Rendering.current?.window?.destroy() }
        if (!window.shown()) return window.end()
        held = true
        ProcessEnd.limit(0L)
        try {
            window.closed()
        } finally {
            armed = false
            held = false
            arm()
        }
    }

    /**
     * At the end of each frame of [context]: when another thread crashed, the own window goes, and the game is silent and draws nothing as long as the
     * one with the report is open. That thread may still close the session then.
     */
    fun rest(context: RenderContext) {
        val window = window ?: return
        if (!WindowProcess.bound) return
        catchAll { hide(context.window) }
        if (!window.open) return
        catchAll { context.rendering.audioPlayer?.stopAll() }
        val stopped = CompletableFuture<Unit>()
        val state = context::state.apply { isAccessible = true }
        val observer = state.observe(stopped, instant = true) { if (!it.active) stopped.complete(Unit) }
        try {
            window.closed(until = stopped)
        } finally {
            state.removeObserver(observer)
        }
    }

    /** Not destroyed: its graphics are released at the exit. */
    private fun hide(window: Window) {
        if (!window.visible) return
        window.cursorMode = CursorModes.NORMAL
        window.visible = false
        window.pollEvents() // sends it, which nothing else does while the game rests
    }

    private fun stop(client: Client?) {
        catchAll { client?.rendering?.audioPlayer?.stopAll() }
        catchAll { client?.session?.let { SingleplayerSessions.manager(it)?.stop() } }
        catchAll { client?.session?.terminate() }
    }

    /** A failure while starting up, in the stage [stage]. */
    fun startup(stage: String, error: Throwable): Nothing = closing(-1, CrashActivity.STARTING, stage, error) { startupReport(stage, error) }

    /** Warns when window creation failed, before a process that starts exits without a report; what the terminal has of it, null for any other [error]. */
    internal fun warnWindowFailure(error: Throwable): String? {
        val window = WindowCreationException.find(error) ?: return null
        catchAll { Log.log(LogMessageType.RENDERING, LogLevels.WARN) { window.message } }
        return listOfNotNull(window.reason, window.message).joinToString("\n")
    }

    /**
     * Ends a start that fails for a reason that is no crash. The window tells it in one sentence, with the [text] of the terminal in its details; that is
     * a report where it is [reported].
     */
    fun refuse(reason: CrashActivity, code: Int, text: String, file: File? = null, reported: Boolean = false): Nothing {
        this.code = code
        release()
        catchAll { show(reason, null, file, if (reported) text else ReportPrivacy.hide(text), reported) }
        catchAll { hold() }
        exitProcess(code)
    }

    /** A native library or one of its folders failed at startup. */
    fun natives(error: Throwable): Nothing {
        closing(NativeLibraries.EXIT, CrashActivity.LIBRARY, NativeLibraries.TITLE, error) { startupReport(NativeLibraries.TITLE, error) }
    }

    /** Closing down after the main loop failed: with crash handling on, the client ends with the game shutdown report. */
    fun shutdown(error: Throwable) {
        if (enabled) closing(-6, CrashActivity.CLOSING, SHUTDOWN, error) { shutdownReport(error) }
    }

    fun shutdownReport(error: Throwable) = closingDetails(CrashReport.of(error, SHUTDOWN))

    /** The host and client entries of the startup and shutdown reports, written once when the report is made; there is no client object, options or language manager yet. */
    private fun closingDetails(report: CrashReport): CrashReport {
        catchAll {
            host(report)
            clientDetails(report.system, null, null, optionsLoaded = false)
        }
        return report
    }

    private fun closing(code: Int, activity: CrashActivity, title: String, error: Throwable, make: () -> CrashReport): Nothing {
        release()
        arm()
        if (watchdog == null) catchAll { limit() } // so early that nothing is prepared
        begin(make)
        val report = catchAll { make() } ?: CrashReport(title, error)
        val text = text(report)
        val file = catchAll { print(report, text, null, trace = error) }
        catchAll { show(activity, error, file, text) }
        exit(if (file != null) code else -2)
    }

    fun startupReport(stage: String, error: Throwable): CrashReport {
        val report = CrashReport.of(error, stage)
        report.section("Initialization", 1)["Modules"] = ""
        return closingDetails(report)
    }

    /** A pack reload failed and no pack can be dropped to recover: the client crashes with the failure's message as title. */
    fun reloadFailed(error: Throwable) {
        val report = CrashReport(error.message.toString(), error)
        if (!enabled) throw ReportedException(report)
        crash(report)
    }

    fun exit(code: Int): Nothing {
        this.code = code
        arm()
        catchAll { hold() }
        end(code)
    }

    private fun end(code: Int): Nothing {
        if (!ShutdownManager.shuttingDown) catchAll { ShutdownManager.shutdown("crash", ShutdownReason("crash", code)) }
        catchAll { exitProcess(code) }
        Runtime.getRuntime().halt(code)
        exitProcess(code)
    }
}
