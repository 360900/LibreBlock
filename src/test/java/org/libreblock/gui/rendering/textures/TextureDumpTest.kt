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

package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.SpriteMetadata
import org.libreblock.gui.rendering.textures.atlas.SpriteTransparency
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import kotlin.test.assertEquals

/** Part 4 of spec other/gaps-9: the F3 + S texture dump. */
class TextureDumpTest {

    private fun sprite(id: ResourceLocation, x: Int, y: Int, size: Int = 16, padding: Int = 0, color: Int = 0) = AtlasSprite(
        id, id, x, y, size, size, padding, 64, 64, SpriteMetadata.DEFAULT, SpriteTransparency.OPAQUE, null,
        arrayOf(RGBA8Buffer(Vec2i(size)).apply { for (i in 0 until size) for (j in 0 until size) setRGBA(i, j, color shr 24 and 0xFF, color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF) }),
    )

    @Test
    fun `file names`() {
        assertEquals("minecraft_textures_atlas_blocks.png", TextureDump.name(TextureAtlasType.BLOCKS.textureId))
        assertEquals("minecraft_default_0", TextureDump.name(minecraft("default/0")))
        assertEquals("minecraft_paletted_atlas_0", TextureDump.name(minecraft("paletted/atlas_0")))
        assertEquals(12, TextureAtlasType.ALL.size)
    }

    @Test
    fun `sprite list order`() {
        val sprites = listOf(sprite(minecraft("block/b"), 0, 0), sprite(ResourceLocation("other", "block/a"), 16, 0), sprite(minecraft("block/a"), 32, 0))
        assertEquals(listOf("minecraft:block/a", "other:block/a", "minecraft:block/b"), TextureDump.spriteList(sprites, "\n").lines().filter { it.isNotEmpty() }.map { it.substringBefore('\t') })
    }

    @Test
    fun `sprite list line`() {
        assertEquals("minecraft:block/stone\tx=0\ty=16\tw=16\th=16\n", TextureDump.spriteList(listOf(sprite(minecraft("block/stone"), 0, 16)), "\n"))
        assertEquals("minecraft:block/dirt\tx=2\ty=18\tw=16\th=16\r\n", TextureDump.spriteList(listOf(sprite(minecraft("block/dirt"), 0, 16, padding = 2)), "\r\n"))
    }

    @Test
    fun `atlas image`() {
        val stone = sprite(minecraft("block/stone"), 16, 0, color = 0x112233FF)
        val missing = sprite(MissingTexture.ID, 0, 0, color = 0xFF00FFFF.toInt())
        val atlas = BuiltTextureAtlas(TextureAtlasType.BLOCKS, 64, 64, 0, 0, emptyArray(), linkedMapOf(MissingTexture.ID to missing, stone.id to stone), emptyList())
        val image = TextureDump.compose(atlas)
        assertEquals(Vec2i(64, 64), image.size)
        assertEquals(0x11, image.getR(20, 4))
        assertEquals(0xFF, image.getR(4, 4))
        assertEquals(0, image.getA(40, 40))
    }
}
