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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.profiler.stack.StackedSegment
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.client.Client
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReport
import org.libreblock.client.crash.CrashSystemDetails
import org.libreblock.client.crash.ReportedException
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.chat.message.internal.DebugChatMessage
import org.libreblock.data.registries.blocks.registry.codec.BlockStateDataCodec
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.input.key.DebugKeyBindings
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.profiling.ProfilingCapture
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.textures.TextureDump
import org.libreblock.input.controls.DebugActions
import org.libreblock.protocol.packets.c2s.play.block.BlockNbtC2SP
import org.libreblock.protocol.packets.c2s.play.entity.EntityNbtC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ChangeGameModeC2SP
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.system.SystemUtil
import oshi.SystemInfo
import oshi.hardware.CentralProcessor
import java.io.File
import java.nio.file.Path
import java.time.LocalDateTime
import kotlin.math.ceil

/** Times the debug crash hold and its countdown reports. */
class DebugCrashHold {
    private var start = 0L
    private var last = 0L
    private var reports = 0

    sealed interface Action {
        data object Warning : Action
        data class Countdown(val seconds: Long) : Action
        data object Crash : Action
    }

    /** Starts the hold unless it runs; true when it started now. */
    fun press(now: Long): Boolean {
        if (start > 0) return false
        start = now
        last = now
        reports = 0
        return true
    }

    fun release() {
        start = 0L
    }

    fun suppressing(now: Long) = start > 0 && now - start > 100

    fun tick(now: Long): Action? {
        if (start <= 0) return null
        val remaining = 10000 - (now - start)
        if (remaining < 0) return Action.Crash.also { release() }
        if (now - last < 1000) return null
        last = now
        if (++reports == 1) return Action.Warning
        return Action.Countdown(ceil(remaining.toFloat() / 1000.0f).toLong())
    }
}

/**
 * The F3 + C crash hold, with or without a world (ui/controls): every key event starts or cancels it before the event changes
 * any state, the client ticks report and fire it. [clock] gives milliseconds.
 */
class DebugCrash(private val input: InputManager, private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    val hold = DebugCrashHold()

    /** The hold runs for more than 100 ms, so every F3 combination is swallowed */
    fun suppressing() = hold.suppressing(clock())

    private fun key() = input.bindings.key(BindingsManager.DEBUG_CRASH)

    /** Updates the hold for the event, before the bindings see the key. */
    fun onKeyEvent(code: KeyCodes, change: KeyChangeTypes): Boolean {
        fun held(key: KeyCodes?) = key != null && key != KeyCodes.UNKNOWN && if (key == code) change != KeyChangeTypes.RELEASE else input.isKeyDown(key)
        val modifierDown = if (input.isDebugModifierKey(code)) change != KeyChangeTypes.RELEASE else input.isDebugModifierDown()
        if (!held(key()) || !modifierDown) {
            hold.release()
            return false
        }
        return hold.press(clock())
    }

    fun tick() {
        val key = key()
        if (key == null || !input.isDebugModifierDown() || !input.isKeyDown(key)) {
            hold.release()
            return
        }
        when (val action = hold.tick(clock())) {
            DebugCrashHold.Action.Warning -> feedback("debug.crash.message", KeyDisplayNames.of(input.context, BindingsManager.DEBUG_MODIFIER), KeyDisplayNames.of(input.context, key))
            is DebugCrashHold.Action.Countdown -> feedback("debug.crash.warning", action.seconds, warning = true)
            DebugCrashHold.Action.Crash -> {
                if (input.isKeyDown(ModifierKeys.CONTROL)) UnsafeUtil.hardCrash()
                val report = CrashReport(MANUAL_CRASH, Throwable(MANUAL_CRASH))
                report.section("Manual crash details")["Modules"] = ""
                if (ClientCrashes.enabled) ClientCrashes.store(report) else throw ReportedException(report)
            }
            null -> Unit
        }
    }

    /** Chat feedback; without a world there is no chat to post it to. */
    private fun feedback(key: String, vararg data: Any?, warning: Boolean = false) {
        val session = input.context.session ?: return
        with(DebugKeyBindings) { session.debugFeedback(key, warning, *data) }
    }

    companion object {
        const val MANUAL_CRASH = "Manually triggered debug crash"
    }
}

