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

package org.libreblock.gui.rendering.gui.hud.elements.wawla

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class WawlaHUDElementTest {

    /** Left and right edge of the drawn box */
    private fun box(text: String): Pair<Float, Float> {
        var edges = 0.0f to 0.0f
        createSession().withGui {
            scaledSize = Vec2f(320.0f, 240.0f)
            context.font = GuiRenderTestUtil.font()
            val wawla = WawlaHUDElement(this)
            WawlaHUDElement::class.java.getDeclaredField("element").apply { isAccessible = true }.set(wawla, WawlaElement(wawla, listOf(WawlaRow(TextComponent(text)))))
            val quads = RecordingGuiConsumer().also { wawla.forceRender(wawla.layoutOffset, it, null) }.quads
            edges = quads.minOf { it.start.x } to quads.maxOf { it.end.x }
        }
        return edges
    }

    fun `the box is centred on whole pixels`() {
        assertEquals(box("z".repeat(20)), 105.0f to 215.0f)
        assertEquals(box("z".repeat(21)), 102.0f to 217.0f)
    }

    fun `the box of a long text stays in the window`() {
        val (left, right) = box("z".repeat(200))
        assertTrue(left >= 0.0f && right <= 320.0f, "$left to $right")
    }
}
