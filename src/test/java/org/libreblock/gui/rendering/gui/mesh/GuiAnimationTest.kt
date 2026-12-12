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
package org.libreblock.gui.rendering.gui.mesh

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Obfuscated glyphs change every time the text is drawn (rendering/text statement 31), so every cache holding them is redrawn each frame */
class GuiAnimationTest {

    @Test
    fun `animated drawing marks every enclosing cache`() {
        val root = GuiAnimation.enter()
        val parent = GuiAnimation.enter()
        val still = GuiAnimation.enter()
        assertFalse(GuiAnimation.leave(still))
        val child = GuiAnimation.enter()
        GuiAnimation.mark()
        assertTrue(GuiAnimation.leave(child))
        assertTrue(GuiAnimation.leave(parent))
        GuiAnimation.leave(root)
    }

    @Test
    fun `a sibling drawn later is not marked`() {
        val root = GuiAnimation.enter()
        val first = GuiAnimation.enter()
        GuiAnimation.mark()
        GuiAnimation.leave(first)
        val second = GuiAnimation.enter()
        assertFalse(GuiAnimation.leave(second))
        assertTrue(GuiAnimation.leave(root))
    }
}
