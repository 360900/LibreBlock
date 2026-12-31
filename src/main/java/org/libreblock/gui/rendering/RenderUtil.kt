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

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.gui.eros.crash.ErosCrashReport.crash
import org.libreblock.gui.rendering.RenderConstants.UV_PRECISION_CORRECTION
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.system.window.CursorModes

object RenderUtil {

    fun RenderContext.pause() {
        val guiRenderer = renderer[GUIRenderer]?.gui ?: return
        guiRenderer.pause()
    }

    inline fun RenderContext.runAsync(forcePool: Boolean = false, crossinline runnable: () -> Unit) {
        RenderingThreadPool += ThreadPoolRunnable(ThreadPool.Priorities.HIGHER, forcePool = forcePool) {
            try {
                runnable.invoke()
            } catch (error: Throwable) {
                if (ClientCrashes.forward(error)) return@ThreadPoolRunnable
                if (ClientCrashes.enabled) return@ThreadPoolRunnable ClientCrashes.relayWorker(Thread.currentThread(), error)
                queue += { window.cursorMode = CursorModes.NORMAL } // only on the render thread
                error.printStackTrace()
                val session = this.session
                session?.error = error
                Exception("Exception in rendering: ${session?.id ?: "title"}", error).crash()
            }
        }
    }

    /** Main-thread frame work run on the pool, see [handOver]. */
    inline fun RenderContext.runAsync(crossinline done: () -> Unit, crossinline runnable: () -> Unit) = runAsync { handOver(done, runnable) }

    /** [done] runs whatever happens, after a fatal error kind was handed to the main thread, so a frame waiting for it never hangs and [awaitAsync] throws that error into the main loop (spec other/gaps-9 statement 1.7.1). */
    inline fun handOver(done: () -> Unit, runnable: () -> Unit) {
        try {
            runnable()
        } catch (error: Throwable) {
            // once only: a second copy could arrive while the main loop already recovers from the first, and crash it
            if (!ClientCrashes.forward(error)) throw error
        } finally {
            done()
        }
    }

    fun RenderContext.runAsync(latch: AbstractLatch, runnable: () -> Unit) = runAsync({ latch.dec() }, runnable)

    /** Waits for the frame work of [runAsync] and throws a fatal error it handed over. */
    fun awaitAsync(latch: AbstractLatch) {
        latch.await()
        ClientCrashes.check(tasks = false)
    }

    fun MVec2f.fixUVStart() {
        if (x < 1.0f - UV_PRECISION_CORRECTION && x > 0.0f) x += UV_PRECISION_CORRECTION
        if (y < 1.0f - UV_PRECISION_CORRECTION && y > 0.0f) y += UV_PRECISION_CORRECTION
    }

    fun MVec2f.fixUVEnd() {
        if (x < 1.0f && x > UV_PRECISION_CORRECTION) x -= UV_PRECISION_CORRECTION
        if (y < 1.0f && y > UV_PRECISION_CORRECTION) y -= UV_PRECISION_CORRECTION
    }

    fun RenderContext.unload() {
        renderer.unload()
        if (session != null) {
            models.unload()
            skeletal.unload()
            light.unload()
        }

        queue.work()
    }
}
