/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.ParentLatch
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.client.ShutdownWatchdog
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.text.KeybindContents
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.rendering.RenderLoader.commitPlay
import org.libreblock.gui.rendering.RenderLoader.loadBase
import org.libreblock.gui.rendering.RenderLoader.preparePlay
import org.libreblock.gui.rendering.RenderLoader.unloadPlay
import org.libreblock.gui.rendering.RenderUtil.unload
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.audio.PendingAudio
import org.libreblock.data.world.particle.PendingParticles
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.gui.rendering.system.window.WindowCreationException
import org.libreblock.gui.rendering.system.window.glfw.DisplayLoss
import org.libreblock.modding.event.listener.EventListener
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.util.Cleanup
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.Version
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class Rendering(
    var environment: RenderEnvironment,
    val client: Client? = null,
) {
    val context: RenderContext = RenderContext(this, environment)

    /** The client's sound; null without one, also after the sound engine failed to start (such as without the OpenAL library): the client then runs silent. */
    @Volatile
    var audioPlayer: AudioPlayer? = null

    var loop: RenderLoop? = null
        private set
    private val started = SimpleLatch(1)
    @Volatile private var failure: Throwable? = null
    @Volatile private var renderThread: Thread? = null
    @Volatile private var halting = false
    private val released = CountDownLatch(1)
    private var audioThread: Thread? = null
    private var playListeners: Set<EventListener> = emptySet()
    private var playBindings: Set<ResourceLocation> = emptySet()
    private var playShaders: Set<Shader> = emptySet()
    private val tasks = RenderTasks(context.queue)

    fun start(latch: AbstractLatch, render: Boolean = true, audio: Boolean = true) {
        Log.log(LogMessageType.RENDERING, LogLevels.INFO) { "Hello LWJGL ${Version.getVersion()}!" }
        val loading = ParentLatch(2, latch)
        if (audio) {
            audioPlayer = AudioPlayer(this)
            startAudioPlayerThread(loading)
        }
        if (render) startRenderWindowThread(loading)
        latch.dec()
    }

    private fun startAudioPlayerThread(latch: AbstractLatch) {
        val audioPlayer = this.audioPlayer
        if (audioPlayer == null || context.environment.profiles.audio.skipLoading) {
            latch.dec()
            return
        }
        val audioLatch = ParentLatch(1, latch)
        val thread = Thread({
            Thread.currentThread().priority = Thread.MAX_PRIORITY
            try {
                audioPlayer.init(audioLatch)
            } catch (error: Throwable) {
                Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Audio unavailable, playing without sound: $error" }
                ignoreAll { audioPlayer.exit() }
                // Nothing works the player's queue any more: dropping it keeps the per-frame listener updates from piling up there.
                if (this.audioPlayer === audioPlayer) this.audioPlayer = null
                audioLatch.minus(audioLatch.count)
                return@Thread
            } finally {
                latch.dec() // initial count
            }
            try {
                audioPlayer.startLoop()
            } catch (exception: Throwable) {
                exception.printStackTrace()
                if (ClientCrashes.enabled) ClientCrashes.record("Uncaught exception on thread: ${Thread.currentThread().name}", exception)
            } finally {
                ignoreAll { audioPlayer.exit() }
            }
        }, "Sound engine")
        audioThread = thread
        thread.start()
    }

    private fun stopAudio() {
        val audioPlayer = this.audioPlayer
        audioPlayer?.stop()
        audioThread?.join(1000)
        audioThread = null
        this.audioPlayer = null
    }

    private fun startRenderWindowThread(latch: AbstractLatch) {
        val thread = Thread({ startRenderWindow(latch) }, "Rendering#${context.session?.id ?: "title"}")
        renderThread = thread
        thread.start()
    }

    private fun startRenderWindow(latch: AbstractLatch) {
        try {
            if (Runtime.getRuntime().availableProcessors() > 4) {
                Thread.currentThread().priority = Thread.MAX_PRIORITY
            }
            contexts.set(context)
            current = context
            KeybindContents.resolver = { name -> OptionKeys.BINDINGS[name]?.let { KeyDisplayNames.of(context, it) } }
            context.loadBase(latch)
            latch.dec()
            val loop = RenderLoop(context)
            this.loop = loop
            context.state = RenderingStates.RUNNING
            if (halting) context.state = RenderingStates.QUITTING
            context.window.visible = true
            started.dec()
            loop.startLoop()
        } catch (exception: Throwable) {
            if (loop == null) failure = exception
            if (started.count > 0) {
                started.dec()
            }
            if (loop != null || WindowCreationException.find(exception) == null) exception.printStackTrace()
            try {
                context.events.fire(WindowCloseEvent(context, window = context.window))
            } catch (_: Throwable) {
            }
            context.session?.error = exception
        } finally {
            close(loop != null, ClientCrashes::shutdown, { ShutdownWatchdog.closed() }) {
                val closingClient = client?.takeIf { context.state == RenderingStates.QUITTING || it.state == ClientStates.QUITTING }
                step { tasks.stop() }
                context.state = RenderingStates.STOPPED
                closingClient?.prepareShutdown(this)
                val session = context.session
                step { if (session?.closed == false) session.terminate() }
                step { stopAudio() }
                Log.log(LogMessageType.RENDERING) { "Destroying render window..." }
                step { context.window.forceClose() }
                step { loop?.destroyGpuQueries() }
                step { context.unload() }
                step { context.screenshotTaker.cancel() }
                step { context.packShaders.unload() }
                step { context.framebuffer.unloadMain() }
                step { (context.font as FontManager?)?.close() }
                step { context.system.destroy() }
                step { context.window.destroy() }
                released.countDown()
                Log.log(LogMessageType.RENDERING) { "Render window destroyed!" }

                step { session?.events?.removeParent(context.events) }
                context.session = null
                step { session?.onDetached() }
                closingClient?.finishShutdown(this)

                loop = null
                contexts.remove()
                current = null
                // The window is already closed. A hosted server, also one that is starting or saving, gets its time to stop before the exit watchdog starts.
                if (ShutdownWatchdog.enabled) step { SingleplayerManager.exit() }
            }
        }
    }

    fun awaitStarted(): RenderLoop {
        started.await()
        return loop ?: throw failure ?: IllegalStateException("The render loop is not running")
    }

    fun stop() {
        if (context.state.active) context.state = RenderingStates.STOPPED
        val thread = renderThread ?: return stopAudio()
        if (thread === Thread.currentThread()) return
        thread.join(STOP_LIMIT)
        if (thread.isAlive) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "The render thread did not end within $STOP_LIMIT ms" }
    }

    /**
     * The process ends: ends the render loop and waits until the graphics context is gone, at most [limit] milliseconds.
     * The exit unloads the driver's libraries, which crashes a thread that still draws.
     */
    fun halt(limit: Long = HALT_LIMIT) {
        halting = true
        if (context.state.active) context.state = RenderingStates.QUITTING
        val thread = renderThread ?: return
        if (thread === Thread.currentThread() || !thread.isAlive) return
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(limit)
        while (thread.isAlive && System.nanoTime() < end) if (DisplayLoss.lost || released.await(HALT_POLL, TimeUnit.MILLISECONDS)) return
        if (thread.isAlive) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "The render loop did not end within $limit ms" }
    }

    /** [session] is going to be attached: until then its particles and sounds are held, not dropped */
    fun hold(session: PlaySession) {
        if (session.world.particle == null) session.world.particle = PendingParticles()
        if (audioPlayer != null && session.world.audio == null) session.world.audio = PendingAudio()
    }

    /**
     * Attaches [session]. The render thread only runs the steps that need the GL context, in short steps between its frames, so the loading screen keeps drawing; the calling thread and the workers prepare everything else.
     * The session is drawn (it becomes [RenderContext.session]) once all is prepared; once [cancelled] (checked before each step), the preparation is undone and it is not attached.
     * [prepared] runs on the calling thread before the session is drawn and can wait.
     * [onAttached] commits on the render thread; false undoes the attach before another frame.
     * Returns whether [session] was attached: not once cancelled, nor when its assets were already released.
     */
    fun attachSession(session: PlaySession, timings: JoinTimings? = context.joinTimings, onAttached: () -> Boolean = { true }, prepared: () -> Unit = {}, cancelled: () -> Boolean = { false }): Boolean {
        timings?.mark("attach requested")
        if (!session.claimAssets()) return false
        try {
            context.fence.begin()
        } catch (error: InterruptedException) {
            session.onDetached()
            throw error
        }
        try {
            return prepare(session, timings, onAttached, prepared, cancelled)
        } finally {
            context.fence.end()
        }
    }

    private fun prepare(session: PlaySession, timings: JoinTimings?, onAttached: () -> Boolean, prepared: () -> Unit, cancelled: () -> Boolean): Boolean {
        var baseShaders: Set<Shader> = emptySet()
        var registered = false

        fun rollback(error: Throwable) {
            val cleanup = Cleanup(error.takeUnless { it is Cancelled })
            cleanup.step {
                // fonts and GUI atlas of the menus, built here unless this is the render thread
                val ahead = registered && Thread.currentThread() !== context.thread
                val fonts = if (ahead) context.prepareFonts(environment.assets) else null
                // closed unless the undo uploaded it: it may not run, or the session was detached already
                fonts.use {
                    val atlas = if (ahead) context.renderer[GUIRenderer]?.prepareOther(environment.assets) else null
                    val undone = registered && runOnRenderThread {
                        if (context.preparing === session || context.session === session) undoAttach(session, baseShaders, fonts, atlas)
                    }
                    // The loop can stop while preparation is in progress; release the context and the session without GL work.
                    if (!undone) {
                        if (registered && (context.preparing === session || context.session === session)) abandonAttach(session)
                        else session.onDetached()
                    }
                }
            }
            cleanup.finish()
        }

        val step = { action: () -> Unit -> gl { if (cancelled()) throw Cancelled(); action() } }
        try {
            val fonts = context.joinStep(timings, "font key") { context.fontKey(session.assets) }
            gl {
                timings?.mark("attach started")
                context.joinStep(timings, "attach start") {
                    check(context.session == null && context.preparing == null) { "A session is already attached" }
                    playListeners = context.events.toSet()
                    playBindings = context.input.bindings.names()
                    baseShaders = context.system.shader.toSet()
                    context.preparing = session
                    registered = true
                    session.events.addParent(context.events)
                    context.environment = RenderEnvironment(
                        profiles = environment.profiles,
                        assets = session.assets,
                        account = session.account,
                    )
                    ScreenText.attach(session, environment.profiles.eros.general.language)
                    audioPlayer?.attach(session)
                    context.models.updateEnvironment()
                }
            }
            context.preparePlay(fonts, timings, step)
            timings?.mark("prepared")
            prepared()
        } catch (error: Throwable) {
            rollback(error)
            return false
        }

        // commitPlay publishes context.session. Undo a failure here, before a queued task or draw can see it.
        // The gl call itself is caught too: the loop can stop before it accepts the commit task.
        var failed = false
        try {
            gl {
                if (cancelled()) throw Cancelled() // nothing to see yet, so it is undone like the preparation
                try {
                    try {
                        context.joinStep(timings, "commit") { context.commitPlay() }
                    } finally {
                        // Record every shader the commit loaded, also when it throws after publishing the session.
                        playShaders = context.system.shader.toSet() - baseShaders - context.framebuffer.world.persistentShaders()
                    }
                    context.joinStep(timings, "block entities") { ignoreAll { BlockEntityRenderSystem.of(context).load() } }
                    context.system.shader.remember(context.system.shader.toSet() - baseShaders)
                    if (!onAttached()) throw Cancelled()
                    timings?.mark("attached")
                } catch (error: Throwable) {
                    failed = true
                    rollback(error)
                }
            }
        } catch (error: Throwable) {
            if (failed) throw error
            rollback(error)
            return false
        }
        return !failed
    }

    /** Best-effort teardown after the render loop stopped: no render task can run, but the prepared session must not stay attached. */
    private fun abandonAttach(session: PlaySession) {
        val cleanup = Cleanup()
        cleanup.step { session.events.removeParent(context.events) }
        cleanup.step { audioPlayer?.detach(session) }
        cleanup.step { removePlayListeners() }
        cleanup.step { context.renderer[GUIRenderer]?.dropNext() }
        if (context.preparing === session) context.preparing = null
        if (context.session === session) context.session = null
        playShaders = emptySet()
        context.environment = environment
        cleanup.step { context.models.updateEnvironment() }
        cleanup.step { session.onDetached() }
        cleanup.finish()
    }

    /** Undoes what the preparation did before it stopped, whatever step that was; every step runs, the first error is thrown with the later ones suppressed. */
    private fun undoAttach(session: PlaySession, baseShaders: Set<Shader>, fonts: RenderContext.PreparedFonts?, atlas: AtlasManager?) {
        if (context.preparing !== session && context.session !== session) return // already detached
        val cleanup = Cleanup()
        cleanup.step { session.events.removeParent(context.events) }
        cleanup.step { audioPlayer?.detach(session) }
        cleanup.step { context.unloadPlay() }
        cleanup.step { removePlayListeners() }
        cleanup.step { context.input.bindings.removeAllExcept(playBindings) }
        cleanup.step { context.input.unloadPlay() }
        cleanup.step { unloadShaders(context.system.shader.toSet() - baseShaders - context.framebuffer.world.persistentShaders()) }
        cleanup.step { context.system.shader.cancel() }
        playShaders = emptySet()
        context.session = null
        context.preparing = null
        context.environment = environment
        cleanup.step { context.models.updateEnvironment() }
        cleanup.step { context.renderer[GUIRenderer]?.syncAtlas(atlas) }
        cleanup.step { session.onDetached() }
        cleanup.step { if (fonts == null) context.reloadFonts() else context.reloadFonts(fonts) }
        cleanup.finish()
    }

    private class Cancelled : Exception(null, null, false, false)

    /** Nothing is left to prepare for once the render loop has ended. */
    private fun gl(action: () -> Unit) {
        if (!runOnRenderThread(action)) throw Cancelled()
    }

    fun detachSession(expected: PlaySession? = null) {
        if (tasks.isStopped) return
        val current = context.session
        // the fonts of the menus are built here, the render thread only uploads them
        val leaving = current != null && (expected == null || current === expected)
        val fonts = if (leaving) context.prepareFonts(environment.assets) else null
        if (leaving) ScreenText.prepareMenus(environment.assets, environment.profiles.eros.general.language)
        val atlas = if (leaving && Thread.currentThread() !== context.thread) context.renderer[GUIRenderer]?.prepareAtlas(environment.assets) else null
        // handed to the queued reload; closed when the detach does not get that far
        var queued = false
        try {
            runOnRenderThread {
                val session = context.session ?: return@runOnRenderThread
                if (expected != null && session !== expected) return@runOnRenderThread
                val cleanup = Cleanup()
                cleanup.step { session.events.removeParent(context.events) }
                cleanup.step { context.unloadPlay() }
                cleanup.step { removePlayListeners() }
                cleanup.step { context.input.bindings.removeAllExcept(playBindings) }
                cleanup.step { context.input.unloadPlay() }
                cleanup.step { unloadShaders(playShaders intersect context.system.shader.toSet()) }
                playShaders = emptySet()
                cleanup.step { audioPlayer?.detach(session) }
                context.session = null
                context.environment = environment
                cleanup.step { context.models.updateEnvironment() }
                cleanup.step { session.onDetached() }
                // like the fonts in the next frame, not all in one
                context.queue += { menuAtlas(atlas) }
                context.queue += { fonts.use { ignoreAll { if (fonts == null) context.reloadFonts() else context.reloadFonts(fonts) } } }
                queued = true
                cleanup.finish()
            }
        } finally {
            if (!queued) fonts?.close()
        }
    }

    /** Takes the menus' atlas; a session attached meanwhile brings its own. */
    private fun menuAtlas(prepared: AtlasManager?) {
        if (context.session != null || context.preparing != null) return
        ignoreAll { context.renderer[GUIRenderer]?.syncAtlas(prepared) }
    }

    private fun removePlayListeners() {
        val events = context.events
        for (listener in events.toList()) {
            if (listener in playListeners) continue
            events.unregister(listener)
        }
    }

    private fun unloadShaders(shaders: Set<Shader>) {
        for (shader in shaders) {
            ignoreAll { shader.unload() }
        }
    }

    /** Runs [action] on the render thread and waits for it; `false` without running it once the render loop has stopped. */
    fun runOnRenderThread(action: () -> Unit): Boolean {
        if (tasks.isStopped) return false
        if (Thread.currentThread() !== context.thread) return tasks.run(action)
        action()
        return true
    }

    companion object {
        private const val HALT_LIMIT = 10_000L
        private const val HALT_POLL = 50L
        private const val STOP_LIMIT = 30_000L
        private val contexts = ThreadLocal<RenderContext>()

        @Volatile
        var current: RenderContext? = null
            private set

        val currentContext: RenderContext? get() = contexts.get()

        /** Runs every step of closing down after the render loop, also after one failed; the first failure goes to [shutdown] once the loop [ran] and is printed otherwise, as [closed], which always runs last, may end the process before it is thrown. */
        fun close(ran: Boolean, shutdown: (Throwable) -> Unit, closed: () -> Unit, steps: Cleanup.() -> Unit) {
            val cleanup = Cleanup()
            cleanup.steps()
            try {
                cleanup.finish()
            } catch (error: Throwable) {
                if (ran) shutdown(error) else error.printStackTrace()
                throw error
            } finally {
                closed()
            }
        }

        fun <T> runInContext(context: RenderContext, action: () -> T): T {
            val previous = contexts.get()
            contexts.set(context)
            try {
                return action()
            } finally {
                if (previous == null) contexts.remove() else contexts.set(previous)
            }
        }
    }
}
