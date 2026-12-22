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

package org.libreblock.gui.rendering.gui.hud.elements.chat

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.commands.nodes.ChatNode
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.gui.elements.input.node.NodeTextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ChatSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** A chat usage or error line stays on one row inside its 12-pixel box and is cut off at the GUI width. */
@Test(groups = ["gui", "hud"])
class ChatUsageTextTest {

    fun `a long usage error line is cut off at the GUI width`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session, Vec2f(100.0f, 100.0f))
        gui.context.font = GuiRenderTestUtil.font()
        val input = NodeTextInputElement(gui, ChatNode("", allowCLI = true), maxLength = ChatSpec.MAX_LENGTH, background = null)
        input.prefMaxSize = Vec2f(100.0f, 12.0f)
        NodeTextInputElement::class.java.getDeclaredField("usage").apply { isAccessible = true }.set(input, listOf(TextComponent("f".repeat(40))))
        val recorder = RecordingGuiConsumer()
        input.renderSuggestions(HudCanvas(gui, Vec2f.EMPTY, recorder, null), 0)

        val y = ChatSpec.usageY(100, 0) + 2.0f
        assertEquals(recorder.chars.map { it.start }, List(20) { Vec2f(5.0f * it, y) })
        val box = recorder.quads.single { it.end.y - it.start.y == ChatSpec.ROW_HEIGHT.toFloat() }
        assertEquals(Pair(box.start.x, box.end.x), Pair(-1.0f, 201.0f))
    }
}
