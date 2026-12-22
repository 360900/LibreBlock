/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.advancements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.advancements.Advancement
import org.libreblock.advancements.AdvancementDisplay
import org.libreblock.advancements.AdvancementFrames
import org.libreblock.advancements.AdvancementNode
import org.libreblock.advancements.AdvancementTab
import org.libreblock.advancements.AdvancementWidget
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Hover tooltip widths round fractional line widths up. */
@Test(groups = ["gui"])
class AdvancementsScreenHoverWidthTest {
    private class TestFont : FontType {
        private val narrow = DummyCodePointRenderer(advance = 5.5f)
        private val wide = DummyCodePointRenderer(advance = 6.0f)
        private val space = DummyCodePointRenderer(advance = 0.5f)
        override fun get(codePoint: Int): CodePointRenderer = when (codePoint) {
            'b'.code -> wide
            ' '.code -> space
            else -> narrow
        }
    }

    private fun width(title: ChatComponent, description: ChatComponent): Int {
        val session = SessionTestUtil.createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(427.0f, 240.0f))
        renderer.context.font = FontManager(TestFont())
        val screen = AdvancementsScreen(renderer)
        val display = AdvancementDisplay(title, description, ItemStackTemplate(1, 1, ItemComponents.EMPTY), AdvancementFrames.TASK, null, Vec2f.EMPTY)
        val node = AdvancementNode(ResourceLocation("minecraft", "root"), Advancement(null, display, emptySet(), listOf(listOf("x"))), null)
        val widget = AdvancementTab(0, node).rootWidget
        val view = AdvancementsScreen::class.java.getDeclaredMethod("view", AdvancementWidget::class.java).apply { isAccessible = true }.invoke(screen, widget)
        return view::class.java.getDeclaredField("width").apply { isAccessible = true }.getInt(view)
    }

    /** Title width 82.5 rounds to 83: preferred width 112, box width 120. */
    fun `hover box width rounds a fractional title width up`() {
        assertEquals(width(ChatComponent.of("aaaaaaaaaaaaaaa"), ChatComponent.EMPTY), 120)
    }

    /** Preferred width 109 with the -10 margin selects description lines 111.5 wide: box width 112 + 8 = 120. */
    fun `hover box width rounds a fractional description width up`() {
        val words = List(4) { "aaaaaaaaab" }.joinToString(" ")
        assertEquals(width(ChatComponent.of("a"), ChatComponent.of(words)), 120)
    }
}
