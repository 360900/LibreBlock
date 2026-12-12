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

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.shutdown.ShutdownReason
import org.libreblock.client.Client
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.gui.rendering.system.opengl.GlDebugMessages
import org.libreblock.modding.loader.ModLoader
import org.libreblock.properties.LibreBlockProperties
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.Version
import java.io.File
import java.io.PrintStream
import java.lang.management.ManagementFactory
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CompletionException
import kotlin.system.exitProcess

/** Crash reports of the client, the stored crash and the crash sequence (spec other/gaps-9 Part 1). */
object ClientCrashes {
    val FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss")
    const val STARTUP = "Startup"
    const val PRE_RENDER = "Pre render"
    const val RENDER = "Render"
    const val POST_RENDER = "Post render"

    /** Only the real client crashes the process; elsewhere errors propagate as before. */
    @Volatile var enabled = false
    @Volatile var phase = STARTUP
    @Volatile var ticks = 0L
    @Volatile var created = System.currentTimeMillis()
    private val reload = ReloadRecord()
    private var stored: CrashReport? = null
    @Volatile private var crashing = false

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

    /** A crash of a worker thread, relayed to the main thread (statement 1.3). */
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
        if (current == null) stored = report else if (current.error !== report.error) current.error.addSuppressed(report.error)
    }

    /** A crash recorded by the client, filled at once and replacing any stored one (statement 1.4). */
    fun record(title: String, error: Throwable) {
        val report = CrashReport.of(error, title)
        fill(report)
        synchronized(this) { stored = report }
    }

    /** Stores [report] as is, to be thrown at the main thread's next task run. */
    @Synchronized
    fun store(report: CrashReport) {
        stored = report
    }

    /** Statement 1.5: the stored crash, thrown on the main thread. */
    fun check() {
        val report = synchronized(this) { stored ?: return }
        throw ReportedException(report)
    }

    @Synchronized
    fun clear() {
        stored = null
    }

    private val TERMINAL = setOf("finish_configuration", "start_configuration")

    /** The `Incoming Packet` and `Connection` sections of statement 1.8.2. */
    fun packet(report: CrashReport, name: String, state: ProtocolStates?) {
        val packet = report.section("Incoming Packet", 1)
        packet["Type"] = "clientbound/${if (':' in name) name else "minecraft:$name"}"
        packet["Is Terminal"] = name.substringAfter(':') in TERMINAL
        packet["Is Skippable"] = false
        val connection = report.section("Connection", 1)
        connection["Protocol"] = state?.name?.lowercase()
        connection["Flow"] = "CLIENTBOUND"
    }

    /** A scheduled main-thread task (statement 1.2): ordinary exceptions are logged and dropped, fatal errors and reported out-of-memory or stack overflow pass. */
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

    /** Statement 1.1: a reported error keeps its report, anything else (a completion wrapper too) is an `Unexpected error`. */
    fun mainLoop(error: Throwable) = (error as? ReportedException)?.report ?: CrashReport("Unexpected error", error)

    /** Statement 1.7.1. */
    fun renderFrame(error: Throwable, postEffects: List<Any>): CrashReport {
        val report = CrashReport.of(error, "Render Frame")
        val section = report.section("Render Frame Details", 1)
        section["Modules"] = ""
        section["Post effects"] = "[${postEffects.joinToString(", ")}]"
        return report
    }

    /** Statement 1.7.2; [session] is null once the level is gone. */
    fun worldTick(error: Throwable, session: PlaySession?): CrashReport {
        val report = CrashReport.of(error, "Exception in world tick")
        affectedLevel(report, session)
        return report
    }

    fun clientTicks(ticks: Long) = String.format(Locale.ROOT, "%d ticks / %.3fs", ticks, ticks / 20.0)

    private fun seconds(seconds: Double) = String.format(Locale.ROOT, "%.3fs", seconds)

    /** Statement 5. */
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

    /** The entries of statement 4.3 for [session]'s level. */
    fun level(section: CrashReportSection, session: PlaySession) {
        val world = session.world
        section.detail("Players in level") {
            players(world.entities.snapshot().filterIsInstance<PlayerEntity>().map { player ->
                val position = player.physics.position
                val permission = if (player === session.player) session.player.permissionLevel else 0
                player(player.javaClass.simpleName, player.additional.name, world.entities.getId(player), position.x, position.y, position.z, player.listEntry()?.gamemode?.name, permission)
            })
        }
        section.detail("Chunk stats") { "${world.chunks.capacity}, ${world.chunks.chunks.size}" }
        section.detail("Level dimension") { world.name ?: world.dimension.effects }
        section.detail("Level time") { "${world.time.age} game time, ${world.time.clock} day time" }
        try {
            section.detail("Level spawn location") { session.player.compass?.position?.let { location(it.x, it.y, it.z, world.dimension.minY, world.dimension.maxY) } }
        } catch (error: Throwable) {
            section["Level Data Unobtainable"] = CrashReportSection.error(error)
        }
        section.detail("Server brand") { session.serverInfo.brand }
        section["Server type"] = if (SingleplayerSessions.manager(session) != null) "Integrated singleplayer server" else "Non-integrated multiplayer server"
        section.detail("Tracked entity count") { world.entities.size }
        section.detail("Client weather") { "Raining: ${world.raining}, thundering: ${world.thundering}" }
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

    /** The sections and system entries of statement 4, in fill order; a failure stops filling silently. */
    fun fill(report: CrashReport, client: Client? = Client.active) {
        try {
            uptime(report)
            report.section("Window", 1)["Error section"] = phase
            val session = client?.session?.takeIf { it.world.loaded }
            if (session != null) level(report.section("Affected level", 1), session)
            lastReload(report)
            CrashSystemDetails.fill(report.system)
            clientDetails(report.system, client)
        } catch (_: Throwable) {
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

    /** The client entries of statement 6.3; without [client] the conditional ones are left out. */
    fun clientDetails(section: CrashReportSection, client: Client?) {
        section.detail("Launched Version") { LibreBlockProperties.general.name }
        section.detail("Backend library") { "LWJGL version ${Version.getVersion()}" }
        val context = client?.context
        section.detail("Window size") { context?.window?.size?.let { "${it.x}x${it.y}" } ?: "<not initialized>" }
        section["Surface Info"] = "<no surface>"
        section.detail("SDL Platform") { context?.window?.platform ?: "unknown platform" }
        val system = context?.system
        if (system == null || !system.active) {
            section["Graphics Device"] = "<none>"
        } else {
            section["Graphics Device"] = system.gpuType
            section["Graphics Backend"] = "OpenGL"
            section["Graphics Vendor"] = system.vendorString
            section["Graphics Drivers"] = system.version
        }
        section["GL debug messages"] = if (system == null || !system.active) "<no renderer available>" else GlDebugMessages.active?.text() ?: "<debugging unavailable>"
        section.detail("Is Modded") { ModLoader.mods.mods.size.let { if (it > 0) "Definitely; $it mods loaded" else "Probably not. No mods loaded" } }
        section["Universe"] = if (client != null) "400921fb54442d18" else "404"
        section["Type"] = "Client"
        if (client != null && GameOptionsManager.enabled) {
            val options = GameOptionsManager.options
            section["Transparency"] = if (options.improvedTransparency.value) "shader" else "regular"
            section.detail("Render Distance") {
                val option = options.renderDistance.value
                renderDistance(OptionsSpec.effectiveRenderDistance(option, client.session?.world?.view?.serverViewDistance ?: 0), option)
            }
            section.detail("Narrator config") { context?.narrator?.mode?.name }
            section.detail("Narrator status") { context?.narrator?.active }
            section.detail("Resource Packs") {
                val incompatible = options.incompatibleResourcePacks.value.toSet()
                options.resourcePacks.value.joinToString(", ") { if (it in incompatible) "$it (incompatible)" else it }
            }
            section.detail("Sound Cache") { ((client.session?.world?.audio as? AudioPlayer)?.cacheStats() ?: (0 to 0L)).let { "${it.second} bytes in ${it.first} buffers" } }
            section.detail("Current Language") { options.lang.value }
        }
        section["Locale"] = Locale.getDefault()
        section["System encoding"] = System.getProperty("sun.jnu.encoding") ?: "<not set>"
        section["File encoding"] = System.getProperty("file.encoding") ?: "<not set>"
        section["CPU"] = CPU
    }

    private val CPU: String by lazy {
        try {
            "${Runtime.getRuntime().availableProcessors()}x ${oshi.SystemInfo().hardware.processor.processorIdentifier.name.replace(Regex("\\s+"), " ")}"
        } catch (_: Throwable) {
            "<unknown>"
        }
    }

    fun folder(home: File = RunConfiguration.home.toFile()) = File(home, "crash-reports")

    fun fileName(time: LocalDateTime) = "crash-${FILE_TIME.format(time)}-client.txt"

    /** Statement 7.1: saves [report] once, null on failure. */
    fun save(report: CrashReport, folder: File = folder(), time: LocalDateTime = LocalDateTime.now()): File? {
        report.file?.let { return it }
        return try {
            Files.createDirectories(folder.toPath())
            val file = File(folder, fileName(time))
            Files.writeString(file.toPath(), report.text(), StandardCharsets.UTF_8)
            report.file = file
            file
        } catch (error: Throwable) {
            null
        }
    }

    /** Statement 7: the report on standard output, saved, then the launcher marker; standard output is closed. */
    private fun print(report: CrashReport, out: PrintStream): File? {
        Log.log(LogMessageType.GENERAL, LogLevels.FATAL) { "Game crashed: ${report.title}" }
        out.println(report.text())
        val file = save(report)
        if (file != null) out.println("#@!@# Game crashed! Crash report saved to: #@!@# ${file.absolutePath}") else out.println("#@?@# Game crashed! Crash report could not be saved. #@?@#")
        out.flush()
        out.close()
        return file
    }

    /** The crash sequence of statement 7; ends the process. */
    fun crash(report: CrashReport, out: PrintStream = Log.SYSTEM_OUT_STREAM, client: Client? = Client.active, fill: Boolean = true): Nothing {
        if (crashing) throw ReportedException(report)
        crashing = true
        if (fill) fill(report, client)
        val file = print(report, out)
        ignoreAll { (client?.session?.world?.audio as? AudioPlayer)?.stopAll() }
        ignoreAll { client?.session?.let { SingleplayerSessions.manager(it)?.stop() } }
        ignoreAll { client?.session?.terminate() }
        exit(if (file != null) -1 else -2)
    }

    /** The startup failures of statement 8.4 and 8.5. */
    fun startup(stage: String, error: Throwable): Nothing {
        val report = startupReport(stage, error)
        CrashSystemDetails.fill(report.system)
        clientDetails(report.system, null)
        val file = print(report, Log.SYSTEM_OUT_STREAM)
        exit(if (file != null) -1 else -2)
    }

    fun startupReport(stage: String, error: Throwable): CrashReport {
        val report = CrashReport.of(error, stage)
        report.section("Initialization", 1)["Modules"] = ""
        return report
    }

    fun exit(code: Int): Nothing {
        if (!ShutdownManager.shuttingDown) ignoreAll { ShutdownManager.shutdown("crash", ShutdownReason("crash", code)) }
        exitProcess(code)
    }
}
