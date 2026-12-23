/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.base.texture

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.base.texture.TextureSampler.Addressing
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.textures.atlas.TextureSectionMeta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** rendering/textures rules 53 to 56 */
class TextureSamplerTest {

    @Test
    fun `blur gives linear filtering and repeat addressing`() {
        val sampler = TextureSampler.of(TextureSectionMeta(blur = true, clamp = false))
        assertTrue(sampler.linear)
        assertEquals(Addressing.REPEAT, sampler.addressing)
        assertEquals(ShaderTextureIds.LINEAR, sampler.flags)
    }

    @Test
    fun `clamp gives clamp to edge addressing with nearest filtering`() {
        val sampler = TextureSampler.of(TextureSectionMeta(clamp = true))
        assertFalse(sampler.linear)
        assertEquals(ShaderTextureIds.CLAMP, sampler.flags)
        assertEquals(ShaderTextureIds.LINEAR or ShaderTextureIds.CLAMP, TextureSampler.of(TextureSectionMeta(blur = true, clamp = true)).flags)
    }

    @Test
    fun `missing image and plain standalone textures are nearest and repeat`() {
        assertEquals(TextureSampler.STANDALONE, TextureSampler.of(TextureSectionMeta.DEFAULT))
        assertEquals(0, TextureSampler.STANDALONE.flags)
    }

    @Test
    fun `gui atlas sprites are nearest and clamp to edge, other sprites keep the plain sampler`() {
        assertEquals(TextureSampler(linear = false, addressing = Addressing.CLAMP), TextureSampler.GUI)
        assertEquals(ShaderTextureIds.CLAMP, TextureSampler.GUI.flags)
        assertEquals(0, TextureSampler.SPRITE.flags)
    }

    private fun image() = RGBA8Buffer(Vec2i(2, 1)).apply {
        setRGBA(0, 0, 255, 0, 0, 255)
        setRGBA(1, 0, 0, 0, 255, 128)
    }

    private fun RGBA8Buffer.row(y: Int) = (0 until size.x).map { if (getR(it, y) == 255) "r" else "b${getA(it, y)}" }

    @Test
    fun `repeat fills the layer with copies`() {
        val layer = TextureSampler.STANDALONE.fill(image(), 4) as RGBA8Buffer
        assertEquals(Vec2i(4, 4), layer.size)
        for (y in 0 until 4) assertEquals(listOf("r", "b128", "r", "b128"), layer.row(y))
    }

    @Test
    fun `clamp continues the edge texels`() {
        val layer = TextureSampler.GUI.fill(image(), 4) as RGBA8Buffer
        for (y in 0 until 4) assertEquals(listOf("r", "b128", "b128", "b128"), layer.row(y))
    }

    @Test
    fun `sprites and full layers are uploaded as they are`() {
        val image = image()
        assertSame(image, TextureSampler.SPRITE.fill(image, 4))
        val full = RGBA8Buffer(Vec2i(4, 4))
        assertSame(full, TextureSampler.STANDALONE.fill(full, 4))
    }

    @Test
    fun `padding repeats the edge texels of a sprite up to the layer edge`() {
        val padded = TextureSampler.SPRITE.fill(image(), 8, 1) as RGBA8Buffer
        assertEquals(Vec2i(3, 2), padded.size)
        for (y in 0 until 2) assertEquals(listOf("r", "b128", "b128"), padded.row(y))
        assertEquals(Vec2i(4, 4), TextureSampler.SPRITE.fill(image(), 4, 16).size)
    }

    private fun strip(width: Int) = RGBA8Buffer(Vec2i(width, 1)).apply { for (x in 0 until width) setRGBA(x, 0, x + 1, 0, 0, 255) }

