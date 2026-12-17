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
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.minecraft

class MissingTextureAndLookupTest {
    private val white = encodePng(16, 16) { _, _ -> 0xFFFFFFFF.toInt() }

    private fun registry(): TextureAtlasRegistry {
        val pack = InMemoryPack().apply {
            put(minecraft("textures/block/stone.png"), white)
            put(minecraft("textures/item/stick.png"), white)
            put(minecraft("textures/trims/items/helmet_trim.png"), white)
            put(minecraft("textures/palettes/trim_base.png"), encodePng(2, 1) { x, _ -> if (x == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() })
            put(minecraft("textures/palettes/trim/amethyst.png"), encodePng(2, 1) { _, _ -> 0xFF9A5CC6.toInt() })
            put(minecraft("textures/gui/sprites/widget/button.png"), encodePng(200, 20) { _, _ -> 0xFFFFFFFF.toInt() })
            putText(minecraft("textures/gui/sprites/widget/button.png.mcmeta"), """{"gui":{"scaling":{"type":"nine_slice","width":200,"height":20,"border":3}}}""")
        }
        return TextureAtlasRegistry.build(pack, 4, TextureFiltering.NONE, 2, 16384)
    }

    @Test
    fun `missing image texels`() {
        val image = MissingTexture.createImage()
        val black = 0xFF000000.toInt()
        val magenta = 0xFFF800F8.toInt()
        val texels = listOf(0 to 0, 8 to 0, 0 to 8, 8 to 8, 15 to 0, 7 to 7).map { (x, y) -> (image.getA(x, y) shl 24) or (image.getR(x, y) shl 16) or (image.getG(x, y) shl 8) or image.getB(x, y) }
        assertEquals(listOf(black, magenta, magenta, black, magenta, black), texels)
    }

    @Test
    fun `every atlas holds the missing sprite and returns it for unknown ids`() {
        val registry = registry()
        assertEquals(TextureAtlasType.ALL.size, registry.atlases.size)
        for (atlas in registry.atlases.values) {
            assertEquals(MissingTexture.ID, atlas.missingSprite.id)
            assertEquals(MipmapStrategy.AUTO, atlas.missingSprite.metadata.texture.mipmapStrategy)
            assertSame(atlas.missingSprite, atlas[minecraft("block/unknown")])
        }
    }

    @Test
    fun `model textures look in items then blocks`() {
        val registry = registry()
        assertSame(registry[TextureAtlasType.ITEMS]!![minecraft("item/stick")], registry.model(minecraft("item/stick")))
        assertSame(registry[TextureAtlasType.BLOCKS]!![minecraft("block/stone")], registry.model(minecraft("block/stone")))
        assertNull(registry.model(minecraft("entity/pig/pig")))
        assertNull(registry.model(MissingTexture.ID))
    }

    @Test
    fun `sprite lookups use source ids`() {
        val registry = registry()
        val blocks = registry[TextureAtlasType.BLOCKS]!!
        val items = registry[TextureAtlasType.ITEMS]!!
        assertNotNull(blocks[minecraft("block/stone")])
        assertNotNull(registry[TextureAtlasType.GUI]!![minecraft("widget/button")])
        assertNotNull(items[minecraft("trims/items/helmet_trim_amethyst")])
        assertNull(items.sprites[minecraft("trims/items/helmet_trim_copper")])
        assertEquals(minecraft("textures/missingno.png"), registry.missing?.file)
    }

    @Test
    fun `gui atlas reads the gui section`() {
        val sprite = registry()[TextureAtlasType.GUI]!![minecraft("widget/button")]
        assertEquals(GuiScaling.NineSlice(200, 20, 3, 3, 3, 3), sprite.metadata.gui.scaling)
    }

    @Test
    fun `text sprite objects`() {
        val atlases = registry().atlases
        assertEquals(TextureLookups.TextSpriteResolution.MissingGlyph, TextureLookups.resolveTextSprite(atlases, minecraft("unknown"), minecraft("block/stone")))
        val sprite = TextureLookups.resolveTextSprite(atlases, spriteId = minecraft("block/nope")) as TextureLookups.TextSpriteResolution.Sprite
        assertEquals(TextureAtlasType.BLOCKS, sprite.atlas)
        assertEquals(MissingTexture.ID, sprite.sprite.id)
    }
}
