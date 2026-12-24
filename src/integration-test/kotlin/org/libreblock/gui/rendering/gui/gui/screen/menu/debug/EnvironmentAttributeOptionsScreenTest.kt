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

package org.libreblock.gui.rendering.gui.gui.screen.menu.debug

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.EnvironmentAttributeOptionsScreen.Companion.LIST_TOP
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.EnvironmentAttributeOptionsScreen.Companion.ROW_HEIGHT
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The environment attribute screen: its rows, the search, the choice and the layer switches */
@Test(groups = ["gui"])
class EnvironmentAttributeOptionsScreenTest {

    private fun GUIRenderer.prepare() {
        context::debug.forceSet(DebugEntryOptions())
        context.font = GuiRenderTestUtil.font(6.0f)
        scaledSize = Vec2f(427.0f, 240.0f)
    }

    private fun GUIRenderer.open() = EnvironmentAttributeOptionsScreen(this).also { it.onOpen() }

    private fun EnvironmentAttributeOptionsScreen.click(x: Int, y: Int) {
        onMouseAction(Vec2f(x, y), MouseButtons.LEFT, MouseActions.PRESS, 1)
        onMouseAction(Vec2f(x, y), MouseButtons.LEFT, MouseActions.RELEASE, 1)
    }

    fun `opens on the row for none with every attribute sorted`() = createSession().withGui {
        prepare()
        assertNull(context.debug.selectedEnvironmentAttribute)
        val screen = open()
        assertEquals(EnvironmentAttributeOptionsScreen.rowWidth(427), 310)
        assertEquals(EnvironmentAttributeOptionsScreen.rowWidth(320), 300)
        assertEquals(screen.list.selected, 0)
        assertEquals(screen.list.scroll, 0.0)
        assertEquals(screen.position(screen.search), Vec2f(58, 27))
        assertEquals(screen.search.size, Vec2f(310, 15))
        assertEquals(screen.position(screen.list), Vec2f(0, 45))

        val ids = screen.list.entries.drop(1).map { it!!.identifier.toString() }
        assertEquals(ids.size, 52)
        assertEquals(ids, ids.sorted())
        assertEquals(screen.list.text(0).message, "(none)")
        for ((index, id) in ids.withIndex()) {
            val text = screen.list.text(index + 1).message
            val advance = context.font.default['a'.code]!!.advance
            if (id.length * advance <= 296.0f) assertEquals(text, id) else assertTrue(text.endsWith("...") && text.length * advance <= 296.0f, text)
        }
    }

    fun `a click and the arrow keys choose at once`() = createSession().withGui {
        prepare()
        val screen = open()
        val list = screen.list
        screen.click(200, LIST_TOP + 2 + ROW_HEIGHT + 5)
        assertSame(context.debug.selectedEnvironmentAttribute, list.entries[1])
        list.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        assertSame(context.debug.selectedEnvironmentAttribute, list.entries[2])
        screen.click(200, LIST_TOP + 5)
        assertNull(context.debug.selectedEnvironmentAttribute)

        context.debug.selectedEnvironmentAttribute = list.entries.last()
        val again = open()
        assertEquals(again.list.selected, 52)
        // the row ends 2 above the bottom edge of the list
        assertEquals(again.list.scroll, (53 * ROW_HEIGHT + 4 - (240 - 33 - LIST_TOP)).toDouble())
    }

    fun `a search keeps the row for none and the choice`() = createSession().withGui {
        prepare()
        context.debug.selectedEnvironmentAttribute = EnvironmentAttributes.FOG_COLOR
        val screen = open()
        screen.search.value = "FOG_COLOR"
        assertEquals(screen.list.entries, listOf(null, EnvironmentAttributes.FOG_COLOR, EnvironmentAttributes.WATER_FOG_COLOR))
        assertNull(screen.list.selected)
        assertSame(context.debug.selectedEnvironmentAttribute, EnvironmentAttributes.FOG_COLOR)
        screen.search.value = "no such attribute"
        assertEquals(screen.list.entries, listOf(null))
        assertSame(context.debug.selectedEnvironmentAttribute, EnvironmentAttributes.FOG_COLOR)
    }

    fun `the layers tab switches the layers of the choice`() {
        val session = createSession()
        session.world.dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.FOG_START to AttributeModifier.Override(10.0f))))
        session.withGui {
            prepare()
            val screen = open()
            screen.selectTab(EnvironmentAttributeOptionsScreen.Tab.LAYERS, false)
            assertTrue(screen.layers.isEmpty())
            screen.selectTab(EnvironmentAttributeOptionsScreen.Tab.ATTRIBUTES, false)
            context.debug.selectedEnvironmentAttribute = EnvironmentAttributes.FOG_START
            screen.selectTab(EnvironmentAttributeOptionsScreen.Tab.LAYERS, false)
            val layer = screen.layers.single()
            assertEquals(layer.size, Vec2f(306, 20))
            assertEquals(screen.position(layer), Vec2f(60, 27 + 2 + 2))
            assertNull(screen.position(screen.list))
            val on = layer.textElement.text
            assertTrue("0. Constant" in on.toString(), on.toString())
            fun value() = session.world.environment.trace(EnvironmentAttributes.FOG_START).result
            assertEquals(value(), 10.0f)
            screen.click(100, 40)
            assertEquals(value(), 0.0f)
            assertTrue(layer.textElement.text != on)
            screen.click(100, 40)
            assertEquals(value(), 10.0f)
        }
    }
}
