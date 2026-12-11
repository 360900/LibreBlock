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
package org.libreblock.gui.rendering.textures.atlas

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft

class PalettedSheetsTest {

    @Test
    fun `two images share the first sheet`() {
        val sheets = PalettedSheets()
        val first = sheets.place(64, 32)
        val second = sheets.place(64, 32)
        assertEquals(minecraft("paletted/atlas_0"), first.texture)
        assertEquals(Pair(0, 0), Pair(first.x, first.y))
        assertEquals(minecraft("paletted/atlas_0"), second.texture)
        assertEquals(Pair(64, 0), Pair(second.x, second.y))
        assertEquals(0.25f, second.u(1.0f))
        assertEquals(0.0625f, second.v(1.0f))
    }

    @Test
    fun `full sheet opens a new one`() {
        val sheets = PalettedSheets()
        assertEquals(minecraft("paletted/atlas_0"), sheets.place(512, 512).texture)
        assertEquals(minecraft("paletted/atlas_1"), sheets.place(16, 16).texture)
    }

    @Test
    fun `large image gets its own texture`() {
        val sheets = PalettedSheets()
        val slot = sheets.place(600, 64)
        assertEquals(minecraft("paletted/overflow_0"), slot.texture)
        assertEquals(Pair(600, 64), Pair(slot.textureWidth, slot.textureHeight))
        assertEquals(minecraft("paletted/overflow_1"), sheets.place(64, 513).texture)
    }
}