/** Handles the overlay toggle when it shares the debug modifier's key or has a key of its own. */
class DebugOverlayToggle(
    var modifierKey: KeyCodes? = KeyCodes.KEY_F3,
    var toggleKey: KeyCodes? = KeyCodes.KEY_F3,
) {
    private var chordFired = false

    fun markChord() {
        chordFired = true
    }

    fun clearChord() {
        chordFired = false
    }

    fun onKey(code: KeyCodes, pressed: Boolean): Boolean {
        val toggle = toggleKey ?: return false
        if (code != toggle) return false
        if (modifierKey == toggle) {
            if (pressed) {
                chordFired = false
                return false
            }
            val shouldToggle = !chordFired
            chordFired = false
            return shouldToggle
        }
        return pressed
    }
}

/**
 * Debug chords of spec ui/debug-overlay.
 *
 * [cpuTicks] reads the per logical CPU tick counters (in the order of [CentralProcessor.TickType]), [wall] the wall clock in ms;
 * both are parameters so the profiling capture's CPU samplers can be driven by known values.
 */
class DebugShortcuts(
    private val context: RenderContext,
    private val cpuTicks: () -> Array<LongArray> = { PROCESSOR.processorCpuLoadTicks },
    private val wall: () -> Long = System::currentTimeMillis,
) {
    @Volatile var capture: ProfilingCapture? = null
        private set
    val profiling get() = capture != null
    private var cpuBaseline: Array<LongArray>? = null
    private var cpuLoad = DoubleArray(0)
    private var cpuRead = 0L
    private var profilingSources: List<ProfilingSources.Source> = emptyList()
    private var profilingInWorld = false

    /** Registers the debug chords available with or without a world. */
    fun register() {
        chord("clear_chunk_cache", KeyCodes.KEY_A) {
            if (context.session != null) context.renderer[ChunkRenderer]?.let {
                it.world.biomes.clearTints()
                it.sections.requestReset()
            }
            feedback("debug.reload_chunks.message")
        }
        chord("debug_clear_chat", KeyCodes.KEY_D) { context.renderer[GUIRenderer]?.hud?.get(ChatElement)?.layout?.clear() }
        chord("debug_advanced_tooltips", KeyCodes.KEY_H) {
            ContainerGUIManager.advancedTooltips = !ContainerGUIManager.advancedTooltips
            feedback(if (ContainerGUIManager.advancedTooltips) "debug.advanced_tooltips.on" else "debug.advanced_tooltips.off")
        }
        chord("debug_inspect", KeyCodes.KEY_I) { inspect() }
        chord("debug_spectate", KeyCodes.KEY_N) {
            val session = context.session ?: return@chord
            val player = session.player
            if (player.permissionLevel < GameModeSwitcherScreen.GAME_MASTER) return@chord feedback("debug.creative_spectator.error")
            session.connection.send(ChangeGameModeC2SP(DebugActions.spectatorSwitch(player.localGamemode, player.previousGamemode)))
        }
        chord("debug_focus_pause", KeyCodes.KEY_P) {
            val controls = context.environment.profiles.controls
            controls.pauseOnLostFocus = !controls.pauseOnLostFocus
            context.environment.profiles.gui.hud.pauseOnLostFocus = controls.pauseOnLostFocus
            GameOptionsManager.save()
            feedback(if (controls.pauseOnLostFocus) "debug.pause_focus.on" else "debug.pause_focus.off")
        }
        chord("debug_dump_textures", KeyCodes.KEY_S) { dumpTextures() }
        chord("debug_reload_resources", KeyCodes.KEY_T) {
            feedback("debug.reload_resourcepacks.message")
            PackService.reload(manual = true)
        }
        chord(PROFILING.path, KeyCodes.KEY_L) { toggleProfiling() }
        chord("debug_version", KeyCodes.KEY_V) {
            val session = context.session ?: return@chord
            val version = session.version
            val line = "${RunConfiguration.APPLICATION_NAME} ${version.name} (protocol ${version.protocolId})"
            with(DebugKeyBindings) { session.debugVersion(listOf(line)) }
        }
        chord("debug_oit", KeyCodes.KEY_X) {
            val option = GameOptionsManager.options.improvedTransparency
            option.set(!option.value)
            GameOptionsManager.save()
            feedback(if (option.value) "debug.improvedTransparency.on" else "debug.improvedTransparency.off")
        }
    }

    fun registerPlay() {
        val session = context.requireSession()
        chord("debug_copy_location", KeyCodes.KEY_C, condition = { !blocked() }) {
            if (blocked()) return@chord
            val physics = session.player.physics
            val position = physics.position
            SystemUtil.api?.setClipboard(DebugFormat.copyLocation(session.world.name.toString(), position.x, position.y, position.z, physics.rotation.yaw, physics.rotation.pitch))
            feedback("debug.copy_location.message")
        }
        chord(GameModeSwitcherScreen.SWITCH.path, KeyCodes.KEY_F4, condition = { context.renderer[GUIRenderer]?.gui?.elementOrder?.isEmpty() == true }) {
            val renderer = context.renderer[GUIRenderer] ?: return@chord
            if (renderer.gui.elementOrder.isNotEmpty()) return@chord
            if (session.player.permissionLevel < GameModeSwitcherScreen.GAME_MASTER) return@chord feedback("debug.gamemodes.error")
            renderer.gui.push(GameModeSwitcherScreen(renderer))
        }
        chord("debug_capture_frustum", KeyCodes.KEY_U) {
            val frustum = context.camera.frustum
            if (context.input.isKeyDown(ModifierKeys.SHIFT)) frustum.clearCapture() else frustum.capture()
        }
        chord("debug_chunk_section_paths", KeyCodes.KEY_E) { context.debug.toggle(DebugEntries.CHUNK_SECTION_PATHS) }
        chord("debug_fog", KeyCodes.KEY_F) {
            val fog = context.environment.profiles.rendering.fog
            fog.enabled = !fog.enabled
        }
        chord("debug_smart_culling", KeyCodes.KEY_L, shift = true) {
            val performance = context.environment.profiles.rendering.performance
            performance.smartCulling = !performance.smartCulling
        }
        chord("debug_chunk_section_octree", KeyCodes.KEY_O) { context.debug.toggle(DebugEntries.CHUNK_SECTION_OCTREE) }
        chord("debug_chunk_section_visibility", KeyCodes.KEY_V, shift = true) { context.debug.toggle(DebugEntries.CHUNK_SECTION_VISIBILITY) }
        chord("debug_wireframe", KeyCodes.KEY_W) {
            val world = context.framebuffer.world
            world.polygonMode = if (world.polygonMode == PolygonModes.LINE) PolygonModes.FILL else PolygonModes.LINE
        }
    }

    private fun inspect() {
        val session = context.session ?: return
        if (blocked()) return
        val target = session.camera.target.target ?: return
        val shift = context.input.isKeyDown(ModifierKeys.SHIFT)
        val hasPermission = session.player.permissionLevel >= 2
        when (target) {
            is BlockTarget -> {
                val pos = target.blockPosition
                val id = target.state.block.identifier.toString()
                val props = BlockStateDataCodec.properties(target.state)
                if (hasPermission && !shift) {
                    val tx = session.debugSubscriber.registerTagQuery { nbt ->
                        val tag = (nbt as? Map<*, *>)?.let { DebugFormat.tagText(it) }
                        SystemUtil.api?.setClipboard(DebugFormat.setblockCommand(pos.x, pos.y, pos.z, id, props, tag))
                        with(DebugKeyBindings) { session.debugFeedback("debug.inspect.server.block") }
                    }
                    session.connection.send(BlockNbtC2SP(tx, pos))
                } else {
                    val tag = DebugFormat.clientBlockNbt(target.entity, hasPermission)
                    SystemUtil.api?.setClipboard(DebugFormat.setblockCommand(pos.x, pos.y, pos.z, id, props, tag))
                    feedback("debug.inspect.client.block")
                }
            }

            is EntityTarget -> {
                val entity = target.entity
                val id = entity.type.identifier.toString()
                val pos = entity.physics.position
                val entityId = entity.id
                if (hasPermission && !shift && entityId != null) {
                    val tx = session.debugSubscriber.registerTagQuery { nbt ->
                        @Suppress("UNCHECKED_CAST")
                        val stripped = (nbt as? Map<String, Any?>)?.let { DebugFormat.stripEntityNbt(it) }
                        val tag = stripped?.takeIf { it.isNotEmpty() }?.let { DebugFormat.tagText(it) }
                        SystemUtil.api?.setClipboard(DebugFormat.summonCommand(id, pos.x, pos.y, pos.z, tag))
                        with(DebugKeyBindings) { session.debugFeedback("debug.inspect.server.entity") }
                    }
                    session.connection.send(EntityNbtC2SP(tx, entityId))
                } else {
                    SystemUtil.api?.setClipboard(DebugFormat.summonCommand(id, pos.x, pos.y, pos.z))
                    feedback("debug.inspect.client.entity")
                }
            }
        }
    }

    /** Starts a profiling capture, or requests that the active capture stop at the end of the frame. */
    fun toggleProfiling() {
        capture?.let { it.stopRequested = true; return }
        val report = CrashReport("Profiling", Throwable())
        CrashSystemDetails.fill(report.system)
        ClientCrashes.clientDetails(report.system, Client.active)
        val system = report.system.entries.toList()
        val capture = ProfilingCapture(System.nanoTime(), { system }, if (GameOptionsManager.enabled) GameOptionsManager.options.profilingDump() else emptyList())
        profilingSources = ProfilingSources.snapshot()
        for (source in profilingSources) capture.register(source.column, source.category)
        for (sampler in listOf(ProfilingCapture.TICKTIME to ProfilingCapture.TICKING, HEAP to ProfilingCapture.JVM, "totalChunks" to ProfilingCapture.CHUNK_RENDERING, "renderedChunks" to ProfilingCapture.CHUNK_RENDERING, "lastViewDistance" to ProfilingCapture.CHUNK_RENDERING, "gpuUtilization" to ProfilingCapture.GPU)) capture.register(sampler.first, sampler.second)
        if (context.renderer[ChunkRenderer] != null) for (sampler in listOf("freeBufferCount", "compileQueueSize")) capture.register(sampler, ProfilingCapture.CHUNK_DISPATCHING)
        for (cpu in 0 until Runtime.getRuntime().availableProcessors()) capture.register("cpu#$cpu", ProfilingCapture.CPU)
        // The first CPU sample measures the load since this capture started, not since some older reading.
        cpuBaseline = cpuTicks()
        cpuLoad = DoubleArray(0)
        cpuRead = Long.MIN_VALUE
        profilingInWorld = context.session != null
        this.capture = capture
        feedback("debug.profiling.start", PROFILING_DURATION_MS / 1000, KeyDisplayNames.of(context, BindingsManager.DEBUG_MODIFIER), KeyDisplayNames.of(context, context.input.bindings.key(PROFILING) ?: KeyCodes.UNKNOWN))
    }

    /** Starts a frame, or cancels a capture started in a world once the level is gone. */
    fun profilingFrameStart(now: Long) {
        val capture = capture ?: return
        if (profilingInWorld && context.session?.world?.loaded != true) {
            cancelProfiling()
            return
        }
        capture.startFrame(now)
    }

    fun cancelProfiling() {
        capture = null
        profilingSources = emptyList()
        profilingInWorld = false
    }

    /** The samplers read while the frame's render data is extracted. */
    fun profilingExtract() {
        val capture = capture ?: return
        val renderer = context.renderer[ChunkRenderer]
        if (context.session != null && renderer != null) {
            capture.sample("totalChunks", ProfilingCapture.CHUNK_RENDERING, renderer.loaded.sections.toDouble())
            capture.sample("renderedChunks", ProfilingCapture.CHUNK_RENDERING, renderer.meshes.meshes.maxOf { it.size }.toDouble())
            capture.sample("lastViewDistance", ProfilingCapture.CHUNK_RENDERING, renderer.world.view.viewDistance.toDouble())
            capture.sample("freeBufferCount", ProfilingCapture.CHUNK_DISPATCHING, renderer.sections.freeWorkers.toDouble())
            capture.sample("compileQueueSize", ProfilingCapture.CHUNK_DISPATCHING, renderer.sections.queue.size.toDouble())
        }
        capture.sample("gpuUtilization", ProfilingCapture.GPU, context.gpuUtilization.value)
    }

    /**
     * A CPU whose ticks did not advance since its baseline (two readings within one OS tick) keeps its previous load and its baseline,
     * so the next read measures the longer interval; a CPU never measured yet has no load and takes no sample, so a capture never shows
     * a 0 % load that only means "too short to measure". The reads still follow the first sample and the 501 ms rule.
     */
    private fun readCpuLoad(wall: Long) {
        val ticks = cpuTicks()
        val baseline = Array(ticks.size) { cpuBaseline?.getOrNull(it) ?: ticks[it] }
        val load = DoubleArray(ticks.size) { cpuLoad.getOrElse(it) { Double.NaN } }
        for (cpu in ticks.indices) {
            load[cpu] = cpuLoad(baseline[cpu], ticks[cpu]) ?: continue
            baseline[cpu] = ticks[cpu]
        }
        cpuBaseline = baseline
        cpuLoad = load
        cpuRead = wall
    }

    /** The end samplers, then the stop of a finished capture. */
    fun profilingFrameEnd(now: Long, segment: StackedSegment?) {
        val capture = capture ?: return
        val wall = wall()
        if (capture.frame >= 1 && (cpuRead == Long.MIN_VALUE || wall - cpuRead > CPU_REREAD_MS)) readCpuLoad(wall)
        for ((index, load) in cpuLoad.withIndex()) {
            capture.register("cpu#$index", ProfilingCapture.CPU)
            if (!load.isNaN()) capture.sample("cpu#$index", ProfilingCapture.CPU, load)
        }
        val runtime = Runtime.getRuntime()
        capture.sample(HEAP, ProfilingCapture.JVM, ((runtime.totalMemory() - runtime.freeMemory()) / 1048576.0f).toDouble())
        for (source in profilingSources) source.sample()?.let { capture.sample(source.column, source.category, it.toDouble()) }
        if (!capture.endFrame(now, segment)) return
        cancelProfiling()
        stopProfiling(capture, now)
    }

    /** Queues the stop feedback and saves the capture archive on an IO worker. */
    private fun stopProfiling(capture: ProfilingCapture, now: Long) {
        val session = context.session
        val nanos = now - capture.start
        context.queue += { if (context.session === session) feedback("commands.debug.stopped", *ProfilingCapture.stopped(nanos, capture.frame)) }
        val manager = session?.let(SingleplayerSessions::manager)
        val level = ProfilingCapture.level(manager?.worldName, session?.server?.name)
        val time = LocalDateTime.now()
        DefaultIOPool += ThreadPoolRunnable(forcePool = true) {
            try {
                val archive = ProfilingCapture.write(Path.of(ProfilingCapture.FOLDER), { exists -> ProfilingCapture.archiveName(time, level, ProfilingCapture.VERSION, exists) }, capture.entries(nanos))
                val shown = Path.of(ProfilingCapture.FOLDER, archive.name).toString()
                context.queue += {
                    if (context.session === session) feedback("debug.profiling.stop", TextComponent(shown).underline().clickEvent(OpenFileClickEvent(archive.parentFile.absolutePath)))
                }
            } catch (error: ProfilingCapture.ArchiveFailure) {
                if (manager == null) profilingFailed(error.cause ?: error)
            } catch (error: Exception) {
                profilingFailed(error)
            }
        }
    }

    private fun profilingFailed(error: Throwable) {
        if (ClientCrashes.enabled) ClientCrashes.relayWorker(Thread.currentThread(), error) else message("Failed to save profiling archive: $error")
    }

    /** The F3 + S dump of the atlases, their sprite lists and the glyph and palette sheets. */
    private fun dumpTextures() {
        val home = RunConfiguration.home.toFile()
        val dir = File(home, TextureDump.FOLDER)
        val created = dir.mkdirs() || dir.isDirectory
        feedback("debug.dump_dynamic_textures", TextComponent(home.toPath().relativize(dir.toPath()).toString()).underline().clickEvent(OpenFileClickEvent(dir.absolutePath)))
        // no folder, no image: the sheets are not even read
        val sheets = if (!created) emptyMap() else TextureDump.glyphSheets(context.font.sheets(), context.textures.font) + (context.renderer[EntitiesRenderer]?.trims?.sheets() ?: emptyMap())
        TextureDump.dump(context.textures.atlases, sheets, dir, created)
    }

    private fun blocked() = context.reducedDebugInfo

    private fun chord(name: String, key: KeyCodes, ignoreConsumer: Boolean = false, condition: (() -> Boolean)? = null, shift: Boolean = false, action: () -> Unit) {
        val modifiers = if (shift) setOf(KeyCodes.KEY_F3, KeyCodes.KEY_LEFT_SHIFT) else setOf(KeyCodes.KEY_F3)
        context.input.bindings.register(libreblock(name), KeyBinding(KeyActions.MODIFIER to modifiers, KeyActions.PRESS to setOf(key), ignoreConsumer = ignoreConsumer), debugAction = condition) {
            if (context.input.debugCrash.suppressing()) return@register
            action()
        }
    }

    private fun feedback(key: String, vararg data: Any?, warning: Boolean = false) {
        val session = context.session ?: return
        with(DebugKeyBindings) { session.debugFeedback(key, warning, *data) }
    }

    private fun message(text: Any, warning: Boolean = false) {
        val session = context.session ?: return
        session.chat.client(DebugChatMessage(ChatComponent.of(text, translator = session.languageView), warning))
    }

    private companion object {
        const val PROFILING_DURATION_MS = 10_000L
        const val HEAP = "heap MiB"
        const val CPU_REREAD_MS = 501L
        val PROFILING = libreblock("debug_profiling")
        val PROCESSOR: CentralProcessor by lazy { SystemInfo().hardware.processor }

        val IDLE_TICKS = CentralProcessor.TickType.IDLE.index
        val IOWAIT_TICKS = CentralProcessor.TickType.IOWAIT.index

        /** Load of one CPU in percent between two tick readings: the share of non idle ticks (idle and IO wait count as idle); null when its ticks did not advance. */
        fun cpuLoad(before: LongArray, after: LongArray): Double? {
            val delta = LongArray(after.size) { after[it] - before.getOrElse(it) { 0L } }
            val total = delta.sum()
            val idle = delta[IDLE_TICKS] + delta[IOWAIT_TICKS]
            return if (total <= 0L || idle < 0L) null else (total - idle) * 100.0 / total
        }
    }
}
