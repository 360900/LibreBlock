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
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.gui.screen.GuiNineSliceTestCases
import org.libreblock.gui.rendering.gui.gui.screen.GuiNineSliceTestCases.meta
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO

class SpriteLoadingAndAnimationMetaTest {

    @Test
    fun `mcmeta pack priority rule 13`() {
        val png16x32 = encodePng(16, 32) { _, _ -> 0xFFFFFFFF.toInt() }
        val low = InMemoryPack().apply {
            put(minecraft("textures/block/a.png"), png16x32)
            putText(minecraft("textures/block/a.png.mcmeta"), """{"animation":{"frametime":3}}""")
            put(minecraft("textures/block/b.png"), png16x32)
            putText(minecraft("textures/block/b.png.mcmeta"), """{"animation":{"frametime":4}}""")
        }
        val high = InMemoryPack().apply {
            // high provides PNG for a without mcmeta -> low's mcmeta MUST be ignored
            put(minecraft("textures/block/a.png"), png16x32)
            // high provides mcmeta only for b -> applies to low's PNG
            putText(minecraft("textures/block/b.png.mcmeta"), """{"animation":{"frametime":7}}""")
        }
        val stack = PriorityAssetsManager(high, low)

        val spriteA = SpriteLoader.loadSprite(PendingSprite.File(minecraft("block/a"), minecraft("textures/block/a.png")), stack, false)
        assertNotNull(spriteA)
        assertNull(spriteA!!.animation)
        assertEquals(16, spriteA.frameWidth)
        assertEquals(32, spriteA.frameHeight)

        val spriteB = SpriteLoader.loadSprite(PendingSprite.File(minecraft("block/b"), minecraft("textures/block/b.png")), stack, false)
        assertNotNull(spriteB)
        assertNotNull(spriteB!!.animation)
        assertEquals(listOf(AnimationFrameEntry(0, 7), AnimationFrameEntry(1, 7)), spriteB.animation!!.entries)
    }

    /** Running out of memory is no broken image: the load fails as a whole, and nothing loads on behind it. */
    @Test
    fun `running out of memory fails the load instead of dropping the sprite`() {
        val png = encodePng(16, 16) { _, _ -> 0xFFFFFFFF.toInt() }
        val reads = AtomicInteger()
        val pack = object : InMemoryPack() {
            override fun getOrNull(path: ResourceLocation): InputStream? {
                if (path.path.endsWith(".png")) {
                    reads.incrementAndGet()
                    throw OutOfMemoryError("direct buffer memory")
                }
                return super.getOrNull(path)
            }
        }
        val pending = (0 until 2000).map { index -> minecraft("textures/block/$index.png").also { pack.put(it, png) } }.map { PendingSprite.Paletted(it, it, it, it) }
        assertThrows(OutOfMemoryError::class.java) { SpriteLoader.loadAll(pending, pack, false) }
        val ended = reads.get()
        assertTrue(ended < pending.size, "$ended")
        Thread.sleep(50)
        assertEquals(ended, reads.get())
        assertSame(OutOfMemoryError::class.java, assertThrows(Throwable::class.java) { TextureAtlasRegistry.build(pack, 0, TextureFiltering.NONE, 1, 1024) }.javaClass)
    }

    @Test
    fun `running out of memory in an atlas definition is no invalid definition`() {
        val pack = object : InMemoryPack() {
            override fun getOrNull(path: ResourceLocation): InputStream? {
                if (path.path == "atlases/blocks.json") return object : InputStream() {
                    override fun read() = throw OutOfMemoryError("definition")
                }
                return super.getOrNull(path)
            }
        }
        assertThrows(OutOfMemoryError::class.java) { TextureAtlasRegistry.build(pack, 0, TextureFiltering.NONE, 1, 1024) }
    }

    @Test
    fun `an atlas that can not be built names itself, the texture and the cause`() {
        val broken = minecraft("textures/block/broken.png")
        val pack = object : InMemoryPack() {
            override fun getOrNull(path: ResourceLocation): InputStream? {
                if (path == broken) throw IOException("bad sector")
                return super.getOrNull(path)
            }
        }
        pack.put(broken, encodePng(16, 16) { _, _ -> -1 })
        pack.putText(minecraft("atlases/blocks.json"), """{"sources":[{"type":"single","resource":"block/broken"}]}""")
        val message = assertThrows(IllegalStateException::class.java) { TextureAtlasRegistry.build(pack, 0, TextureFiltering.NONE, 1, 1024) }.message!!
        for (part in listOf("Failed to build atlas ${TextureAtlasType.BLOCKS.atlasId}", "minecraft:block/broken", "bad sector")) assertTrue(part in message, message)
    }

