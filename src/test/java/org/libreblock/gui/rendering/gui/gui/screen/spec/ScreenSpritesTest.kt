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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.GuiNineSliceTestCases
import org.libreblock.gui.rendering.gui.gui.screen.GuiNineSliceTestCases.meta

class ScreenSpritesTest {
    @Test
    fun `invalid nine slice sidecar metadata is rejected rule 246`() {
        // Spec rendering/textures rule 246 and ui/widgets statement 25: invalid scaling must not become nine-slice (Stretch fallback).
        for (case in GuiNineSliceTestCases.invalid) {
            assertNull(ScreenSprites.parseNineSlice(meta(case.scaling)), case.name)
        }
    }

    @Test
    fun `valid scalar and object nine slice sidecar metadata is parsed rule 246`() {
        for (case in GuiNineSliceTestCases.valid) {
            assertEquals(
                ScreenSprites.NineSlice(case.width, case.height, case.left, case.top, case.right, case.bottom, case.stretchInner),
                ScreenSprites.parseNineSlice(meta(case.scaling)),
                case.name,
            )
        }
    }
}
