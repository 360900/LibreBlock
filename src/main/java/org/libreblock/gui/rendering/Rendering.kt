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
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.rendering.RenderLoader.awaitPlaying
import org.libreblock.gui.rendering.RenderLoader.attachPlay
import org.libreblock.gui.rendering.RenderLoader.load
import org.libreblock.gui.rendering.RenderLoader.unloadPlay
import org.libreblock.gui.rendering.RenderUtil.unload
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.modding.event.listener.EventListener
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.Version

class Rendering(
    val environment: RenderEnvironment,
    session: PlaySession? = null,
) {
    private val sessionBound = session != null
    val context: RenderContext = RenderContext(this, environment, session)
    var audioPlayer: AudioPlayer? = session?.let { AudioPlayer(it, this) }

    var loop: RenderLoop? = null
        private set
    private val started = SimpleLatch(1)
    private var renderThread: Thread? = null
    private var audioThread: Thread? = null
    private var audioEnabled = true
    private var playListeners: Set<EventListener> = emptySet()
    private var playBindings: Set<ResourceLocation> = emptySet()
    private var playShaders: Set<Shader> = emptySet()

    constructor(session: PlaySession) : this(RenderEnvironment.from(session), session)

    fun start(latch: AbstractLatch, render: Boolean = true, audio: Boolean = true) {
        Log.log(LogMessageType.RENDERING, LogLevels.INFO) { "Hello LWJGL ${Version.getVersion()}!" }
        this.audioEnabled = audio
        val loading = ParentLatch(2, latch)
        if (audio) startAudioPlayerThread(loading)
        if (render) startRenderWindowThread(loading)
        latch.dec()
    }

    private fun startAudioPlayerThread(latch: AbstractLatch?) {
        val audioPlayer = this.audioPlayer
        if (audioPlayer == null || context.environment.profiles.audio.skipLoading) {
            latch?.dec()
            return
        }
        val session = audioPlayer.session
        val audioLatch = if (latch != null) ParentLatch(1, latch) else SimpleLatch(1)
        val thread = Thread({
            Thread.currentThread().priority = Thread.MAX_PRIORITY
            try {
                audioPlayer.init(audioLatch)
            } catch (error: Throwable) {
                Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Audio unavailable, playing without sound: $error" }
                ignoreAll { audioPlayer.exit() }
                audioLatch.minus(audioLatch.count)
                return@Thread
            } finally {
                latch?.dec() // initial count
            }
            try {
                audioPlayer.startLoop()
            } catch (exception: Throwable) {
                exception.printStackTrace()
            } finally {
                ignoreAll { audioPlayer.exit() }
                if (audioPlayer.isRunning) {
                    session.terminate()
                }
            }
        }, "Audio#${session.id}")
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
            Thread.currentThread().priority = Thread.MAX_PRIORITY
            contexts.set(context)
            context.load(latch)
            latch.dec()
            val loop = RenderLoop(context, exitOnSessionEnd = sessionBound)
            this.loop = loop
            if (context.session != null) {
                context.awaitPlaying()
            } else {
                context.state = RenderingStates.RUNNING
                context.window.visible = true
            }
            started.dec()
            loop.startLoop()
        } catch (exception: Throwable) {
            if (started.count > 0) {
                started.dec()
            }
            exception.printStackTrace()
            try {
                context.environment.events.fire(WindowCloseEvent(context, window = context.window))
            } catch (_: Throwable) {
            }
            context.session?.error = exception
        } finally {
            Log.log(LogMessageType.RENDERING) { "Destroying render window..." }
            context.state = RenderingStates.STOPPED
            context.window.forceClose()

            try {
                context.unload()
            } catch (error: Throwable) {
                error.printStackTrace()
            }

            context.system.destroy()
            context.window.destroy()
            Log.log(LogMessageType.RENDERING) { "Render window destroyed!" }

            // disconnect
            context.session?.terminate()

            loop = null
            contexts.remove()
        }
    }

    fun awaitStarted(): RenderLoop {
        started.await()
        return loop ?: throw IllegalStateException("The render loop is not running")
    }

    fun stop() {
        context.state = RenderingStates.QUITTING
        stopAudio()
        val thread = renderThread ?: return
        if (thread === Thread.currentThread()) return
        thread.join()
    }

    fun attachSession(session: PlaySession) {
        runOnRenderThread {
            check(context.session == null) { "A session is already attached" }
            playListeners = context.environment.events.toSet()
            playBindings = context.input.bindings.names()
            val baseShaders = context.system.shader.toSet()
            context.session = session
            context.environment = RenderEnvironment(
                profiles = environment.profiles,
                assets = session.assets,
                account = session.account,
                events = environment.events,
            )
            context.models.updateEnvironment()
            try {
                context.attachPlay()
            } catch (error: Throwable) {
                ignoreAll { context.unloadPlay() }
                removePlayListeners()
                context.input.bindings.removeAllExcept(playBindings)
                context.input.unloadPlay()
                unloadShaders(baseShaders + context.framebuffer.world.persistentShaders())
                playShaders = emptySet()
                context.session = null
                context.environment = environment
                context.models.updateEnvironment()
                throw error
            }
            playShaders = context.system.shader.toSet() - baseShaders - context.framebuffer.world.persistentShaders()
            if (audioEnabled) {
                audioPlayer = AudioPlayer(session, this)
                startAudioPlayerThread(null)
            }
        }
    }

    fun detachSession() {
        runOnRenderThread {
            if (context.session == null) return@runOnRenderThread
            try {
                context.unloadPlay()
            } finally {
                removePlayListeners()
                context.input.bindings.removeAllExcept(playBindings)
                context.input.unloadPlay()
                unloadShaders(playShaders)
                playShaders = emptySet()
                stopAudio()
                context.session = null
                context.environment = environment
                context.models.updateEnvironment()
            }
        }
    }

    private fun removePlayListeners() {
        val events = context.environment.events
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

    private fun runOnRenderThread(action: () -> Unit) {
        if (Thread.currentThread() === context.thread) {
            action()
            return
        }
        val latch = SimpleLatch(1)
        context.queue += {
            try {
                action()
            } finally {
                latch.dec()
            }
        }
        latch.await()
    }

    companion object {
        private val contexts = ThreadLocal<RenderContext>()

        val currentContext: RenderContext? get() = contexts.get()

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
