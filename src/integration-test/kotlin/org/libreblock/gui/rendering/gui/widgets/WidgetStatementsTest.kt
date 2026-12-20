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

package org.libreblock.gui.rendering.gui.widgets

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogCheckbox
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class WidgetStatementsTest {

    private class RecordingAudio : AbstractAudioPlayer {
        val played = mutableListOf<Pair<ResourceLocation, Float>>()

        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            played += sound to volume
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    fun `checkbox toggles with sound and hand cursor`() {
        val session = createSession()
        val audio = RecordingAudio()
        session.world.audio = audio
        val renderer = GuiRenderTestUtil.create(session)
        val checkbox = DialogCheckbox(renderer, TextComponent("label"), false)
        checkbox.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        renderer.updateCursor()
        assertEquals(renderer.context.window.cursorShape, CursorShapes.HAND)

        checkbox.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertTrue(checkbox.checked)
        checkbox.onKey(KeyCodes.KEY_SPACE, KeyChangeTypes.PRESS)
        assertFalse(checkbox.checked)
        checkbox.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.RELEASE)
        assertFalse(checkbox.checked)
        checkbox.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertTrue(checkbox.checked)
        assertEquals(audio.played.map { it.first }, List(3) { minecraft("ui.button.click") })
        assertEquals(audio.played.first().second, WidgetSound.VOLUME)

        checkbox.onMouseLeave()
        renderer.updateCursor()
        assertEquals(renderer.context.window.cursorShape, CursorShapes.ARROW)
    }

    fun `checkbox close releases the hand cursor`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create(session)
        val checkbox = DialogCheckbox(renderer, TextComponent("label"), false)
        checkbox.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        renderer.updateCursor()
        assertEquals(renderer.context.window.cursorShape, CursorShapes.HAND)

        checkbox.onClose()
        renderer.updateCursor()
        assertEquals(renderer.context.window.cursorShape, CursorShapes.ARROW)
    }

    fun `checkbox label keeps its style over at most two lines`() {
        val renderer = GuiRenderTestUtil.create(createSession())
        val checkbox = DialogCheckbox(renderer, BaseComponent(TextComponent("a\nb", color = ChatColors.RED).bold(), TextComponent("\nc")), false)
        val label = (checkbox.javaClass.getDeclaredField("label").apply { isAccessible = true }.get(checkbox) as TextElement).chatComponent
        val pieces = TextLayout.pieces(label).filter { it.message.isNotBlank() }
        val text = pieces.joinToString("") { it.message }
        assertTrue(text.startsWith("a") && text.endsWith(TextLayout.ELLIPSIS) && "c" !in text, text)
        assertTrue(pieces.all { it.color == ChatColors.RED && FormattingCodes.BOLD in it.formatting })
        assertEquals(checkbox.size.y, 18.0f)
    }
}
