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
import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream
import javax.imageio.ImageIO

internal open class InMemoryPack(
    private val files: MutableMap<ResourceLocation, ByteArray> = linkedMapOf(),
    private val filter: (ResourceLocation) -> Boolean = { false },
) : AssetsManager {
    override val loaded: Boolean = true
    fun put(id: ResourceLocation, bytes: ByteArray) { files[id] = bytes }
    fun putText(id: ResourceLocation, text: String) { files[id] = text.toByteArray() }
    override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
    override fun getOrNull(path: ResourceLocation): InputStream? = files[path]?.let(::ByteArrayInputStream)
    override fun load(latch: AbstractLatch?) = Unit
    override fun unload() = Unit
    override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path in files) this else null
    override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> =
        files.keys.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) }
    override fun blocksLower(path: ResourceLocation): Boolean = filter(path)
}

internal fun encodePng(width: Int, height: Int, argb: (Int, Int) -> Int): ByteArray {
    val img = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until height) {
        for (x in 0 until width) {
            img.setRGB(x, y, argb(x, y))
        }
    }
    val out = ByteArrayOutputStream()
    ImageIO.write(img, "png", out)
    return out.toByteArray()
}

internal fun encodePng(buffer: RGBA8Buffer): ByteArray = encodePng(buffer.size.x, buffer.size.y) { x, y ->
    (buffer.getA(x, y) shl 24) or (buffer.getR(x, y) shl 16) or (buffer.getG(x, y) shl 8) or buffer.getB(x, y)
}

class AtlasDefinitionsAndSourcesTest {

    @Test
    fun `exactly twelve fixed atlases match table`() {
        assertEquals(12, TextureAtlasType.ALL.size)
        assertEquals(1, TextureAtlasType.ALL.count { it.mipmapped })
        assertTrue(TextureAtlasType.BLOCKS.mipmapped)
        assertEquals(1, TextureAtlasType.ALL.count { it.readsGuiMeta })
        assertTrue(TextureAtlasType.GUI.readsGuiMeta)
        assertEquals(minecraft("textures/atlas/chest.png"), TextureAtlasType.CHESTS.textureId)
        assertEquals(minecraft("textures/atlas/blocks.png"), TextureAtlasType.BLOCKS.textureId)
        assertEquals(minecraft("textures/atlas/items.png"), TextureAtlasType.ITEMS.textureId)
        assertEquals(minecraft("textures/atlas/gui.png"), TextureAtlasType.GUI.textureId)
        assertEquals(minecraft("textures/atlas/celestials.png"), TextureAtlasType.CELESTIALS.textureId)
        assertTrue(TextureAtlasType.isAtlasTexture(minecraft("textures/atlas/chest.png")))
        assertFalse(TextureAtlasType.isAtlasTexture(minecraft("textures/entity/pig/pig.png")))
    }

    @Test
    fun `definitions merge bottom-to-top, respect pack filter and skip invalid files`() {
        val low = InMemoryPack().apply {
            putText(minecraft("atlases/blocks.json"), """{"sources":[{"type":"directory","source":"a","prefix":"a/"}]}""")
        }
        val bad = InMemoryPack().apply {
            putText(minecraft("atlases/blocks.json"), """{"sources":[{"type":"unknown_type"}]}""")
        }
        val high = InMemoryPack().apply {
            putText(minecraft("atlases/blocks.json"), """{"sources":[{"type":"minecraft:single","resource":"minecraft:b"}]}""")
        }
        val stack = PriorityAssetsManager(high, bad, low) // highest first
        val sources = AtlasDefinitionParser.collectSources(stack, TextureAtlasType.BLOCKS)
        assertEquals(2, sources.size)
        assertEquals(SpriteSource.Directory("a", "a/"), sources[0])
        assertEquals(SpriteSource.Single(minecraft("b"), null), sources[1])

        // Filter on high hides low's definition file
        val filteredHigh = InMemoryPack(filter = { it.path == "atlases/blocks.json" }).apply {
            putText(minecraft("atlases/blocks.json"), """{"sources":[{"type":"single","resource":"b"}]}""")
        }
        val filteredStack = PriorityAssetsManager(filteredHigh, low)
        val filteredSources = AtlasDefinitionParser.collectSources(filteredStack, TextureAtlasType.BLOCKS)
        assertEquals(listOf(SpriteSource.Single(minecraft("b"), null)), filteredSources)

        val hiding = InMemoryPack(filter = { it.path == "atlases/blocks.json" })
        assertTrue(AtlasDefinitionParser.collectSources(hiding, TextureAtlasType.BLOCKS, TextureAtlasType.BLOCKS.vanillaSources).isEmpty())
    }

