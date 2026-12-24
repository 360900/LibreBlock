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
import org.libreblock.advancements.AdvancementTabs
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** The open screen follows a language change. */
@Test(groups = ["gui"])
class AdvancementsScreenLanguageTest {

    private class Language(val name: String) : Translator {
        override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) = TextComponent("$name ${key?.path}")
    }

    private fun field(of: Any, name: String): Any = of::class.java.getDeclaredField(name).apply { isAccessible = true }.get(of)

    fun `the button and the hover texts are translated anew`() {
        val session = SessionTestUtil.createSession()
        session.language = Language("a")
        val screen = AdvancementsScreen(GuiRenderTestUtil.create(session, Vec2f(427.0f, 240.0f)))
        val text = { key: String -> session.languageView.forceTranslate(minecraft(key)) }
        val display = AdvancementDisplay(text("title"), text("description"), ItemStackTemplate(1, 1, ItemComponents.EMPTY), AdvancementFrames.TASK, minecraft("b"), Vec2f.EMPTY)
        session.advancements.update(false, listOf(minecraft("root") to Advancement(null, display, emptySet(), listOf(listOf("x")))), emptySet(), emptyMap(), false)
        screen.onOpen()

        fun shown(): List<String> {
            screen.forceRender(Vec2f.EMPTY, RecordingGuiConsumer(), null)
            val widget = (field(screen, "state") as AdvancementTabs).tabs.single().rootWidget
            val view = (field(screen, "views") as AdvancementWidgetViews<*>)[widget]!!
            val lines = listOf("title", "description").map { name -> (field(view, name) as List<*>).joinToString(" ") { (it as ScreenCanvas.WrappedLine).text.message } }
            return lines + (field(screen, "done") as ButtonElement).textElement.chatComponent.message
        }
        assertEquals(shown(), listOf("a title", "a description", "a gui.done"))
        session.language = Language("b")
        assertEquals(shown(), listOf("b title", "b description", "b gui.done"))
    }
}
