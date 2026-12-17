/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui

import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.client.ShutdownWatchdog
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.ReportedException
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.math.simple.DoubleMath.rounded10
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.profiler.stack.StackedProfiler
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import de.bixilon.kutil.profiler.stack.StackedSegment
import de.bixilon.kutil.time.TimeUtil.sleep
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.frame.FrameLimiter
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.profiling.SlowFrames
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.window.EventPolling
import org.libreblock.gui.rendering.system.window.WindowTitle
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.versions.Versions
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.MonotonicClock
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.FileOutputStream
import kotlin.time.Duration.Companion.milliseconds

class RenderLoop(
    private val context: RenderContext,
    private val exitOnSessionEnd: Boolean = context.session != null,
) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val limiter = FrameLimiter()
    private var titleSession: PlaySession? = null
    private var baseTitle: String? = null
    private var titleModified = false
    private var titlePublished = false
    private var recovering = false
    private val slowFrames = SlowFrames()

    init {
        context.events.listen<WindowCloseEvent> {
            context.state = RenderingStates.QUITTING
            ShutdownWatchdog.closeRequested()
        }
    }

    /** Effective framerate limit of ui/options-video, snapshotted before rendering (other/client-lifecycle-telemetry, rule 12). */
    private fun limit(): Int {
        if (!GameOptionsManager.enabled) return OptionsSpec.UNLIMITED_FPS
        val options = GameOptionsManager.options
        val screen = context.renderer[GUIRenderer]?.gui?.elementOrder?.isNotEmpty() == true || context.loadingOverlay != null
        val idle = context.input.activity.idle()
        return OptionsSpec.framerateLimit(options.maxFps.value, options.inactivityFpsLimit.value == GameOptions.AFK, context.window.iconified, idle, context.session != null, screen)
    }

    private fun updateTitle() {
        val session = context.session
        val modified = context.environmentOrNull?.profiles?.session?.fakeBrand != true
        val manager = session?.let { SingleplayerSessions.manager(it) }
        val published = manager?.published == true
        if (session !== titleSession || modified != titleModified || published != titlePublished || baseTitle == null) {
            titleSession = session
            titleModified = modified
            titlePublished = published
            val connection = session?.let { if (manager == null) WindowTitle.ConnectionType.OTHER else if (published) WindowTitle.ConnectionType.LAN else WindowTitle.ConnectionType.SINGLEPLAYER }
            baseTitle = WindowTitle.format(connection, WindowTitle.name(modified, AssetsVersionProperties.latest?.name ?: Versions.AUTOMATIC.name)) { session!!.language.formatPlain(minecraft(it)) }
        }
        var title = baseTitle!!
        if (RenderConstants.SHOW_FPS_IN_WINDOW_TITLE) title += " | FPS: ${context.renderStats.smoothAvgFPS.rounded10}"
        if (context.window.title != title) context.window.title = title
    }

    private fun loop() {
        if (context.state == RenderingStates.PAUSED) {
            context.window.title = "LibreBlock | Paused"
        }

        while (context.state == RenderingStates.PAUSED) {
            sleep(20.milliseconds)
            EventPolling.poll(context.window)
            context.queue.work()
        }

        val frameStart = System.nanoTime()
        ClientCrashes.phase = ClientCrashes.PRE_RENDER
        ClientCrashes.check(tasks = !recovering)
        context.debugShortcuts?.profilingFrameStart(frameStart)
        context.profiler = if (RenderingOptions.profileFrames || context.profilerPieActive || context.debugShortcuts?.capture != null) StackedProfiler() else null
        context.renderStats.startFrame()

        context.profiler("window poll events") { EventPolling.poll(context.window) }
        val nowMs = MonotonicClock.millis
        context.realtime.advanceReal(nowMs)
        if (!recovering && context.session?.ticker?.driving != true) {
            val ticks = TickTimer.GAME.run { frozen = false; advance(nowMs, TickTimer.BASE) }
            ClientCrashes.ticks += ticks
            context.rendering.audioPlayer?.let { audio -> repeat(minOf(ticks, TickTimer.MAX_TICKS)) { audio.clientTick(context.paused) } }
        }
        val reloaded = context.reloadDone
        context.reloadManager.tick(nowMs, if (reloaded) 1.0 else 0.0, context.realtime.realtimeDelta, done = reloaded)
        // Publish world light before render-state extraction (world/client-chunks 6.8, other/client-lifecycle-telemetry 12).
        context.session?.world?.lightTasks?.frame()
        val limit = limit().also { context.framerateLimit = it }

        context.profiler("begin") { context.window.begin() }

        context.profiler("framebuffer update") {
            context.framebuffer.update()
            context.framebuffer.clear()
            context.system.framebuffer = null
            context.system.clear(IntegratedBufferTypes.COLOR_BUFFER, IntegratedBufferTypes.DEPTH_BUFFER)
        }
        context.profiler("shaders") { context.system.shader.prepare(context.session == null) }


        context.profiler("input") { if (context.session != null) context.input.draw() }
        context.profiler("camera") { if (context.session != null) context.camera.draw() }
        context.profiler("glint") { context.glint.draw() }

        // The queue runs after the draw and can complete an attachment or start another join.
        val join = context.joinTimings
        val ready = join?.ready == true
        val drawStart = System.nanoTime()
        ClientCrashes.phase = ClientCrashes.RENDER
        context.profiler("draw") { render() }
        ClientCrashes.phase = ClientCrashes.POST_RENDER
        val drawNanos = System.nanoTime() - drawStart
        if (context.session != null) context.debugShortcuts?.profilingExtract()


        context.profiler("post draw") { context.renderer.forEach { it.postDraw() } }

        // handle opengl context tasks, but limit it per frame
        context.profiler("queue") { context.queue.workTimeLimited(RenderConstants.MAXIMUM_QUEUE_TIME_PER_FRAME) }
        context.profiler("thumbnail") { context.screenshotTaker.tickThumbnail(nowMs) }

        context.renderStats.endDraw()


        context.profiler("light") {
            if (context.session != null) {
                context.light.updateAsync() // TODO: do async
                context.light.update()
            }
        }

        context.profiler("animations") {
            context.textures.static.animator.draw()
        }

        context.profiler("end") { context.window.end() }
        pace(limit)

        if (RenderingOptions.glErrors) for (error in context.system.getErrors()) {
            context.session?.util?.sendDebugMessage(error.message)
        }

        updateTitle()
        context.updatePause()
        context.renderStats.endFrame()
        val gpuActive = context.debug.isEnabled(DebugEntries.GPU_UTILIZATION) || context.profilerPieActive || context.debugShortcuts?.profiling == true
        context.gpuUtilization.record(drawNanos, System.nanoTime() - frameStart, gpuActive)
        context.fpsCounter.onFrameEnd(MonotonicClock.nanos, MonotonicClock.millis)
        context.session?.debugSamples?.frameEnd(System.nanoTime())
        if (join != null && context.joinTimings === join && join.frame(System.nanoTime(), ready)) context.clearJoin(join)



        val segment = context.profiler?.let {
            context.profiler = null
            val segment = it.finish()
            if (context.profilerPieActive) context.profilerSnapshot = flattenProfiler(segment)
            if (RenderingOptions.profileFrames && slowFrames.add(segment, "frame at $nowMs ms")) {
                FileOutputStream("libreblock.perf").use { out -> out.write(slowFrames.perf().toByteArray()) }
            }
            segment
        }
        if (!context.profilerPieActive) context.profilerSnapshot = emptyMap()
        context.debugShortcuts?.profilingFrameEnd(System.nanoTime(), segment)
    }

    /** The render step of spec other/gaps-9 statement 1.7.1: ordinary exceptions become a `Render Frame` report. */
    private fun render() {
        try {
            context.renderer.draw()
        } catch (error: Exception) {
            throw ReportedException(ClientCrashes.renderFrame(error, context.framebuffer.post.effects?.applied?.map { it.id } ?: emptyList()))
        }
    }

    companion object {

        /** Whether [error] reaching the main loop starts the recovery: only the first out-of-memory error does. */
        fun recovers(error: Throwable, recovering: Boolean) = error is OutOfMemoryError && !recovering

        /** The reserve is released before the other steps, which run in this order (other/client-lifecycle-telemetry 8). */
        fun emergency(halt: () -> Unit, disconnect: () -> Unit, gc: () -> Unit, open: () -> Unit) {
            ClientCrashes.release()
            halt()
            disconnect()
            gc()
            open()
        }

        fun flattenProfiler(segment: StackedSegment): Map<String, Long> {
            val map = linkedMapOf<String, Long>()
            fun visit(node: StackedSegment, path: String) {
                map[path] = (map[path] ?: 0L) + node.duration.inWholeNanoseconds
                for (child in node.children) {
                    visit(child, path + HudSpec.PROFILER_SEPARATOR + child.name)
                }
            }
            visit(segment, "root")
            return map
        }
    }


    /** Frame pacer of ui/options-video, waiting with the overshoot-tracking limiter of other/client-lifecycle-telemetry (rule 24). */
    private fun pace(limit: Int) {
        if (limit < OptionsSpec.UNLIMITED_FPS) limiter.limit(limit)
    }

    fun startLoop() {
        Log.log(LogMessageType.RENDERING) { "Starting loop" }
        while (true) {
            if (context.state == RenderingStates.QUITTING || !context.state.active || (exitOnSessionEnd && context.session?.established == true)) {
                break
            }
            try {
                loop()
            } catch (error: Throwable) {
                fail(error)
            }
        }
    }

    /** The first out-of-memory error recovers (other/client-lifecycle-telemetry 8), any other error, or one raised by the recovery itself, crashes. */
    private fun fail(error: Throwable) {
        ClientCrashes.release()
        if (!recovers(error, recovering)) return crash(error)
        recovering = true
        try {
            recover(error)
        } catch (second: Throwable) {
            crash(second)
        }
    }

    /** Statement 1.1 of spec other/gaps-9: a reported error keeps its report, anything else is an `Unexpected error`. */
    private fun crash(error: Throwable) {
        if (!ClientCrashes.enabled) throw error
        ClientCrashes.crash(error)
    }

    /** The emergency steps of other/client-lifecycle-telemetry 8 in their order, then the out-of-memory screen (other/gaps-8 statement 1). */
    private fun recover(error: Throwable) {
        val client = context.rendering.client
        val session = client?.session ?: context.session
        val manager = session?.let { SingleplayerSessions.manager(it) }
        emergency(
            halt = { manager?.let { Thread({ it.stop() }, "singleplayer-save-quit").apply { isDaemon = true; start() } } },
            disconnect = {
                client?.leavePlay(title = false) ?: session?.terminate()
                if (context.session != null) catchAll { context.rendering.detachSession() }
                ClientCrashes.dropForwarded()
            },
            gc = System::gc,
            open = {
                if (context.font.failed) catchAll { context.reloadFonts() }
                context.renderer[GUIRenderer]?.gui?.open(OutOfMemoryScreen)
            },
        )
        Log.log(LogMessageType.RENDERING, LogLevels.FATAL) { error }
    }
}
