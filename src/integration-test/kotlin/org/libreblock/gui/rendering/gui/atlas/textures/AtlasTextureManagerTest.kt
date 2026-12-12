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

package org.libreblock.gui.rendering.gui.atlas.textures

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["atlas", "gui"])
class AtlasTextureManagerTest {

    private fun create(): AtlasTextureManager {
        val context = RenderContext::class.java.allocate()

        return AtlasTextureManager(context)
    }

    fun construct() {
        create()
    }

    private fun createTexture(size: Vec2i): TextureBuffer {
        val buffer = RGBA8Buffer(size)
        for (index in 0 until buffer.data.limit()) {
            buffer.data.put(0xFF.toByte())
        }

        for (y in 0 until size.y) {
            for (x in 0 until size.x) {
                val offset = ((size.x * y) + x) * 4
                buffer.data.put(offset, (x + 1).toByte())
            }
        }

        return buffer
    }

    private fun AtlasTexture.getR(x: Int, y: Int): Int {
        return buffer.getR(x, y)
    }

    fun `copy simple texture to atlas texture`() {
        val texture = AtlasTexture(Vec2i(16, 16))
        val source = createTexture(Vec2i(4, 4))
        texture.put(Vec2i(1, 1), source, Vec2i(1, 1), Vec2i(3, 3))

        assertEquals(texture.getR(0, 0), 0x00)
        assertEquals(texture.getR(1, 0), 0x00)
        assertEquals(texture.getR(2, 0), 0x00)
        assertEquals(texture.getR(3, 0), 0x00)
        assertEquals(texture.getR(4, 0), 0x00)

        assertEquals(texture.getR(0, 1), 0x00)
        assertEquals(texture.getR(1, 1), 0x02)
        assertEquals(texture.getR(2, 1), 0x03)
        assertEquals(texture.getR(3, 1), 0x04)
        assertEquals(texture.getR(4, 1), 0x00)

        assertEquals(texture.getR(0, 2), 0x00)
        assertEquals(texture.getR(1, 2), 0x02)
        assertEquals(texture.getR(2, 2), 0x03)
        assertEquals(texture.getR(3, 2), 0x04)
        assertEquals(texture.getR(4, 2), 0x00)

        assertEquals(texture.getR(0, 3), 0x00)
        assertEquals(texture.getR(1, 3), 0x02)
        assertEquals(texture.getR(2, 3), 0x03)
        assertEquals(texture.getR(3, 3), 0x04)
        assertEquals(texture.getR(4, 3), 0x00)

        assertEquals(texture.getR(0, 4), 0x00)
        assertEquals(texture.getR(1, 4), 0x00)
        assertEquals(texture.getR(2, 4), 0x00)
        assertEquals(texture.getR(3, 4), 0x00)
        assertEquals(texture.getR(4, 4), 0x00)
    }

    fun `image smaller than declared maps in proportion`() {
        assertEquals(AtlasTextureManager.region(Vec2i(32, 32), Vec2i(0, 0), Vec2i(120, 32), Vec2i(120, 32)), Pair(Vec2i(0, 0), Vec2i(32, 32)))
        assertEquals(AtlasTextureManager.region(Vec2i(64, 64), Vec2i(0, 0), Vec2i(18, 18), Vec2i(32, 32)), Pair(Vec2i(0, 0), Vec2i(36, 36)))
        assertEquals(AtlasTextureManager.region(Vec2i(512, 256), Vec2i(256, 0), Vec2i(512, 256), Vec2i(512, 256)), Pair(Vec2i(256, 0), Vec2i(256, 256)))
    }

    fun `missing texture is generated when no pack has it`() {
        val part = create().add(MissingTexture.TEXTURE, MemoryAssetsManager(), Vec2i(0, 0), Vec2i(16, 16), Vec2i(16, 16))
        assertEquals(part.size, Vec2i(16, 16))
        val buffer = (part.texture as Texture).loader.unsafeCast<MemoryLoader>().loader()
        assertEquals(buffer.getRGBA(0, 0), RGBAColor(0x00, 0x00, 0x00, 0xFF))
        assertEquals(buffer.getRGBA(8, 0), RGBAColor(0xF8, 0x00, 0xF8, 0xFF))
        assertEquals(buffer.getRGBA(0, 8), RGBAColor(0xF8, 0x00, 0xF8, 0xFF))
        assertEquals(buffer.getRGBA(15, 15), RGBAColor(0x00, 0x00, 0x00, 0xFF))
    }
}
