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

class GuiSpritesTest {

    private fun GuiQuad.rect() = listOf(x0, y0, x1 - x0, y1 - y0).map { it.toInt() }

    @Test
    fun `nine slice with tiled middle`() {
        val quads = GuiSprites.quads(GuiScaling.NineSlice(200, 20, 3, 3, 3, 3), 10, 10, 150, 20)
        assertEquals(listOf(listOf(10, 10, 3, 20), listOf(13, 10, 144, 20), listOf(157, 10, 3, 20)), quads.map { it.rect() })
        assertEquals(0.0f, quads[0].u0)
        assertEquals(3.0f / 200, quads[0].u1)
        assertEquals(3.0f / 200, quads[1].u0)
        assertEquals(3.0f / 200 + (144.0f / 194) * (197.0f / 200 - 3.0f / 200), quads[1].u1, 1.0e-6f)
        assertEquals(197.0f / 200, quads[2].u0)
        assertEquals(1.0f, quads[2].u1)
    }

    @Test
    fun `nine slice narrower than its borders`() {
        val quads = GuiSprites.quads(GuiScaling.NineSlice(16, 16, 4, 4, 4, 4, stretchInner = true), 0, 0, 8, 40)
        assertEquals(
            listOf(listOf(0, 0, 4, 4), listOf(4, 0, 4, 4), listOf(0, 36, 4, 4), listOf(4, 36, 4, 4), listOf(0, 4, 4, 32), listOf(4, 4, 4, 32)),
            quads.map { it.rect() },
        )
        val sources = quads.map { listOf(it.u0 * 16, it.v0 * 16, it.u1 * 16, it.v1 * 16).map(Float::toInt) }
        assertEquals(listOf(listOf(0, 0, 4, 4), listOf(12, 0, 16, 4), listOf(0, 12, 4, 16), listOf(12, 12, 16, 16), listOf(0, 4, 4, 12), listOf(12, 4, 16, 12)), sources)
    }

    @Test
    fun `nine slice odd width`() {
        val quads = GuiSprites.quads(GuiScaling.NineSlice(20, 20, 3, 3, 3, 3), 0, 0, 5, 20)
        assertEquals(listOf(listOf(0, 0, 2, 20), listOf(2, 0, 1, 20), listOf(3, 0, 2, 20)), quads.map { it.rect() })
    }

    @Test
    fun `tile columns then rows`() {
        val quads = GuiSprites.quads(GuiScaling.Tile(16, 16), 0, 0, 40, 20)
        assertEquals(
            listOf(listOf(0, 0, 16, 16), listOf(0, 16, 16, 4), listOf(16, 0, 16, 16), listOf(16, 16, 16, 4), listOf(32, 0, 8, 16), listOf(32, 16, 8, 4)),
            quads.map { it.rect() },
        )
        assertEquals(0.25f, quads[1].v1)
        assertEquals(0.5f, quads[4].u1)
        assertEquals(listOf(0.5f, 0.25f), listOf(quads[5].u1, quads[5].v1))
        assertEquals(emptyList<GuiQuad>(), GuiSprites.quads(GuiScaling.Tile(16, 16), 0, 0, 0, 20))
    }

    @Test
    fun `stretch`() {
        assertEquals(listOf(GuiQuad(1.0f, 2.0f, 11.0f, 7.0f, 0.0f, 0.0f, 1.0f, 1.0f)), GuiSprites.quads(GuiScaling.Stretch, 1, 2, 10, 5))
        assertEquals(emptyList<GuiQuad>(), GuiSprites.quads(GuiScaling.Stretch, 1, 2, 0, 5))
    }

    @Test
    fun `stretch sprite part`() {
        val quad = GuiSprites.part(GuiScaling.Stretch, 20, 10, 5, 0, 0, 0, 10, 10).single()
        assertEquals(0.25f, quad.u0)
        assertEquals(0.75f, quad.u1)
    }

    @Test
    fun `tiled sprite part is the clipped whole sprite`() {
        val quads = GuiSprites.part(GuiScaling.Tile(8, 8), 16, 8, 4, 0, 10, 0, 8, 8)
        assertEquals(listOf(listOf(10, 0, 4, 8), listOf(14, 0, 4, 8)), quads.map { it.rect() })
        assertEquals(listOf(0.5f, 1.0f), listOf(quads[0].u0, quads[0].u1))
        assertEquals(listOf(0.0f, 0.5f), listOf(quads[1].u0, quads[1].u1))
    }

    @Test
    fun `tooltip style sprites`() {
        assertEquals(Pair(minecraft("tooltip/x_background"), minecraft("tooltip/x_frame")), GuiSprites.tooltip(minecraft("x")))
    }
}