    @Test
    fun `invalid mcmeta or gui section behavior rule 14`() {
        val png = encodePng(16, 16) { _, _ -> 0xFFFFFFFF.toInt() }
        val pack = InMemoryPack().apply {
            put(minecraft("textures/bad_json.png"), png)
            putText(minecraft("textures/bad_json.png.mcmeta"), "{not json")
            put(minecraft("textures/bad_gui.png"), png)
            putText(minecraft("textures/bad_gui.png.mcmeta"), """{"gui":{"scaling":{"type":"nine_slice","width":10,"height":10,"border":5}}}""")
            put(minecraft("textures/bad_png.png"), "not a png".toByteArray())
        }
        assertNull(SpriteLoader.loadSprite(PendingSprite.File(minecraft("bad_json"), minecraft("textures/bad_json.png")), pack, false))
        assertNull(SpriteLoader.loadSprite(PendingSprite.File(minecraft("bad_png"), minecraft("textures/bad_png.png")), pack, false))
        // GUI atlas rejects invalid gui section; non-GUI atlas ignores it completely
        assertNull(SpriteLoader.loadSprite(PendingSprite.File(minecraft("bad_gui"), minecraft("textures/bad_gui.png")), pack, readsGuiMeta = true))
        assertNotNull(SpriteLoader.loadSprite(PendingSprite.File(minecraft("bad_gui"), minecraft("textures/bad_gui.png")), pack, readsGuiMeta = false))
    }

    @Test
    fun `sprite texture ignores standalone keys`() {
        val metadata = TextureMetadataParser.parseForSprite("""{"texture":{"mipmap_strategy":"mean","alpha_cutoff_bias":0.25,"blur":"invalid","clamp":"invalid"}}""".toByteArray(), false)
        assertEquals(TextureSectionMeta(mipmapStrategy = MipmapStrategy.MEAN, alphaCutoffBias = 0.25f), metadata.texture)
    }

    @Test
    fun `non-integer frametime is an invalid animation section`() {
        val error = assertThrows(IllegalArgumentException::class.java) { TextureMetadataParser.parseForSprite("""{"animation":{"frametime":2.5}}""".toByteArray(), false) }
        assertEquals("Key 'frametime' must be positive int: 2.5", error.message)
        assertEquals(2, TextureMetadataParser.parseForSprite("""{"animation":{"frametime":2}}""".toByteArray(), false).animation!!.frameTime)
    }

    @Test
    fun `nine slice gui metadata`() {
        for (case in GuiNineSliceTestCases.invalid) {
            assertThrows(IllegalArgumentException::class.java, { TextureMetadataParser.parseForSprite(meta(case.scaling), true) }, case.name)
        }
        for (case in GuiNineSliceTestCases.valid) {
            assertEquals(GuiScaling.NineSlice(case.width, case.height, case.left, case.top, case.right, case.bottom, case.stretchInner), TextureMetadataParser.parseForSprite(meta(case.scaling), true).gui.scaling, case.name)
        }
        assertThrows(IllegalArgumentException::class.java) { GuiScaling.NineSlice(Int.MAX_VALUE, Int.MAX_VALUE, 1073741824, 1, 1073741824, 1) }
        assertThrows(IllegalArgumentException::class.java) { GuiScaling.NineSlice(Int.MAX_VALUE, Int.MAX_VALUE, 1, 1073741824, 1, 1073741824) }
    }

    @Test
    fun `non-rgba png color types decode to 8-bit rgba rule 15`() {
        val rgbImg = BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB).apply {
            setRGB(0, 0, 0x123456)
        }
        val rgbBytes = ByteArrayOutputStream().also { ImageIO.write(rgbImg, "png", it) }.toByteArray()
        val decoded = TextureAssetAccess.decodePngRgba(rgbBytes)
        assertEquals(4, decoded.components)
        assertEquals(0x12, decoded.getR(0, 0))
        assertEquals(0x34, decoded.getG(0, 0))
        assertEquals(0x56, decoded.getB(0, 0))
        assertEquals(0xFF, decoded.getA(0, 0))

