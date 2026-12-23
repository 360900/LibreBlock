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

package org.libreblock.gui.rendering.gui.hud

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** A usage or error line wider than the screen stays one line in its 12-pixel box instead of wrapping onto the input (ui/screens statement 58). */
@Test(groups = ["font", "gui"])
class HudCanvasTextTest {

    private fun rows(wrap: Boolean): Int {
        val gui = GuiRenderTestUtil.create(Vec2f(100.0f, 100.0f))
        val target = GuiMeshCache(gui.context, gui.halfSize)
        HudCanvas(gui, Vec2f.EMPTY, target, null).text(TextComponent("b".repeat(400)), 0.0f, 50.0f, shadow = false, wrap = wrap)
        val data = target.data.toArray()
        return (data.indices step GuiMeshBuilder.GUIMeshStruct.floats).map { data[it + 1] }.toSet().size
    }

    fun `a line drawn without wrapping keeps a single row`() {
        assertEquals(rows(wrap = false), 2)
        assertTrue(rows(wrap = true) > 2)
    }

    fun `a bounded line keeps one row and is cut off at the screen width`() {
        val gui = GuiRenderTestUtil.create(Vec2f(100.0f, 100.0f))
        gui.context.font = GuiRenderTestUtil.font()
        val recorder = RecordingGuiConsumer()
        HudCanvas(gui, Vec2f.EMPTY, recorder, null).boundedText(TextComponent("b".repeat(40)), 0.0f, 50.0f, shadow = false)
        assertEquals(recorder.chars.map { it.start }, List(20) { Vec2f(5.0f * it, 50.0f) })
    }

    /** The sum of the advances is rounded up. */
    fun `widths are rounded up`() {
        val gui = GuiRenderTestUtil.create(createSession(), Vec2f(100.0f, 100.0f))
        gui.context.font = GuiRenderTestUtil.font(1.5f)
        val recorder = RecordingGuiConsumer()
        val canvas = HudCanvas(gui, Vec2f.EMPTY, recorder, null)
        assertEquals(canvas.width(TextComponent("iii")), 5)
        assertEquals(canvas.label(TextComponent("i"), 0, 100, 0, 20), 2)
        assertEquals(recorder.chars.single().start.x, 49.0f)
        recorder.clear()
        HudCanvas(gui, Vec2f.EMPTY, recorder, null, 4.0f).centredLineWithBackdrop(TextComponent("i"), 0, HudCanvas.WHITE)
        assertEquals(recorder.chars.single().start.x, -4.0f)
    }
}