    @Test
    fun `only a repeating texture whose copies miss the layer edge wraps at its own edge`() {
        val repeat = TextureSampler.STANDALONE
        assertTrue(repeat.wraps(3, 1, 4))
        assertTrue(repeat.wraps(200, 20, 256))
        assertTrue(repeat.wraps(16, 48, 64))
        assertFalse(repeat.wraps(2, 1, 4))
        assertFalse(repeat.wraps(32, 2, 32))
        assertFalse(repeat.wraps(64, 64, 64))
        assertFalse(repeat.wraps(300, 20, 256))
        assertFalse(TextureSampler.GUI.wraps(3, 1, 4))
        assertFalse(TextureSampler.SPRITE.wraps(3, 1, 4))

        assertEquals(ShaderTextureIds.WRAP, repeat.flags(3, 1, 4))
        assertEquals(0, repeat.flags(2, 1, 4))
        assertEquals(ShaderTextureIds.LINEAR or ShaderTextureIds.WRAP, TextureSampler(linear = true, addressing = Addressing.REPEAT).flags(200, 20, 256))
        assertEquals(ShaderTextureIds.CLAMP, TextureSampler.GUI.flags(3, 1, 4))
    }

    /** texture.glsl: the texel the shaders read for the layer coordinate [x], wrapped at the size the layer's last texel holds */
    private fun RGBA8Buffer.wrapped(x: Int): Int {
        val last = size.x - 1
        val period = getR(last, last) * 256 + getG(last, last)
        assertEquals(1, getB(last, last) * 256 + getA(last, last))
        return getR(Math.floorMod(x, period), 0)
    }

    @Test
    fun `a texture that is no power of two repeats at its own edge`() {
        val layer = TextureSampler.STANDALONE.fill(strip(3), 4) as RGBA8Buffer
        assertEquals(listOf(1, 2, 3, 1), (0 until 4).map { layer.getR(it, 0) })
        assertEquals(listOf(0, 3, 0, 1), listOf(layer.getR(3, 3), layer.getG(3, 3), layer.getB(3, 3), layer.getA(3, 3)))
        // u from -1 to 3 in texture widths: the layer alone would wrap after 4 texels, the texture repeats every 3
        assertEquals(listOf(1, 2, 3, 1, 2, 3, 1, 2, 3, 1, 2, 3), (-3 until 9).map { layer.wrapped(it) })

        val wide = TextureSampler.STANDALONE.fill(RGBA8Buffer(Vec2i(300, 500)), 512) as RGBA8Buffer
        assertEquals(listOf(1, 44, 1, 244), listOf(wide.getR(511, 511), wide.getG(511, 511), wide.getB(511, 511), wide.getA(511, 511)))
    }

    @Test
    fun `shader ids carry the own edge wrapping into the handle`() {
        val id = ShaderTextureIds.of(3, 5, ShaderTextureIds.WRAP or ShaderTextureIds.LINEAR)
        assertEquals(3 or ShaderTextureIds.WRAP or ShaderTextureIds.LINEAR, ShaderTextureIds.handle(id))
        assertEquals(5, ShaderTextureIds.layer(id))
        assertEquals(0, id and (ShaderTextureIds.BLEND_MASK or ShaderTextureIds.FLAT or 0x1F))
        assertTrue(Float.fromBits(ShaderTextureIds.of(31, ShaderTextureIds.MAX_LAYERS - 1, ShaderTextureIds.HANDLE_MASK)).isFinite())
    }

    @Test
    fun `shader ids carry array, layer and sampler flags`() {
        val id = ShaderTextureIds.of(31, ShaderTextureIds.MAX_LAYERS - 1, ShaderTextureIds.LINEAR or ShaderTextureIds.CLAMP or 0x1F)
        assertEquals(31, ShaderTextureIds.array(id))
        assertEquals(ShaderTextureIds.MAX_LAYERS - 1, ShaderTextureIds.layer(id))
        assertEquals(ShaderTextureIds.SAMPLER_MASK, ShaderTextureIds.flags(id))
        assertEquals(0, id and 0x1F, "glint bits stay free")
        assertEquals(32, ShaderTextureIds.MAX_ARRAYS)
        assertFailsWith<IllegalArgumentException> { ShaderTextureIds.of(32, 0) }
        assertFailsWith<IllegalArgumentException> { ShaderTextureIds.of(0, ShaderTextureIds.MAX_LAYERS) }
    }

    @Test
    fun `shader ids stay finite floats`() {
        for (array in 0 until ShaderTextureIds.MAX_ARRAYS) {
            val id = ShaderTextureIds.of(array, ShaderTextureIds.MAX_LAYERS - 1, ShaderTextureIds.SAMPLER_MASK) or ShaderTextureIds.BLEND_MASK or 0x1F
            assertTrue(Float.fromBits(id).isFinite(), "array $array")
        }
    }
}
