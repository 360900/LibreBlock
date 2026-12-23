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

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.junit.jupiter.api.Test
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import java.io.File
import kotlin.test.assertEquals

class ContainerEditBoxTest {

    private fun box(value: String) = ContainerEditBox(103, 12, 50, GlyphWidths { 6f }) { 0L }.apply { model.setValue(value) }

    @Test
    fun `a double click selects the word around the pressed index`() {
        val box = box("ab cd ef")
        box.press(26.0, shift = false, count = 2)
        assertEquals(Pair(3, 6), Pair(box.model.anchor, box.model.cursor))
    }

    @Test
    fun `copy, cut and paste use the system clipboard`() {
        var clipboard: String? = "new"
        val previous = SystemUtil.api
        SystemUtil.api = object : SystemAPI {
            override fun openFile(file: File) = Unit
            override fun openURL(url: String) = Unit
            override fun getClipboard() = clipboard
            override fun setClipboard(data: String) { clipboard = data }
        }
        try {
            val box = box("old")
            val control = ContainerInput.Modifiers(control = true)
            fun key(key: KeyCodes) = box.key(key, false, control, key, false)
            box.model.setFocused(true)
            key(KeyCodes.KEY_A)
            key(KeyCodes.KEY_V)
            assertEquals("new", box.value)
            key(KeyCodes.KEY_A)
            key(KeyCodes.KEY_C)
            key(KeyCodes.KEY_V)
            key(KeyCodes.KEY_V)
            assertEquals("newnew", box.value)
            key(KeyCodes.KEY_A)
            key(KeyCodes.KEY_X)
            assertEquals(Pair("", "newnew"), Pair(box.value, clipboard))
            clipboard = null
            key(KeyCodes.KEY_V)
            assertEquals("", box.value)
        } finally {
            SystemUtil.api = previous
        }
    }

    @Test
    fun `a drag extends the selection until the release`() {
        val box = box("abcdef")
        box.press(7.0, shift = false, count = 1)
        assertEquals(1, box.model.cursor)
        box.drag(25.0)
        assertEquals(Pair(1, 4), Pair(box.model.anchor, box.model.cursor))
        box.release()
        box.drag(35.0)
        assertEquals(4, box.model.cursor)
    }
}
