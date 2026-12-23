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
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.LazyGlyph
import org.libreblock.gui.rendering.font.types.TestGlyphAtlas
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType.HexGlyph
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.AnimationFrameEntry
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.SpriteAnimationSpec
import org.libreblock.gui.rendering.textures.atlas.SpriteMetadata
import org.libreblock.gui.rendering.textures.atlas.SpriteTransparency
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.util.KUtil.toResourceLocation
import java.util.IdentityHashMap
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

    @Test
    fun `atlas image shows the current frame`() {
        val id = minecraft("block/fire")
        val sheet = RGBA8Buffer(Vec2i(16, 32)).apply { for (i in 0 until 16) for (j in 0 until 32) setRGBA(i, j, if (j < 16) 0x10 else 0x20, 0, 0, 0xFF) }
        val animation = SpriteAnimationSpec(listOf(AnimationFrameEntry(0, 1), AnimationFrameEntry(1, 1)), 1, 2, false)
        val fire = AtlasSprite(id, id, 0, 0, 16, 16, 0, 16, 16, SpriteMetadata.DEFAULT, SpriteTransparency.OPAQUE, animation, arrayOf(sheet))
        val atlas = BuiltTextureAtlas(TextureAtlasType.BLOCKS, 16, 16, 0, 0, emptyArray(), linkedMapOf(MissingTexture.ID to fire, id to fire), emptyList())
        assertEquals(0x10, TextureDump.compose(atlas).getR(4, 4))
        fire.animationState!!.step()
        assertEquals(0x20, TextureDump.compose(atlas).getR(4, 4))
    }

    @Test
    fun `palette sheet transparent texels are opaque black`() {
        val sheet = RGBA8Buffer(Vec2i(2, 1)).apply { setRGBA(0, 0, 0x40, 0x50, 0x60, 0); setRGBA(1, 0, 0x40, 0x50, 0x60, 0x80) }
        val image = TextureDump.opaque(sheet)
        assertEquals(listOf(0, 0, 0, 0xFF), listOf(image.getR(0, 0), image.getG(0, 0), image.getB(0, 0), image.getA(0, 0)))
        assertEquals(listOf(0x40, 0x50, 0x60, 0x80), listOf(image.getR(1, 0), image.getG(1, 0), image.getB(1, 0), image.getA(1, 0)))
        assertEquals(0, sheet.getA(0, 0))
    }

    private val missing = MissingGlyph.create(null)

    /** The pixels the GPU holds for each page */
    private val gpu = IdentityHashMap<Texture, RGBA8Buffer>()

    private fun colour(): BitmapFontType {
        val buffer = RGBA8Buffer(Vec2i(8)).apply { setRGBA(1, 1, 0x40, 0x50, 0x60, 0xFF) }
        val definition = BitmapFontType.Definition("font/test.png".toResourceLocation(), 8, 7, listOf(intArrayOf('A'.code)))
        val font = BitmapFontType.load(buffer, GlyphAtlas(null), definition, missing)
        for (sheet in font.sheets()) gpu[sheet.texture] = RGBA8Buffer(Vec2i(GlyphAtlas.PAGE_SIZE)).apply { setRGBA(1, 1, 0x40, 0x50, 0x60, 0xFF) }
        return font
    }

    private fun grayscale(): UnihexFontType {
        val glyphs = Int2ObjectOpenHashMap<HexGlyph>()
        UnihexFontType.read("0041:FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF\n".toByteArray(), glyphs)
        // its page comes with the first glyph drawn
        return UnihexFontType.load(glyphs, emptyList(), DynamicGlyphAtlas(TestGlyphAtlas.array()), missing).also { (it['A'.code] as LazyGlyph).texture }
    }

    private fun sheets(vararg providers: FontType) = TextureDump.glyphSheets(FontManager(Font(providers.map { FontProvider(it) }, missing)).sheets()) { gpu[it] }

    @Test
    fun `colour glyph sheet`() {
        val font = colour()
        assertEquals(1, font.sheets().size)
        val sheets = sheets(font)
        assertEquals(listOf(minecraft("default/0")), sheets.keys.toList())
        assertEquals("minecraft_default_0_0.png", "${TextureDump.name(sheets.keys.first())}_0.png")
        val image = TextureDump.opaque(sheets.values.first())
        assertEquals(listOf(0x40, 0x50, 0x60, 0xFF), listOf(image.getR(1, 1), image.getG(1, 1), image.getB(1, 1), image.getA(1, 1)))
        assertEquals(listOf(0, 0, 0, 0xFF), listOf(image.getR(0, 0), image.getG(0, 0), image.getB(0, 0), image.getA(0, 0)))
    }

    /** The sheets are counted in creation order, whatever the order of the providers */
    @Test
    fun `grayscale glyph sheet is skipped and counted`() {
        val grayscale = grayscale()
        val colour = colour()
        assertEquals(listOf(minecraft("default/1")), sheets(grayscale, colour).keys.toList())
        assertEquals(listOf(minecraft("default/1")), sheets(colour, grayscale).keys.toList())
    }

    @Test
    fun `colour sheet without a layer is skipped`() {
        val font = colour()
        gpu.clear()
        assertEquals(emptyMap(), sheets(font))
    }
}
