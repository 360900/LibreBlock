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
import org.junit.jupiter.api.Test
import java.util.concurrent.CompletableFuture
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PendingPasteTest {
    private val text = StringBuilder()
    private var now = 1000L
    private var screen: Any? = "chat"
    private val paste = PendingPaste({ now }, { screen })
    private val request = CompletableFuture<String?>()

    private fun type(text: String) = paste.input { this.text.append(text) }
    private fun start(request: CompletableFuture<String?> = this.request) = paste.start(request) { text.append(it) }

    @Test
    fun `input passes while nothing is pasted`() {
        type("a")
        assertEquals("a", text.toString())
    }

    @Test
    fun `the text arrives before what was typed after it, and frames do not wait for it`() {
        type("a")
        start()
        type("b")
        type("c")
        paste.update()
        assertEquals("a", text.toString())
        assertTrue(paste.waiting)
        request.complete("PASTE")
        paste.update()
        type("d")
        assertEquals("aPASTEbcd", text.toString())
    }

    @Test
    fun `a second paste among the held input waits in its turn`() {
        val second = CompletableFuture<String?>()
        start()
        paste.input { start(second) }
        type("b")
        request.complete("1")
        paste.update()
        assertEquals("1", text.toString())
        second.complete("2")
        paste.update()
        assertEquals("12b", text.toString())
    }

    @Test
    fun `no text, a failure and an owner that does not answer only release the input`() {
        val ends = listOf<(CompletableFuture<String?>) -> Unit>({ it.complete(null) }, { it.complete("") }, { it.completeExceptionally(IllegalStateException()) }, { now += PendingPaste.LIMIT })
        for (end in ends) {
            val request = CompletableFuture<String?>()
            start(request)
            type("x")
            end(request)
            paste.update()
        }
        assertEquals("xxxx", text.toString())
    }

    @Test
    fun `an answer after the limit is dropped`() {
        start()
        now += PendingPaste.LIMIT
        paste.update()
        request.complete("late")
        paste.update()
        assertEquals("", text.toString())
        assertFalse(paste.waiting)
    }

    @Test
    fun `escape leaves the paste out`() {
        start()
        type("b")
        paste.cancel()
        request.complete("PASTE")
        paste.update()
        assertEquals("b", text.toString())
    }

    @Test
    fun `held input that fails does not keep back what is behind it`() {
        start()
        type("a")
        paste.input { throw IllegalStateException("broken") }
        type("b")
        request.complete("PASTE")
        paste.update()
        type("c")
        assertEquals("PASTEabc", text.toString())
    }

    @Test
    fun `mouse moves in a row become one, a closed screen leaves only the position`() {
        val moves = ArrayList<Pair<Vec2f, Vec2f>>()
        fun move(x: Float) = paste.move(Vec2f(1.0f, 2.0f), Vec2f(x, 0.0f)) { delta, position -> moves += delta to position }
        start()
        move(1.0f)
        move(2.0f)
        type("a")
        move(3.0f)
        request.complete(null)
        paste.update()
        assertEquals(listOf(Vec2f(2.0f, 4.0f) to Vec2f(2.0f, 0.0f), Vec2f(1.0f, 2.0f) to Vec2f(3.0f, 0.0f)), moves)

        moves.clear()
        start(CompletableFuture())
        move(4.0f)
        screen = "death"
        paste.update()
        assertEquals(listOf(Vec2f(0.0f, 0.0f) to Vec2f(4.0f, 0.0f)), moves)
    }

    @Test
    fun `another screen gets neither the text nor the keys, only the releases`() {
        start()
        type("b")
        paste.input(release = true) { text.append("^") }
        screen = "death"
        request.complete("PASTE")
        paste.update()
        assertEquals("^", text.toString())
        type("c")
        assertEquals("^c", text.toString())
    }

    @Test
    fun `input after the screen closed does not wait for the next frame`() {
        start()
        paste.input(closed = { text.append("(b)") }) { text.append("b") }
        screen = null
        type("c")
        assertEquals("(b)c", text.toString())
        assertFalse(paste.waiting)
        request.complete("PASTE")
        paste.update()
        assertEquals("(b)c", text.toString())
    }

    @Test
    fun `closing hands out what waited at once`() {
        start()
        type("a")
        paste.input(release = true, closed = { text.append("lost") }) { text.append("^") }
        paste.close()
        assertEquals("^", text.toString())
        paste.close()
        assertEquals("^", text.toString())
    }
}
