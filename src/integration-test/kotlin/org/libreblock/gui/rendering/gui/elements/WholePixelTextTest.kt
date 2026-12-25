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

package org.libreblock.gui.rendering.gui.elements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsProgress
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.gui.elements.layout.TextRowElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Text between two GUI pixels loses pixel rows or columns at odd GUI scales. */
@Test(groups = ["gui"])
class WholePixelTextTest {

    private fun assertWhole(positions: List<Vec2f>) {
        assertTrue(positions.isNotEmpty())
        assertEquals(positions.filter { it.x % 1.0f != 0.0f || it.y % 1.0f != 0.0f }, emptyList<Vec2f>())
    }

    fun `a list row draws its text at whole pixels`() {
        val gui = GuiRenderTestUtil.create()
        gui.context.font = GuiRenderTestUtil.font()
        val row = TextRowElement(gui, "General", null) {}
        row.size = Vec2f(150.0f, TextRowElement.ROW_HEIGHT)
        assertWhole(RecordingGuiConsumer().also { row.forceRender(Vec2f.EMPTY, it, null) }.chars.map { it.start })
    }

    fun `the title screen draws its loading label at whole pixels`() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        for (size in listOf(Vec2f(427.0f, 240.0f), Vec2f(320.0f, 241.0f))) {
            val gui = GuiRenderTestUtil.create(size)
            gui.context.font = GuiRenderTestUtil.font()
            val screen = TitleScreen(gui, "Player", "1.21.4", AssetsProgress().apply { addTotal(10) })
            screen.tick()
            val top = size.y * 0.36f
            assertWhole(RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }.chars.map { it.start }.filter { it.y > top - 2.0f && it.y < top + 2.0f })
        }
    }
}
