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

package org.libreblock.gui.rendering.models.item

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.models.item.ItemTestUtil.CUBE
import org.libreblock.gui.rendering.models.item.ItemTestUtil.stack
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue
import kotlin.test.fail

class GuiItemQuadsTest {
    private var made = 0

    private var textures = 0

    private fun GuiItemQuads.draw(state: ItemRenderState) {
        get(state) { made++; emptyList() }
    }

    private fun state(tint: Int = -1, quads: List<ItemQuad> = CUBE) = ItemRenderState(DisplayContext.GUI).apply {
        identity += "model"
        add(ItemRenderState.Layer(quads, tints = intArrayOf(tint)))
    }

    @Test
    fun `an equal drawing is made once`() {
        val kept = GuiItemQuads()
        repeat(3) { kept.draw(state()) }
        assertEquals(1, made)
    }

    @Test
    fun `another tint or model is another drawing`() {
        val kept = GuiItemQuads()
        kept.draw(state())
        kept.draw(state(tint = 0xFF0000))
        assertEquals(2, made)
        kept.draw(state(tint = 0xFF0000, quads = CUBE.toList()))
        assertEquals(3, made)
        kept.clear()
        kept.draw(state())
        assertEquals(4, made)
    }

    /** The quads hold where their textures lie; textures that are uploaded late can move the others. */
    @Test
    fun `textures that moved make every drawing again`() {
        val kept = GuiItemQuads { textures }
        repeat(2) { kept.draw(state()) }
        assertEquals(1, made)
        textures++
        repeat(2) { kept.draw(state()) }
        assertEquals(2, made)
    }

    @Test
    fun `textures that move while a drawing is made do not leave it behind`() {
        val kept = GuiItemQuads { textures }
        kept.get(state()) { textures++; made++; emptyList() }
        kept.draw(state())
        assertEquals(2, made)
    }

    @Test
    fun `textures that another thread already drew with do not keep an older drawing`() {
        val kept = GuiItemQuads { textures }
        val old = kept.get(state()) {
            textures++
            kept.draw(state())
            ArrayList()
        }
        kept.get(state()) { fail("the newer drawing is kept") }
        assertNotSame(old, kept.get(state()) { fail("the newer drawing is kept") })
    }

    @Test
    fun `old drawings make room`() {
        val kept = GuiItemQuads(limit = 2)
        val states = List(3) { index -> state().apply { identity += index } }
        for (state in states) kept.draw(state)
        kept.draw(states[2])
        assertEquals(3, made)
        kept.draw(states[0])
        assertEquals(4, made)
    }

    @Test
    fun `only models that depend on nothing but the stack are fixed`() {
        val environment = TestEnvironment()
        assertTrue(environment.define("rock", """{"model":{"type":"minecraft:model","model":"minecraft:item/rock"}}""").fixed)
        assertFalse(environment.define("lever", """{"model":{"type":"minecraft:condition","property":"minecraft:using_item","on_true":{"type":"minecraft:empty"},"on_false":{"type":"minecraft:empty"}}}""").fixed)
        assertTrue(GuiItemQuads.keyed(environment.resolve(stack("rock"))))
    }
}
