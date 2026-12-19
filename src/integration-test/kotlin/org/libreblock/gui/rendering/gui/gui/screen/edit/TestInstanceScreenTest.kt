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

package org.libreblock.gui.rendering.gui.gui.screen.edit

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class TestInstanceScreenTest {

    /** The status panel scrolls by pixels and clips its lines to the box, so a half step shows 8 partly visible lines. */
    fun `status panel scrolls by pixels and clips its lines`() {
        val session = SessionTestUtil.createSession()
        val renderer = GuiRenderTestUtil.create()
        renderer.context.session = session
        renderer::gui.forceSet(GUIManager(renderer))
        renderer::preedit.forceSet(PreeditLayer(renderer))
        val state = session.registries.block[minecraft("test_instance_block")]?.states?.default ?: TestBlocks.TestBlock(minecraft("test_instance_block")).states.default
        val screen = TestInstanceScreen(renderer, TestInstanceBlockBlockEntity(session, BlockPosition(0, 0, 0), state))
        screen.forceSilentApply()
        screen.status(TextComponent((1..20).joinToString("\n") { "H" }), null)
        val left = EditScreenSpec.testLeft(screen.width)
        assertTrue(screen.onScroll(Vec2f(left + 10, 80), Vec2f(0.0f, -0.5f)))

        val consumer = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, consumer, null)
        val chars = consumer.chars.map { it.start.y to it.end.y }.filter { it.first >= 60.0f && it.first < 145.0f }
        assertTrue(chars.all { it.first >= 71.0f && it.second <= 141.0f }, chars.toString())
        assertEquals(chars.map { ((it.first - 69.5f) / 9.0f).toInt() }.distinct().size, 8, chars.toString())
    }
}
