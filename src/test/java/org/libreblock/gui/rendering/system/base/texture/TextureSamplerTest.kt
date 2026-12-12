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
