/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.reload

import org.libreblock.gui.rendering.JoinTimings
import org.libreblock.gui.rendering.system.base.texture.array.ReadAhead

/**
 * Runs what a reload changes in order: [gl] actions on the render thread, through [post] as many in one frame as fit into [FRAME_BUDGET] and [FRAME_BYTES], and [work] on the calling thread.
 * Without [post] the calling thread is the render thread, and everything runs at once.
 */
class ReloadFrames(private val post: ((() -> Unit) -> Unit)? = null) {
    private val queue = ArrayDeque<Pair<String, () -> Unit>>()
    private val timings = JoinTimings()

    /** Whether frames are drawn while the reload applies */
    val spread get() = post != null

    /** Queues [action] for the render thread; it ran once [flush] or [work] returned */
    fun gl(name: String, action: () -> Unit) {
        if (post == null) timings.step(name, true, action) else queue += name to action
    }

    fun gl(name: String, actions: List<() -> Unit>) {
        for (action in actions) gl(name, action)
    }

    /** Runs [action] here, after everything queued before it */
    fun <T> work(name: String, action: () -> T): T {
        flush()
        return timings.step(name, post == null, action)
    }

    /** Runs [action] on the render thread, after everything queued before it, and waits for it */
    fun <T> now(name: String, action: () -> T): T {
        val result = ArrayList<T>(1)
        gl(name) { result += action() }
        flush()
        return result.single()
    }

    /** Draws frames until [done], which the render thread asks once in each; without frames nothing would change, so it is asked once and whoever needs it waits */
    fun await(name: String, done: () -> Boolean) {
        do { val ready = now(name, done) } while (!ready && spread)
    }

    fun flush() {
        val post = post ?: return
        while (queue.isNotEmpty()) {
            await(queue.first().second)
            post {
                var bytes = 0L
                budget(System::nanoTime) {
                    val (name, action) = queue.removeFirst()
                    timings.step(name, true, action)
                    bytes += bytes(action)
                    queue.isNotEmpty() && bytes < FRAME_BYTES && ready(queue.first().second)
                }
            }
        }
    }

    /** An action that hands the driver [bytes] of pixels, the next result of [ahead] */
    class Upload(val bytes: Long, val ahead: ReadAhead<*>? = null, private val action: () -> Unit) : () -> Unit {
        override fun invoke() = action()
    }

    fun summary() = timings.steps()

    companion object {
        const val FRAME_BUDGET = 16_000_000L

        /** The pixels to upload in one frame: NVIDIA's driver takes them faster than the GPU does, and makes a later frame wait for all of them */
        const val FRAME_BYTES = 32L shl 20

        fun bytes(action: () -> Unit) = (action as? Upload)?.bytes ?: 0L

        /** Whether [action] has its pixels, so the render thread would not wait for them */
        fun ready(action: () -> Unit) = (action as? Upload)?.ahead?.ready ?: true

        /** Waits for the pixels of [action], between two frames */
        fun await(action: () -> Unit) {
            (action as? Upload)?.ahead?.await()
        }

        /** Runs [step] until it returns false or the time of one frame is used up; always once */
        inline fun budget(clock: () -> Long, step: () -> Boolean) {
            val start = clock()
            while (step() && clock() - start < FRAME_BUDGET) Unit
        }
    }
}
