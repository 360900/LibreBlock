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

package org.libreblock.gui.rendering.util.mesh.builder.quad

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IndexUtilTest {

    @Test
    fun `quads are drawn as 0 1 2 and 2 3 0 of their corners`() {
        assertEquals(listOf(0, 1, 2, 2, 3, 0, 4, 5, 6, 6, 7, 4), IndexUtil.quads(2).toList())
    }

    @Test
    fun `no quads, no indices`() {
        assertEquals(0, IndexUtil.quads(0).size)
    }

    @Test
    fun `texel buffers bind past every unit of uTextures`() {
        val units = TextureUnits(32)
        val allocated = (0 until 32).map { units.allocate() }
        assertEquals(32, units.texelBuffer)
        assertTrue(units.texelBuffer !in allocated)
    }
}
