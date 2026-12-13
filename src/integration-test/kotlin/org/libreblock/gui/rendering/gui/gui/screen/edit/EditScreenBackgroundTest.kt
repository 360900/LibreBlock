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

import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertFalse
import org.testng.annotations.Test

@Test(groups = ["gui"])
class EditScreenBackgroundTest {

    /** ui/book-sign-edit statement 1, ui/screens statement 4: in-game interface screens draw only the dark gradient over the world, no menu blur. */
    fun `book, sign and block editors do not blur the world`() {
        for (type in listOf(SignEditScreen::class.java, BookEditScreen::class.java, BookSignScreen::class.java, BookViewScreen::class.java, LecternScreen::class.java, CommandBlockScreen::class.java, StructureBlockScreen::class.java, JigsawScreen::class.java, TestBlockScreen::class.java, TestInstanceScreen::class.java)) {
            assertFalse(type.allocate().menuBlur, type.simpleName)
        }
    }
}