        val grayImg = BufferedImage(2, 2, BufferedImage.TYPE_BYTE_GRAY).apply {
            raster.setSample(0, 0, 0, 128)
        }
        val grayBytes = ByteArrayOutputStream().also { ImageIO.write(grayImg, "png", it) }.toByteArray()
        val decodedGray = TextureAssetAccess.decodePngRgba(grayBytes)
        assertEquals(128, decodedGray.getR(0, 0))
        assertEquals(128, decodedGray.getG(0, 0))
        assertEquals(128, decodedGray.getB(0, 0))
        assertEquals(255, decodedGray.getA(0, 0))
    }

    @Test
    fun `animation frame size and cell origins test vectors`() {
        // 16x48 image, animation {} -> 16x16 frames, cells 0, 1, 2 each 1 step
        val png16x48 = encodePng(16, 48) { _, _ -> 0xFFFFFFFF.toInt() }
        val pack = InMemoryPack().apply {
            put(minecraft("textures/a.png"), png16x48)
            putText(minecraft("textures/a.png.mcmeta"), """{"animation":{}}""")
        }
        val spriteA = SpriteLoader.loadSprite(PendingSprite.File(minecraft("a"), minecraft("textures/a.png")), pack, false)!!
        assertEquals(16, spriteA.frameWidth)
        assertEquals(16, spriteA.frameHeight)
        assertEquals(
            listOf(AnimationFrameEntry(0, 1), AnimationFrameEntry(1, 1), AnimationFrameEntry(2, 1)),
            spriteA.animation!!.entries,
        )

        // 32x32 image, width 16 height 16 -> cell origins (0,0), (16,0), (0,16), (16,16)
        val png32x32 = encodePng(32, 32) { _, _ -> 0xFFFFFFFF.toInt() }
        pack.put(minecraft("textures/grid.png"), png32x32)
        pack.putText(minecraft("textures/grid.png.mcmeta"), """{"animation":{"width":16,"height":16}}""")
        val grid = SpriteLoader.loadSprite(PendingSprite.File(minecraft("grid"), minecraft("textures/grid.png")), pack, false)!!
        val anim = grid.animation!!
        assertEquals(4, anim.cellCount)
        assertEquals(Vec2i(0, 0), anim.cellOrigin(0, 16, 16))
        assertEquals(Vec2i(16, 0), anim.cellOrigin(1, 16, 16))
        assertEquals(Vec2i(0, 16), anim.cellOrigin(2, 16, 16))
        assertEquals(Vec2i(16, 16), anim.cellOrigin(3, 16, 16))

        // Only width / only height (rule 16)
        assertEquals(Vec2i(8, 32), SpriteLoader.resolveFrameSize(32, 32, AnimationSectionMeta(width = 8)))
        assertEquals(Vec2i(32, 8), SpriteLoader.resolveFrameSize(32, 32, AnimationSectionMeta(height = 8)))
    }

    @Test
    fun `non-multiple image size dropped test vector`() {
        val png16x40 = encodePng(16, 40) { _, _ -> 0xFFFFFFFF.toInt() }
        val pack = InMemoryPack().apply {
            put(minecraft("textures/bad.png"), png16x40)
            putText(minecraft("textures/bad.png.mcmeta"), """{"animation":{"width":16,"height":16}}""")
        }
        assertNull(SpriteLoader.loadSprite(PendingSprite.File(minecraft("bad"), minecraft("textures/bad.png")), pack, false))
    }

    @Test
    fun `custom frames sequence drops invalid index test vector`() {
        val png16x48 = encodePng(16, 48) { _, _ -> 0xFFFFFFFF.toInt() }
        val pack = InMemoryPack().apply {
            put(minecraft("textures/seq.png"), png16x48)
            putText(minecraft("textures/seq.png.mcmeta"), """{"animation":{"frametime":2,"frames":[2,{"index":0,"time":5},1,7]}}""")
        }
        val sprite = SpriteLoader.loadSprite(PendingSprite.File(minecraft("seq"), minecraft("textures/seq.png")), pack, false)!!
        val entries = sprite.animation!!.entries
        assertEquals(
            listOf(AnimationFrameEntry(2, 2), AnimationFrameEntry(0, 5), AnimationFrameEntry(1, 2)),
            entries,
        )
        assertEquals(9, entries.sumOf { it.time })
    }

    @Test
    fun `non-positive frame time drops only that entry`() {
        val pack = InMemoryPack().apply {
            put(minecraft("textures/zero.png"), encodePng(16, 32) { _, _ -> 0xFFFFFFFF.toInt() })
            putText(minecraft("textures/zero.png.mcmeta"), """{"animation":{"frames":[{"index":0,"time":0},{"index":1,"time":-2},0,1]}}""")
        }
        val sprite = SpriteLoader.loadSprite(PendingSprite.File(minecraft("zero"), minecraft("textures/zero.png")), pack, false)!!
        assertEquals(listOf(AnimationFrameEntry(0, 1), AnimationFrameEntry(1, 1)), sprite.animation!!.entries)
    }

    @Test
    fun `missing paletted texture is skipped`() {
        val pending = PendingSprite.Paletted(
            minecraft("trim"),
            minecraft("textures/missing.png"),
            minecraft("textures/palettes/key.png"),
            minecraft("textures/palettes/target.png"),
        )
        assertNull(SpriteLoader.loadSprite(pending, InMemoryPack(), false))
    }

    @Test
    fun `frame objects and bare indices with frametime`() {
        val pack = InMemoryPack().apply {
            put(minecraft("textures/mixed.png"), encodePng(16, 64) { _, _ -> 0xFFFFFFFF.toInt() })
            putText(minecraft("textures/mixed.png.mcmeta"), """{"animation":{"interpolate":true,"frametime":4,"frames":[{"index":2,"time":2},1,2,3]}}""")
        }
        val sprite = SpriteLoader.loadSprite(PendingSprite.File(minecraft("mixed"), minecraft("textures/mixed.png")), pack, false)!!
        val animation = sprite.animation!!
        assertEquals(listOf(AnimationFrameEntry(2, 2), AnimationFrameEntry(1, 4), AnimationFrameEntry(2, 4), AnimationFrameEntry(3, 4)), animation.entries)
        assertEquals(4, animation.cellCount)
        assertTrue(animation.interpolate)
        assertEquals(Vec2i(16, 16), Vec2i(sprite.frameWidth, sprite.frameHeight))
    }

    @Test
    fun `single entry animation becomes static and flags multi-cell sheet`() {
        val png16x32 = encodePng(16, 32) { _, _ -> 0xFFFFFFFF.toInt() }
        val pack = InMemoryPack().apply {
            put(minecraft("textures/one.png"), png16x32)
            putText(minecraft("textures/one.png.mcmeta"), """{"animation":{"frames":[0]}}""")
        }
        val sprite = SpriteLoader.loadSprite(PendingSprite.File(minecraft("one"), minecraft("textures/one.png")), pack, false)!!
        assertNull(sprite.animation)
        assertEquals(16, sprite.frameWidth)
        assertEquals(16, sprite.frameHeight)
        assertTrue(sprite.hasMismatchedStaticSheet)
    }

    @Test
    fun `palette and villager metadata sections parse cleanly`() {
        val p = TextureMetadataParser.parsePaletteSection("""{"palette":{"base_palette":"minecraft:trim_base"}}""".toByteArray())
        assertEquals(minecraft("trim_base"), p?.basePalette)
        val v = TextureMetadataParser.parseVillagerSection("""{"villager":{"hat":"partial"}}""".toByteArray())
        assertEquals(VillagerHat.PARTIAL, v.hat)
    }

    @Test
    fun `unstitch failure yields missingno copy and ignores mcmeta`() {
        val png = encodePng(16, 32) { _, _ -> 0xFFFFFFFF.toInt() }
        val pack = InMemoryPack().apply {
            put(minecraft("textures/src.png"), png)
            putText(minecraft("textures/src.png.mcmeta"), """{"animation":{}}""")
        }
        val ok = SpriteLoader.loadSprite(
            PendingSprite.UnstitchRegion(minecraft("ok"), minecraft("textures/src.png"), SpriteSource.Unstitch.Region(minecraft("ok"), 0.0, 0.0, 16.0, 32.0), 16.0, 32.0),
            pack,
            false,
        )!!
        assertEquals(minecraft("ok"), ok.id)
        assertNull(ok.animation) // mcmeta ignored
        assertEquals(32, ok.frameHeight)

        val bad = SpriteLoader.loadSprite(
            PendingSprite.UnstitchRegion(minecraft("bad"), minecraft("textures/src.png"), SpriteSource.Unstitch.Region(minecraft("bad"), 0.0, 0.0, 32.0, 32.0), 16.0, 32.0),
            pack,
            false,
        )!!
        assertEquals(MissingTexture.ID, bad.id)
    }
}
