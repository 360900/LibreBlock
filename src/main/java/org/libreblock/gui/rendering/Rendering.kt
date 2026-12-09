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
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.rendering.RenderLoader.awaitPlaying
import org.libreblock.gui.rendering.RenderLoader.load
import org.libreblock.gui.rendering.RenderUtil.unload
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.Version

class Rendering(
    val environment: RenderEnvironment,
    session: PlaySession? = null,
) {
    val context: RenderContext = RenderContext(this, environment, session)
    val audioPlayer: AudioPlayer? = session?.let { AudioPlayer(it, this) }

    constructor(session: PlaySession) : this(RenderEnvironment.from(session), session)

    fun start(latch: AbstractLatch, render: Boolean = true, audio: Boolean = true) {
        Log.log(LogMessageType.RENDERING, LogLevels.INFO) { "Hello LWJGL ${Version.getVersion()}!" }
        val loading = ParentLatch(2, latch)
        if (audio) startAudioPlayerThread(loading)
        if (render) startRenderWindowThread(loading)
        latch.dec()
    }

    private fun startAudioPlayerThread(latch: AbstractLatch) {
        val audioPlayer = this.audioPlayer
        if (audioPlayer == null || context.environment.profiles.audio.skipLoading) {
            latch.dec()
            return
        }
        val session = context.requireSession()
        val audioLatch = ParentLatch(1, latch)
        Thread({
            Thread.currentThread().priority = Thread.MAX_PRIORITY
            try {
                audioPlayer.init(audioLatch)
            } catch (error: Throwable) {
                Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Audio unavailable, playing without sound: $error" }
                ignoreAll { audioPlayer.exit() }
                audioLatch.minus(audioLatch.count)
                return@Thread
            } finally {
                latch.dec() // initial count
            }
            try {
                audioPlayer.startLoop()
            } catch (exception: Throwable) {
                exception.printStackTrace()
            } finally {
                ignoreAll { audioPlayer.exit() }
                session.terminate()
            }
        }, "Audio#${session.id}").start()
    }

    private fun startRenderWindowThread(latch: AbstractLatch) {
        Thread({ startRenderWindow(latch) }, "Rendering#${context.session?.id ?: "title"}").start()
    }

    private fun startRenderWindow(latch: AbstractLatch) {
        try {
            Thread.currentThread().priority = Thread.MAX_PRIORITY
            contexts.set(context)
            context.load(latch)
            latch.dec()
            val loop = RenderLoop(context)
            if (context.session != null) {
                context.awaitPlaying()
            } else {
                context.state = RenderingStates.RUNNING
                context.window.visible = true
            }
            loop.startLoop()
        } catch (exception: Throwable) {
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

            contexts.remove()
        }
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
