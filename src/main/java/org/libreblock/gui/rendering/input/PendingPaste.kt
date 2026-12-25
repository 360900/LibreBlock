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

package org.libreblock.gui.rendering.input

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.CompletableFuture

/** A paste whose text is still on its way. All input after it waits for it, so that it keeps its order, while the picture goes on; [target] is the screen that takes the input. */
class PendingPaste(private val now: () -> Long, private val target: () -> Any?) {
    private var request: CompletableFuture<String?>? = null
    private var insert: (String) -> Unit = {}
    private var end = 0L
    private var owner: Any? = null
    private val held = ArrayDeque<Held>()

    val waiting get() = request != null

    fun start(request: CompletableFuture<String?>, insert: (String) -> Unit) {
        this.request = request
        this.insert = insert
        this.end = now() + LIMIT
        this.owner = target()
    }

    /** Runs [action], or keeps it until the paste is over. A [release] is never lost. */
    fun input(release: Boolean = false, action: () -> Unit) {
        if (request == null) return action()
        held += Event(release, action)
    }

    /** Mouse moves in a row are held as one. */
    fun move(delta: Vec2f, position: Vec2f, action: (delta: Vec2f, position: Vec2f) -> Unit) {
        if (request == null) return action(delta, position)
        val last = held.lastOrNull() as? Move
        if (last != null) held.removeLast()
        held += Move(if (last == null) delta else last.delta + delta, position, action)
    }

    /** Leaves the paste out and goes on with the input. */
    fun cancel() {
        if (request != null) finish(null)
    }

    /** Called every frame. */
    fun update() {
        val request = request ?: return
        if (target() !== owner) return finish(null, closed = true)
        if (request.isDone) return finish(text(request))
        if (now() >= end) finish(null)
    }

    private fun finish(text: String?, closed: Boolean = false) {
        request = null
        owner = null
        val insert = insert
        this.insert = {}
        if (text != null) safely { insert(text) }
        while (request == null) {
            val event = held.removeFirstOrNull() ?: return
            safely { event.run(closed) }
        }
    }

    /** Like input that was not held: a failure ends neither the client nor the input behind it. */
    private inline fun safely(action: () -> Unit) = try {
        action()
    } catch (error: Throwable) {
        error.printStackTrace()
    }

    private fun interface Held {
        /** [closed]: it was meant for a screen that is gone. */
        fun run(closed: Boolean)
    }

    private class Event(val release: Boolean, val action: () -> Unit) : Held {
        override fun run(closed: Boolean) {
            if (!closed || release) action()
        }
    }

    private class Move(val delta: Vec2f, val position: Vec2f, val action: (Vec2f, Vec2f) -> Unit) : Held {
        override fun run(closed: Boolean) = action(if (closed) Vec2f.EMPTY else delta, position)
    }

    companion object {
        /** How long, in ms, input waits for the owner of the clipboard. */
        const val LIMIT = 3000L

        /** The text of [request], waiting for it; a failure is logged and is no text. */
        fun text(request: CompletableFuture<String?>): String? = try {
            request.join()?.takeIf { it.isNotEmpty() }
        } catch (error: Exception) {
            Log.log(LogMessageType.GENERAL, LogLevels.VERBOSE) { "Can not read the clipboard: ${error.cause ?: error}" }
            null
        }
    }
}
