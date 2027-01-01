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
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.pack.PackMemoryError
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import java.io.IOException
import java.nio.ByteBuffer

class TextureMemoryTest {
    private var used = 0L
    private var garbage = 0L
    private var collections = 0
    private var releases = 0
    private var dropped = false

    private fun memory(limit: Long, freed: Long = 0L) = TextureMemory(limit, { used }, { collections++; used -= garbage; garbage = 0L }, { dropped }) { releases++; garbage += freed }

    /** Running out of memory would end the whole test run */
    private fun TextureMemory.fits(bytes: Long) = try {
        require(bytes)
        true
    } catch (_: PackMemoryError) {
        false
    }

    @Test
    fun `nothing is given up while there is room`() {
        used = 900
        memory(1000).require(100)
        assertEquals(0, collections + releases)
    }

    @Test
    fun `the previous textures make room once`() {
        used = 900
        val memory = memory(1000, freed = 600)
        memory.require(200)
        assertEquals(300, used)
        assertEquals(1, releases)

        used = 900
        garbage = 100
        memory.require(200)
        assertEquals(800, used)
        assertEquals(1, releases)
    }

    @Test
    fun `packs that do not fit fail while there is memory left`() {
        used = 900
        assertThrows<PackMemoryError> { memory(1000, freed = 50).require(200) }
    }

    @Test
    fun `an image that fits by now is loaded, however little was freed`() {
        used = 990
        assertTrue(memory(1000, freed = 1).fits(11))
        // room made elsewhere while this one collected
        used = 990
        assertTrue(TextureMemory(1000, { used }, { used = 500 }).fits(200))
    }

    @Test
    fun `nothing more is loaded for textures nobody waits for`() {
        val memory = memory(1000)
        memory.require(1)
        dropped = true
        assertThrows<PackMemoryError> { memory.require(1) }
        assertEquals(0, collections + releases)
    }

    @Test
    fun `an atlas asks before it decodes`() {
        val pack = InMemoryPack()
        pack.put(minecraft("textures/block/large.png"), encodePng(64, 64) { _, _ -> -1 })
        pack.putText(minecraft("atlases/blocks.json"), """{"sources":[{"type":"single","resource":"block/large"}]}""")
        used = 900
        assertThrows<PackMemoryError> { TextureAtlasRegistry.build(pack, 0, TextureFiltering.NONE, 1, 1024, memory(1000)) }
        assertEquals(1, releases)
        val atlases = TextureAtlasRegistry.build(pack, 0, TextureFiltering.NONE, 1, 1024, memory(100_000))
        assertEquals(64, atlases[TextureAtlasType.BLOCKS]!![minecraft("block/large")].width)
    }

    @Test
    fun `a PNG whose RGBA data cannot fit an Int buffer is rejected at its header`() {
        val png = encodePng(4, 4) { _, _ -> -1 }
        ByteBuffer.wrap(png).putInt(16, 32768).putInt(20, 32768)
        val error = assertThrows<IOException> { TextureAssetAccess.decodePngRgba(png) }
        assertTrue(error.message!!.contains("too large for an RGBA buffer"))
    }

    private fun sprite(size: Int, animation: SpriteAnimationSpec? = null): AtlasSprite {
        val image = RGBA8Buffer(Vec2i(size, size))
        for (y in 0 until size) for (x in 0 until size) image.setRGBA(x, y, if (x < size / 2) 255 else 0, if (y < size / 2) 255 else 0, 0, 255)
        val id = minecraft("block/test")
        return AtlasSprite(id, id, 0, 0, size, size, 0, size, size, SpriteMetadata.DEFAULT, SpriteTransparency(transparent = true, translucent = false), animation, MipmapGenerator.generate(id, image, 2))
    }

    @Test
    fun `a released sprite keeps a small image of itself`() {
        val sprite = sprite(256)
        val before = sprite.mipChain
        sprite.release()
        val after = sprite.mipChain
        assertNotSame(before[0], after[0])
        assertArrayEquals(before.map { it.size }.toTypedArray(), after.map { it.size }.toTypedArray())
        for (level in before.indices) for (x in listOf(0, before[level].size.x - 1)) for (y in listOf(0, before[level].size.y - 1)) {
            assertEquals(before[level].getRGBA(x, y), after[level].getRGBA(x, y))
        }
        assertSame(sprite.transparency, sprite.transparency(0.0f, 0.0f, 0.5f, 0.5f))
    }

    @Test
    fun `small and animated sprites are not released`() {
        val animation = SpriteAnimationSpec(listOf(AnimationFrameEntry(0, 1), AnimationFrameEntry(1, 1)), 1, 2, false)
        for (sprite in listOf(sprite(16), sprite(256, animation))) {
            val chain = sprite.mipChain
            sprite.release()
            assertSame(chain, sprite.mipChain)
        }
    }

    @Test
    fun `an owned sheet is changed instead of copied`() {
        fun sheet() = RGBA8Buffer(Vec2i(4, 4)).apply { setRGBA(1, 1, 200, 100, 50, 255) }
        val copied = sheet()
        val owned = sheet()
        val expected = MipmapGenerator.generate(minecraft("block/test"), copied, 2)
        val actual = MipmapGenerator.generate(minecraft("block/test"), owned, 2, owned = true)
        assertNotSame(copied, expected[0])
        assertSame(owned, actual[0])
        for ((a, b) in expected zip actual) for (y in 0 until a.size.y) for (x in 0 until a.size.x) assertEquals(a.getRGBA(x, y), b.getRGBA(x, y))
    }
}
