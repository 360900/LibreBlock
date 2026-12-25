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

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.gamerule.GameRules
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.CodeOfConductScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.GameRulesScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.PopupScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerWarningScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Warnings in windows smaller than they are: nothing shrinks, wraps or scrolls that is not stated to. */
@Test(groups = ["gui"])
class SmallWindowScreensTest {

    private fun renderer(width: Int, height: Int): GUIRenderer {
        IntegratedLanguage.load("en_us")
        val renderer = GuiRenderTestUtil.create(createSession(), Vec2f(width, height))
        renderer.context.font = GuiRenderTestUtil.font()
        return renderer
    }

    private fun lines(count: Int) = TextComponent((1..count).joinToString("\n") { "line $it" })

    fun `a confirmation shows 15 of 20 lines`() {
        for ((height, top) in listOf(240 to 22, 180 to -8)) {
            val screen = ConfirmScreen(renderer(320, height), TextComponent("Title"), lines(20), TextComponent("Yes"), TextComponent("No")) {}
            screen.forceSilentApply()
            assertEquals(screen.message.info.lines.size, 15)
            assertEquals(screen.position(screen.message)!!.y, top + 17.0f)
            assertEquals(screen.position(screen.yesButton), Vec2f(8.0f, top + 176.0f))
            assertEquals(screen.position(screen.noButton)!!.x, 162.0f)
        }
    }

    fun `a link confirmation keeps its three buttons`() {
        for (width in listOf(320, 160)) for (warning in listOf(null, TextComponent("Warning"))) {
            val screen = ChatConfirmScreen(renderer(width, 240), TextComponent("Title"), lines(3), warning, ChatConfirmScreen.LINK_BUTTON_WIDTH, List(3) { TextComponent("B") to {} })
            screen.forceSilentApply()
            val height = (if (warning == null) 61 else 78) + 9 * 3
            val left = (width - 308) / 2
            assertEquals(screen.buttons.map { screen.position(it)!! }, List(3) { Vec2f(left + it * 104, (240 - height) / 2 + height - 20) }, "width $width")
            assertTrue(screen.buttons.all { it.size == Vec2f(100.0f, 20.0f) })
        }
    }

    fun `a long disconnect reason pushes the button off the screen`() {
        val screen = DisconnectedScreen(renderer(320, 240), TextComponent("Title"), lines(30), TextComponent("Back")) {}
        screen.forceSilentApply()
        assertEquals(screen.position(screen.back), Vec2f(60.0f, 270.0f))
        assertEquals(screen.widgets.map { screen.position(it)!!.y }.min(), -41.0f)
    }

    fun `buttons and wrapped lines keep their size in the smallest window`() {
        val disconnected = DisconnectedScreen(renderer(160, 120), TextComponent("Title"), lines(3), TextComponent("Back")) {}
        disconnected.forceSilentApply()
        assertEquals(disconnected.back.size, Vec2f(200.0f, 20.0f))
        assertEquals(disconnected.position(disconnected.back)!!.x, -20.0f)
        val confirmation = ConfirmScreen(renderer(160, 120), TextComponent("Title"), lines(20), TextComponent("Yes"), TextComponent("No")) {}
        confirmation.forceSilentApply()
        assertEquals(confirmation.message.info.lines.size, 15)
        assertEquals(confirmation.yesButton.size.x, 150.0f)
        val chat = ChatConfirmScreen(renderer(160, 120), TextComponent("Title"), lines(20), null, ChatConfirmScreen.LINK_BUTTON_WIDTH, List(3) { TextComponent("B") to {} })
        chat.forceSilentApply()
        assertEquals(chat.position(chat.buttons.first())!!.y, (120 - 196) / 2 + 176.0f)
    }

    fun `a text box in a header keeps its size and starts at the left edge`() {
        val rules = GameRules.enabled(setOf(minecraft("vanilla"))).associateWith { it.default }
        val screen = GameRulesScreen(renderer(160, 120), GameRulesScreen.Creation(rules) {})
        screen.forceSilentApply()
        assertEquals(screen.search.size.x, 200.0f)
        assertEquals(screen.position(screen.search)!!.x, 0.0f)
    }

    fun `a popup is centred and cut off on every side`() {
        val screen = PopupScreen(renderer(160, 120), null, TextComponent("Title"), lines(12), listOf(TextComponent("B") to {}))
        screen.forceSilentApply()
        val height = 9 + 12 + 9 * 12 + 12 + 20
        assertEquals(screen.position(screen.message)!!.y, (120 - height) / 2 + 21.0f)
        assertEquals(screen.position(screen.buttons.single())!!.x, (160 - 214) / 2 + 32.0f)
    }

    fun `the safety warning and the code of conduct share a column`() {
        for ((width, height) in listOf(427 to 240, 320 to 180, 160 to 120)) {
            val renderer = renderer(width, height)
            val warning = MultiplayerWarningScreen(renderer)
            val conduct = CodeOfConductScreen(renderer, renderer.context.requireSession(), warning.message.chatComponent.message)
            fun Menu.places(vararg elements: Element) = elements.map { position(it)!! }
            warning.forceSilentApply()
            conduct.forceSilentApply()
            assertEquals(warning.message.size, conduct.message.size)
            val buttons = warning.narratables().map { it.element }.filterIsInstance<ButtonElement>()
            assertEquals(warning.places(warning.message, *buttons.toTypedArray()), conduct.places(conduct.message, conduct.acknowledge, conduct.disconnect))
            assertEquals(buttons.map { it.size }, List(2) { Vec2f(150.0f, 20.0f) })
            assertEquals(warning.position(buttons.first())!!.x, ((width - 308) / 2).toFloat())
            assertTrue(warning.position(buttons.first())!!.y + 20.0f <= height - 3.0f)
        }
    }
}
