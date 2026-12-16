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

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class EditScreenInputTest {

    private class Probe : EditScreen(GuiRenderTestUtil.create()) {
        val keyboard get() = lastInputKeyboard
        override fun layout(width: Int, height: Int, resize: Boolean) = Unit
    }

    fun `sign editor captures text input without a focused line`() {
        assertTrue(SignEditScreen::class.java.allocate().capturesTextInput)
    }

    fun `initial focus follows the global last input type`() {
        val renderer = GuiRenderTestUtil.create()
        val screen = Probe::class.java.allocate()
        screen::guiRenderer.forceSet(renderer)
        assertFalse(screen.keyboard)
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        assertTrue(screen.keyboard)
    }
}
