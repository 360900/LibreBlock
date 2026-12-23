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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer

class MipmapGenerationTest {
    private val id = minecraft("block/test")

    private fun image(width: Int, height: Int, argb: (Int, Int) -> Int) = RGBA8Buffer(Vec2i(width, height)).apply {
        for (y in 0 until height) for (x in 0 until width) argb(x, y).let { setRGBA(x, y, it ushr 16 and 0xFF, it ushr 8 and 0xFF, it and 0xFF, it ushr 24) }
    }

    private fun RGBA8Buffer.argb(x: Int, y: Int) = (getA(x, y) shl 24) or (getR(x, y) shl 16) or (getG(x, y) shl 8) or getB(x, y)

    @Test
    fun `linear and sRGB tables`() {
        val t = MipmapGenerator.T
        assertEquals(listOf(0, 0, 1, 3, 221, 1023), listOf(t[0], t[1], t[2], t[10], t[128], t[255]))
        val s = MipmapGenerator.S
        assertEquals(listOf(0, 3, 128, 187, 255), listOf(s[0], s[1], s[221], s[511], s[1023]))
    }

    @Test
    fun `mean of black and white`() {
        val sheet = image(2, 2) { _, y -> if (y == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val level = MipmapGenerator.generate(id, sheet, 1, MipmapStrategy.MEAN)[1]
        assertEquals(0xFFBBBBBB.toInt(), level.argb(0, 0))
    }

    @Test
    fun `level 0 is only copied when its texels change`() {
        val opaque = image(2, 2) { _, _ -> 0xFF204060.toInt() }
        assertSame(opaque, MipmapGenerator.generate(id, opaque, 1)[0])
        val cutout = image(2, 1) { x, _ -> if (x == 0) 0xFFFF0000.toInt() else 0x00FFFFFF }
        assertSame(cutout, MipmapGenerator.generate(minecraft("item/test"), cutout, 0)[0])
        assertEquals(0x00FF0000, MipmapGenerator.generate(id, cutout, 0)[0].argb(1, 0))
        assertEquals(0x00FFFFFF, cutout.argb(1, 0))
    }

    @Test
    fun `mean of small red values`() {
        assertEquals(0, MipmapGenerator.generate(id, image(2, 2) { _, _ -> 0xFF010000.toInt() }, 1, MipmapStrategy.MEAN)[1].getR(0, 0))
        assertEquals(3, MipmapGenerator.generate(id, image(2, 2) { _, _ -> 0xFF020000.toInt() }, 1, MipmapStrategy.MEAN)[1].getR(0, 0))
    }

    @Test
    fun `cutout of one opaque texel`() {
        val sheet = image(2, 2) { x, y -> if (x == 0 && y == 0) 0xFFFFFFFF.toInt() else 0x00FFFFFF }
        val chain = MipmapGenerator.generate(id, sheet, 1, MipmapStrategy.CUTOUT)
        assertEquals(3.0f / 16.0f, MipmapGenerator.coverage(chain[0], 1.0f, 0.5f))
        assertEquals(Float.NaN, MipmapGenerator.coverage(chain[1], 1.0f, 0.5f))
        assertEquals(0x45FFFFFF, chain[1].argb(0, 0))
    }

    @Test
    fun `cutout checkerboard keeps scale 1`() {
        val sheet = image(4, 4) { x, y -> if ((x + y) % 2 == 0) 0xFFFFFFFF.toInt() else 0x00FFFFFF }
        assertEquals(0.5f, MipmapGenerator.coverage(sheet, 1.0f, 0.5f))
        val chain = MipmapGenerator.generate(id, sheet, 2, MipmapStrategy.AUTO)
        assertEquals(133, chain[1].getA(0, 0))
        assertEquals(133, chain[1].getA(1, 1))
        assertEquals(139, chain[2].getA(0, 0))
    }

    @Test
    fun `dark cutout averages contributing texels`() {
        val sheet = image(2, 2) { _, y -> if (y == 0) 0xFFFFFFFF.toInt() else 0x00FFFFFF }
        assertEquals(0xC1BBBBBB.toInt(), MipmapGenerator.generate(id, sheet, 1, MipmapStrategy.DARK_CUTOUT)[1].argb(0, 0))
    }

    @Test
    fun `solidify spreads the nearest seed`() {
        val sheet = image(3, 1) { x, _ -> intArrayOf(0xFFFF0000.toInt(), 0x00000000, 0xFF0000FF.toInt())[x] }
        assertEquals(0x00FF0000, MipmapGenerator.generate(id, sheet, 0, MipmapStrategy.CUTOUT)[0].argb(1, 0))
        assertEquals(0x00000000, MipmapGenerator.generate(minecraft("item/test"), sheet, 0, MipmapStrategy.CUTOUT)[0].argb(1, 0))
    }

    @Test
    fun `dark fill uses three quarters of the darkest texel`() {
        val sheet = image(2, 1) { x, _ -> if (x == 0) 0xFF204060.toInt() else 0x00FFFFFF }
        assertEquals(0x00183048, MipmapGenerator.generate(id, sheet, 0, MipmapStrategy.DARK_CUTOUT)[0].argb(1, 0))
        val empty = image(2, 2) { _, _ -> 0 }
        val filled = MipmapGenerator.generate(id, empty, 0, MipmapStrategy.DARK_CUTOUT)[0]
        for (y in 0 until 2) for (x in 0 until 2) assertEquals(0x00BFBFBF, filled.argb(x, y))
    }

    @Test
    fun `auto resolves by alpha 0`() {
        assertEquals(MipmapStrategy.CUTOUT, MipmapGenerator.resolveStrategy(image(1, 1) { _, _ -> 0 }, MipmapStrategy.AUTO))
        assertEquals(MipmapStrategy.MEAN, MipmapGenerator.resolveStrategy(image(1, 1) { _, _ -> 0x01000000 }, MipmapStrategy.AUTO))
    }

    @Test
    fun `world border mip level`() {
        assertEquals(3, MipmapGenerator.level(24, 24, 4))
        assertEquals(4, MipmapGenerator.level(256, 256, 4))
    }
}
