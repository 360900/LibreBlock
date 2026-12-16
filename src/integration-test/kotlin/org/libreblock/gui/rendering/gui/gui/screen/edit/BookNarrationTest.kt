/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class BookNarrationTest {

    private class Recorder : NarrationOutput {
        val parts = mutableListOf<String>()
        override val trigger get() = NarrationTriggers.KEYBOARD
        override fun tr(key: String, vararg data: Any?) = if (data.isEmpty()) key else "$key(${data.joinToString()})"
        override fun add(type: NarrationElements, vararg text: String) {
            parts += "$type ${text.joinToString()}"
        }

        override fun nest() = this
    }

    private fun narrate(widget: NarratableWidget) = Recorder().also { widget.narrate(it, true) }.parts

    fun `page buttons narrate previous and next`() {
        val back = PageButtonElement(GuiRenderTestUtil.create(), false, false) {}
        assertTrue(back.canFocus)
        assertEquals(narrate(back), listOf("TITLE gui.narrate.button(book.page_button.previous)", "USAGE narration.button.usage.focused"))
        assertEquals(narrate(PageButtonElement(GuiRenderTestUtil.create(), true, false) {})[0], "TITLE gui.narrate.button(book.page_button.next)")
    }

    fun `signing title box narrates its name and text`() {
        val title = EditTextInput(GuiRenderTestUtil.create(), "Tale", EditScreenSpec.TITLE_LENGTH, TextRenderProperties(shadow = false), narration = "book.sign.titlebox")
        assertTrue(title.canFocus)
        assertEquals(narrate(title), listOf("TITLE gui.narrate.editBox(book.sign.titlebox, Tale)"))
    }

    fun `unnamed boxes narrate their text without an empty name`() {
        val page = EditTextInput(GuiRenderTestUtil.create(), "Once upon", EditScreenSpec.PAGE_LENGTH, TextRenderProperties(shadow = false), multiline = true)
        assertEquals(narrate(page), listOf("TITLE Once upon"))
    }
}
