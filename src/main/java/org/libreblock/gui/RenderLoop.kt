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
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.math.simple.DoubleMath.rounded10
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.profiler.stack.StackedProfiler
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import de.bixilon.kutil.profiler.stack.StackedSegment
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.frame.FrameLimiter
import org.libreblock.gui.rendering.frame.SwapPacer
import org.libreblock.gui.rendering.system.base.driver.DriverHacks
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.GUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldMessageScreen
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.input.key.DefaultKeyBindings
import org.libreblock.gui.rendering.profiling.SlowFrames
import org.libreblock.gui.rendering.profiling.SlowFramesFile
import org.libreblock.gui.rendering.system.base.query.QueryStates
import org.libreblock.gui.rendering.system.base.query.QueryTypes
import org.libreblock.gui.rendering.system.base.query.RenderQuery
import org.libreblock.gui.rendering.system.base.texture.skin.ExpiringCache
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds

class RenderLoop(
    private val context: RenderContext,
    private val exitOnSessionEnd: Boolean = context.session != null,
) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val limiter = FrameLimiter()
    private val pacer = SwapPacer { context.system.awaitSwap() }
    private var titleKey: TitleKey? = null
    private var baseTitle: String? = null
    private var recovering = false
    private var nextExpire = 0L
    private val slowFrames by lazy { SlowFrames().also { ignoreAll { ShutdownManager += { writeSlowFrames(end = true) } } } } // the process can end before the loop does, and takes no hook once it does
    private val slowFramesFile = SlowFramesFile()
    private val gpuQueries = ArrayList<RenderQuery>()
    private val gpuQueryPending = ArrayDeque<RenderQuery>()
    private var gpuQueryActive: RenderQuery? = null
    private var gpuCpuNanos = 0L

    private fun obtainGpuQuery(): RenderQuery? {
        for (query in gpuQueries) {
            if (query.state == QueryStates.INITIALIZED && query !== gpuQueryActive && query !in gpuQueryPending) return query
        }
        if (gpuQueries.size >= 3) return null
        val query = context.system.createQuery(QueryTypes.TIME)
        query.init()
        gpuQueries += query
        return query
    }

    fun destroyGpuQueries() {
        for (query in gpuQueries) {
            if (query.state == QueryStates.RECORDING) query.end()
            if (query.state == QueryStates.INITIALIZED) query.destroy()
        }
        gpuQueries.clear()
        gpuQueryPending.clear()
        gpuQueryActive = null
    }

    init {
        context.events.listen<WindowCloseEvent> {
            if (context.state.active) {
                context.state = RenderingStates.QUITTING
                ShutdownWatchdog.closeRequested()
            }
        }
    }

    /** Effective framerate limit of ui/options-video, snapshotted before rendering (other/client-lifecycle-telemetry). */
    private fun limit(): Int {
        val minimized = context.window.iconified
        if (!GameOptionsManager.enabled) {
            context.heavyThrottled = minimized
            return if (minimized) OptionsSpec.IDLE_FPS else OptionsSpec.UNLIMITED_FPS
        }
        val options = GameOptionsManager.options
        val screen = context.renderer[GUIRenderer]?.gui?.elementOrder?.isNotEmpty() == true || context.overlayActive
        val idle = context.input.activity.idle()
        val afk = options.inactivityFpsLimit.value == GameOptions.AFK
        context.heavyThrottled = OptionsSpec.heavyThrottled(afk, minimized, idle)
        return OptionsSpec.framerateLimit(options.maxFps.value, afk, minimized, idle, context.session?.world?.loaded == true, screen)
    }

    private fun updateTitle() {
        val session = context.session
        val modified = context.environmentOrNull?.profiles?.session?.fakeBrand != true
        val manager = session?.let { SingleplayerSessions.manager(it) }
        val connection = session?.let { WindowTitle.connection(manager != null, manager?.published == true, it.server) }
        val screen = context.renderer[GUIRenderer]?.gui?.elementOrder?.firstOrNull()
        val key = TitleKey(session, modified, connection, session?.language, screen)
        var title = baseTitle
        if (title == null || key != titleKey) {
            titleKey = key
            title = WindowTitle.format(connection, WindowTitle.name(modified, AssetsVersionProperties.latest?.name ?: Versions.AUTOMATIC.name)) { session!!.language.formatPlain(minecraft(it)) }
            baseTitle = title
        }
        if (RenderConstants.SHOW_FPS_IN_WINDOW_TITLE) title += " | FPS: ${context.renderStats.smoothAvgFPS.rounded10}"
        if (context.window.title != title) context.window.title = title
    }

    private fun loop() {
        val frameStart = System.nanoTime()
        context.advancingGameTime = !recovering
        ClientCrashes.phase = ClientCrashes.PRE_RENDER
        ClientCrashes.check(tasks = !recovering)
        context.debugShortcuts?.profilingFrameStart(frameStart)
        context.heavyThrottled = context.window.iconified || (GameOptionsManager.enabled &&
            OptionsSpec.heavyThrottled(GameOptionsManager.options.inactivityFpsLimit.value == GameOptions.AFK, false, context.input.activity.idle()))
        context.rendering.client?.followActivity(context.input.activity.idle().milliseconds)
        val continuousProfiler = context.profilerPieActive && !context.heavyThrottled
        context.profiler = if (RenderingOptions.profileFrames || continuousProfiler || context.debugShortcuts?.capture != null) StackedProfiler() else null
        context.renderStats.startFrame()

        context.profiler("window poll events") { EventPolling.poll(context.window) }
        if (!context.state.active) {
            context.profiler = null
            return
        }
        val nowMs = MonotonicClock.millis
        context.realtime.advanceReal(nowMs)
        val reloaded = context.reloadDone
        context.reloadManager.tick(nowMs, if (reloaded) 1.0 else 0.0, context.realtime.realtimeDelta, done = reloaded)
        // Every task queued before the frame runs, without a time budget; tasks they queue wait for the next frame.
        // The queue and the ticks can complete an attachment or start another join.
        val join = context.joinTimings
        val ready = join?.ready == true
        if (!recovering) context.profiler("queue") { context.queue.work(context.queue.size) }
        if (!recovering) context.profiler("tick") { tickGame(nowMs) }
        expireCaches(nowMs)
        DefaultKeyBindings.applyFullscreen(context)
        val limit = limit().also { context.framerateLimit = it }

        val present = !context.window.iconified
        if (present) context.profiler("begin") { context.window.begin() }

        val gpuActive = context.debug.isEnabled(DebugEntries.GPU_UTILIZATION) || (context.profilerPieActive && !context.heavyThrottled) || context.debugShortcuts?.profiling == true
        context.gpuUtilization.startFrame(gpuActive)
        if (gpuActive) {
            while (gpuQueryPending.isNotEmpty() && gpuQueryPending.first().isReady) {
                val query = gpuQueryPending.removeFirst()
                query.collect()
                context.gpuUtilization.sample(query.result.toLong())
            }
            if (gpuQueryActive == null) {
                val query = obtainGpuQuery()
                query?.begin()
                gpuQueryActive = query
            }
        }

        context.profiler("framebuffer update") {
            context.framebuffer.update()
            context.framebuffer.clear()
        }
        context.profiler("shaders") { context.system.shader.prepare(context.session == null) }
        context.profiler("pack shaders") { context.packShaders.frame() }
        context.profiler("buffers") { context.system.prepareFrame() }

        val renderStart = System.nanoTime()
        ClientCrashes.phase = ClientCrashes.RENDER
        context.profiler("input") { context.input.draw() }
        context.profiler("camera") {
            if (context.session != null) {
                context.camera.draw()
                context.rendering.audioPlayer?.draw(context.camera)
            }
        }
        context.profiler("light") {
            if (context.session != null) {
                context.light.updateAsync() // TODO: do async
                context.light.update()
            }
        }
        context.profiler("glint") { context.glint.draw() }

        context.profiler("readbacks") { context.screenshotTaker.poll() }
        context.profiler("thumbnail") { context.screenshotTaker.tickThumbnail(nowMs) }
        context.profiler("draw") { render() }
        ClientCrashes.phase = ClientCrashes.POST_RENDER


        context.profiler("post draw") { context.renderer.forEach { it.postDraw() } }

        context.renderStats.endDraw()


        if (present) {
            context.profiler("end") {
                context.framebuffer.present()
                context.window.end()
                if (context.window.swapInterval != 0 && DriverHacks.SPINS_AFTER_SWAP in context.system.vendor.hacks) pacer.swapped() else pacer.reset()
            }
        } else {
            context.system.flush()
        }
        context.system.frameDebugMessages(renderStart)
        val renderNanos = System.nanoTime() - renderStart
        val ranGpuQuery = gpuQueryActive != null
        gpuQueryActive?.let {
            it.end()
            gpuQueryPending += it
            gpuQueryActive = null
            gpuCpuNanos = renderNanos
        }
        if (paced(limit, context.applyingReload)) limiter.limit(limit)

        if (RenderingOptions.glErrors) for (error in context.system.getErrors()) {
            context.session?.util?.sendDebugMessage(error.message)
        }

        updateTitle()
        context.updatePause()
        updateFrozen()
        context.renderStats.endFrame()
        if (!recovering) context.runAfterFrame()
        context.gpuUtilization.endFrame(gpuCpuNanos, ranGpuQuery)
        context.fpsCounter.onFrameEnd(MonotonicClock.nanos, MonotonicClock.millis)
        context.debugSamples.frameEnd(System.nanoTime())
        if (join != null && context.joinTimings === join && join.frame(System.nanoTime(), ready)) context.clearJoin(join)



        val segment = context.profiler?.let {
            context.profiler = null
            val segment = it.finish()
            if (context.profilerPieActive && !context.heavyThrottled) context.profilerSnapshot = flattenProfiler(segment)
            if (RenderingOptions.profileFrames) {
                slowFrames.add(segment, "frame at $nowMs ms, gc ${slowFrames.collected()} ms")
                writeSlowFrames()
            }
            segment
        }
        if (!context.profilerPieActive || context.heavyThrottled) context.profilerSnapshot = emptyMap()
        context.debugShortcuts?.profilingFrameEnd(System.nanoTime(), segment)
    }

    private fun writeSlowFrames(end: Boolean = false) {
        val frames = slowFrames.changed(System.nanoTime().nanoseconds, end) ?: return
        if (end) return slowFramesFile.write(frames, true)
        DefaultIOPool += ThreadPoolRunnable(forcePool = true) { slowFramesFile.write(frames, false) }
    }

    /** Advances the game timer and runs the due client ticks, stepping animated atlases before them (world/time-weather-sync). */
    private fun tickGame(nowMs: Long) {
        context.input.sample()
        val animator = context.textures.static.animator
        val ticker = context.session?.ticker?.takeIf { it.driving }
        if (ticker != null) {
            ticker.frame(nowMs) { ticks ->
                animator.tick(ticks)
                repeat(minOf(ticks, TickTimer.MAX_TICKS)) { context.input.debugCrash.tick() }
            }
            return
        }
        val ticks = TickTimer.GAME.advance(nowMs, TickTimer.BASE)
        animator.tick(ticks)
        repeat(minOf(ticks, TickTimer.MAX_TICKS)) { context.input.debugCrash.tick() }
        ClientCrashes.ticks += ticks
        if (context.preparing?.ticker?.driving == true) return // the session being attached already ticks the audio player
        context.rendering.audioPlayer?.let { audio -> repeat(minOf(ticks, TickTimer.MAX_TICKS)) { audio.clientTick(context.paused) } }
    }

    /** Every few seconds: what nobody asked for in a while, such as skins, goes although nobody asks for another one */
    private fun expireCaches(nowMs: Long) {
        if (nowMs < nextExpire) return
        nextExpire = nowMs + EXPIRE_INTERVAL
        ExpiringCache.expireAll()
        context.mapDrawer?.expire()
    }

    private fun updateFrozen() {
        val world = context.session?.world
        TickTimer.GAME.frozen = world != null && world.loaded && !world.runsNormally
    }

    /** The render step of spec other/gaps-9: ordinary exceptions become a `Render Frame` report. */
    private fun render() {
        try {
            context.renderer.draw()
        } catch (error: Exception) {
            throw ReportedException(ClientCrashes.renderFrame(error, context.framebuffer.post.effects?.requested ?: emptyList()))
        }
    }

    /** Everything the window title depends on; the screen is compared by identity so a screen change refreshes it. */
    private class TitleKey(val session: PlaySession?, val modified: Boolean, val connection: WindowTitle.ConnectionType?, val language: Translator?, val screen: GUIElement?) {
        override fun equals(other: Any?) = other is TitleKey && other.session === session && other.modified == modified && other.connection == connection && other.language === language && other.screen === screen
        override fun hashCode() = System.identityHashCode(session)
    }

    companion object {
        private const val EXPIRE_INTERVAL = 5000L

        /** Whether a frame waits for its time (ui/options-video, with the overshoot-tracking limiter of other/client-lifecycle-telemetry); while a reload is [applying] every frame does a part of it, which the few of a minimised or idle window would drag out */
        fun paced(limit: Int, applying: Boolean) = limit < OptionsSpec.UNLIMITED_FPS && !(applying && limit <= OptionsSpec.IDLE_FPS)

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

        /** One turn of the loop; the client may have crashed on another thread meanwhile. */
        internal inline fun frame(context: RenderContext, draw: () -> Unit, fail: (Throwable) -> Unit) {
            try {
                draw()
            } catch (error: Throwable) {
                fail(error)
            }
            ClientCrashes.rest(context)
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


    fun startLoop() {
        Log.log(LogMessageType.RENDERING) { "Starting loop" }
        while (true) {
            if (context.state == RenderingStates.QUITTING || !context.state.active || (exitOnSessionEnd && context.session?.established == true)) {
                break
            }
            frame(context, ::loop, ::fail)
        }
    }

    /** The first out-of-memory error recovers (other/client-lifecycle-telemetry 8), any other error, or one raised by the recovery itself, crashes. */
    private fun fail(error: Throwable) {
        ClientCrashes.release()
        if (ShutdownManager.shuttingDown) {
            // The process already ends and waits for this loop: a crash would wait for that end in turn.
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "The last frame failed: ${error.stackTraceToString().trimEnd()}" }
            context.state = RenderingStates.QUITTING
            return
        }
        if (!recovers(error, recovering)) return crash(error)
        recovering = true
        try {
            recover(error)
        } catch (second: Throwable) {
            crash(second)
        }
    }

    /** Shows the saving screen for one frame while the session is left; an ordinary drawing error only skips the frame. */
    private fun showSaving() {
        val gui = context.renderer[GUIRenderer] ?: return
        gui.gui.open(WorldMessageScreen(gui, ScreenText.tr(context, PauseMenu.SAVING)))
        try {
            val present = !context.window.iconified
            if (present) context.window.begin()
            context.framebuffer.update()
            context.framebuffer.clear()
            context.renderer.draw()
            if (present) {
                context.framebuffer.present()
                context.window.end()
            } else {
                context.system.flush()
            }
        } catch (error: Exception) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { error }
        }
    }

    /** Statement 1.1 of spec other/gaps-9: a reported error keeps its report, anything else is an `Unexpected error`. */
    private fun crash(error: Throwable) {
        if (!ClientCrashes.enabled) throw error
        ClientCrashes.crash(error)
    }

    /** The emergency steps of other/client-lifecycle-telemetry in their order, then the out-of-memory screen (other/gaps-8). */
    private fun recover(error: Throwable) {
        val client = context.rendering.client
        val session = client?.session ?: context.session
        val manager = session?.let { SingleplayerSessions.manager(it) }
        emergency(
            halt = {
                catchAll { client?.preload?.stop() }
                catchAll { manager?.stop() }
            },
            disconnect = {
                client?.leavePlay(title = false) ?: session?.terminate()
                if (context.session != null) catchAll { context.rendering.detachSession() }
                ClientCrashes.dropForwarded()
                showSaving()
            },
            gc = System::gc,
            open = {
                if (context.font.failed) catchAll { context.reloadFonts() }
                context.renderer[GUIRenderer]?.let {
                    // queued tasks no longer run, so a reload in progress can not end its overlay
                    catchAll { it.hideReload() }
                    it.gui.open(OutOfMemoryScreen)
                }
            },
        )
        Log.log(LogMessageType.RENDERING, LogLevels.FATAL) { error }
    }
}
