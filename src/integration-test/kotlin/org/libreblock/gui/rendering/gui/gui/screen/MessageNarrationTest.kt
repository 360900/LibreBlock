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

import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.CodeOfConductScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.PopupScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerWarningScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Narration of the message screens. */
@Test(groups = ["gui"])
class MessageNarrationTest {

    private fun speak(entry: NarratableEntry): String {
        val collector = NarrationCollector()
        collector.update(NarrationTriggers.KEYBOARD) { entry.narrate(it.nest()) }
        return collector.collect(true)
    }

    private fun assertMessageFirst(entries: List<NarratableEntry>, message: String) {
        assertEquals(entries.size, 4)
        assertEquals(speak(entries[0]), message)
        assertTrue(entries[1].element is SwitchElement)
        assertTrue(entries.drop(2).all { it.element is ButtonElement })
    }

    fun `safety warning message is a focusable candidate`() {
        IntegratedLanguage.load("en_us")
        val renderer = GuiRenderTestUtil.create()
        renderer.context.session = createSession()
        val screen = MultiplayerWarningScreen(renderer)
        assertMessageFirst(screen.narratables(), IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("multiplayerWarning.message")).plain)
    }

    fun `code of conduct message is a focusable candidate`() {
        val renderer = GuiRenderTestUtil.create()
        renderer.context.session = createSession()
        assertMessageFirst(CodeOfConductScreen(renderer, renderer.context.requireSession(), "Be kind").narratables(), "Be kind")
    }

    fun `popup joins title and message lines`() {
        val screen = PopupScreen(GuiRenderTestUtil.create(), null, TextComponent("Title"), TextComponent("A\nB"), listOf(TextComponent("Done") to {}))
        assertEquals(screen.narrationTitle, "Title. A\nB")
    }

    /** Popup narration takes the message's own line feeds, not the lines it wraps into on screen. */
    fun `popup narrates the message unwrapped`() {
        val long = (1..40).joinToString(" ") { "word" }
        val screen = PopupScreen(GuiRenderTestUtil.create(), null, TextComponent("Title"), TextComponent(long + "\nEnd"), listOf(TextComponent("Done") to {}))
        screen.forceSilentApply()
        assertTrue(screen.message.info.lines.size > 2, screen.message.info.lines.size.toString())
        assertEquals(screen.narrationTitle, "Title. $long\nEnd")
    }
}