    @Test
    fun `directory, single, filter ordering and later re-add`() {
        val png = encodePng(16, 16) { _, _ -> 0xFFFFFFFF.toInt() }
        val pack = InMemoryPack().apply {
            put(minecraft("textures/block/stone.png"), png)
            put(minecraft("textures/block/dirt.png"), png)
            put(ResourceLocation("mod", "textures/block/ore.png"), png)
        }
        val sources = listOf(
            SpriteSource.Directory("block", "block/"),
            SpriteSource.Filter(namespace = null, path = java.util.regex.Pattern.compile("dirt")),
            SpriteSource.Single(minecraft("block/dirt"), minecraft("block/dirt_again")),
        )
        val pending = SpriteSourceRunner.run(sources, pack)
        assertEquals(
            listOf(ResourceLocation("mod", "block/ore"), minecraft("block/stone"), minecraft("block/dirt_again")),
            pending.keys.toList(),
        )
    }

    @Test
    fun `directory trailing slash or invalid prefix throws failing atlas`() {
        val png = encodePng(16, 16) { _, _ -> 0xFFFFFFFF.toInt() }
        val pack = InMemoryPack().apply { put(minecraft("textures/block/stone.png"), png) }

        assertThrows(IllegalArgumentException::class.java) {
            SpriteSourceRunner.run(listOf(SpriteSource.Directory("block/", "block/")), pack)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SpriteSourceRunner.run(listOf(SpriteSource.Directory("block", "UPPER/")), pack)
        }
    }

    @Test
    fun `filter empty pattern clears all earlier entries but keeps later ones`() {
        val png = encodePng(16, 16) { _, _ -> 0xFFFFFFFF.toInt() }
        val pack = InMemoryPack().apply {
            put(minecraft("textures/a.png"), png)
            put(minecraft("textures/b.png"), png)
        }
        val pending = SpriteSourceRunner.run(
            listOf(
                SpriteSource.Single(minecraft("a"), null),
                SpriteSource.Filter(null, null),
                SpriteSource.Single(minecraft("b"), null),
            ),
            pack,
        )
        assertEquals(setOf(minecraft("b")), pending.keys)
    }

    @Test
    fun `unstitch pixel rectangle test vector`() {
        val region = SpriteSource.Unstitch.Region(minecraft("r"), x = 1.0, y = 0.5, width = 2.0, height = 1.0)
        val rect = SpriteSourceRunner.unstitchRect(64, 32, region, divisorX = 4.0, divisorY = 2.0)
        assertEquals(SpriteSourceRunner.PixelRect(16, 8, 32, 16), rect)

        // Out of bounds returns null
        val oob = SpriteSource.Unstitch.Region(minecraft("bad"), x = 3.0, y = 0.0, width = 2.0, height = 1.0)
        assertNull(SpriteSourceRunner.unstitchRect(64, 32, oob, divisorX = 4.0, divisorY = 2.0))
    }

    @Test
    fun `paletted permutations pixel mapping and size mismatch test vectors`() {
        val base = RGBA8Buffer(Vec2i(5, 1))
        val input = intArrayOf(0xFF101010.toInt(), 0x80202020.toInt(), 0xFF303030.toInt(), 0x00101010, 0x7F404040)
        for (i in input.indices) {
            val c = input[i]
            base.setRGBA(i, 0, (c ushr 16) and 0xFF, (c ushr 8) and 0xFF, c and 0xFF, (c ushr 24) and 0xFF)
        }
        val key = intArrayOf(0xFF101010.toInt(), 0xFF202020.toInt(), 0x00303030)
        val target = intArrayOf(0xFFAA0000.toInt(), 0x80BB0000.toInt(), 0xFFCC0000.toInt())

        val out = SpriteSourceRunner.applyPalette(base, key, target)
        assertNotNull(out)
        val expected = intArrayOf(0xFFAA0000.toInt(), 0x40BB0000, 0xFF303030.toInt(), 0x00101010, 0x7F404040)
        for (i in expected.indices) {
            val actual = (out!!.getA(i, 0) shl 24) or (out.getR(i, 0) shl 16) or (out.getG(i, 0) shl 8) or out.getB(i, 0)
            assertEquals(expected[i], actual, "pixel $i")
        }

        // Size mismatch: key palette 3 pixels, target 4 pixels -> null (dropped)
        assertNull(SpriteSourceRunner.applyPalette(base, key, intArrayOf(1, 2, 3, 4)))
    }
}
