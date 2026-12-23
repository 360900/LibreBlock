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

package org.libreblock.gui.rendering.system.base.texture.array

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.libreblock.gui.rendering.system.base.texture.data.buffer.A8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.util.IdentityHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Texture layers next to each other are uploaded with one call per level. */
class LayerBatchTest {
    private val loader = object : TextureLoader {
        override fun load(context: RenderContext) = error("not loaded")
    }
    private val layout = TextureArrayLayout(TextureUnits())

    private fun add(resolution: Int, count: Int) = List(count) { Texture(loader) }.also { layout.add(resolution, it, 2048) }
    private fun slots(textures: List<Texture>) = textures.map { layout[it]!! }

    @Test
    fun `thousands of small textures take few uploads`() {
        val batches = LayerBatch.of(slots(add(16, 2048)))
        assertEquals(1, batches.size)
        assertEquals(2048, batches.single().textures.size)
    }

    @Test
    fun `batches keep to one array, successive layers and the size limit`() {
        val small = add(16, 6)
        val large = add(64, 3)
        val batches = LayerBatch.of(slots(small - small[2] + large).shuffled(), maxBytes = 2 * 64 * 64 * 4)
        assertEquals(setOf(Triple(16, 0, 2), Triple(16, 3, 3), Triple(64, 0, 2), Triple(64, 2, 1)), batches.map { Triple(it.array.resolution, it.layer, it.textures.size) }.toSet())
        for (batch in batches) assertEquals(batch.textures.indices.map { batch.layer + it }, batch.textures.map { layout[it]!!.layer })
        assertEquals(6, LayerBatch.of(slots(small), maxBytes = 1).size)
    }

    private fun image(size: Int, value: Int) = RGBA8Buffer(Vec2i(size)).apply { fill(value, value, value, value) }

    @Test
    fun `the pixels of each level follow in layer order`() {
        val batch = LayerBatch.of(slots(add(16, 2))).single()
        val pixels = batch.pixels { texture -> if (texture === batch.textures[0]) listOf(image(16, 1)) else listOf(image(16, 2), image(8, 3)) }!!
        assertEquals(listOf(2 * 16 * 16 * 4, 2 * 8 * 8 * 4), pixels.map { it.remaining() })
        assertEquals(listOf(1, 1, 2, 2), listOf(0, 1023, 1024, 2047).map { pixels[0][it].toInt() })
        assertEquals(listOf(0, 0, 3, 3), listOf(0, 255, 256, 511).map { pixels[1][it].toInt() }, "a texture without that level leaves it empty")
    }

    /** The [images] as single uploads write them, into an empty layer of each level */
    private fun direct(size: Int, images: List<TextureBuffer>) = images.mapIndexed { level, image ->
        val layer = RGBA8Buffer(Vec2i(size shr level))
        layer.put(image, Vec2i.EMPTY, Vec2i.EMPTY, image.size)
        ByteArray(layer.data.capacity()).also { layer.data.get(0, it) }.toList()
    }

    private fun gradient(size: Int, seed: Int) = RGBA8Buffer(Vec2i(size)).apply {
        for (y in 0 until size) for (x in 0 until size) setRGBA(x, y, seed, x + 1, y + 1, 0xFF)
    }

    @Test
    fun `a small sprite stays in the batch and fills its layer like a single upload`() {
        val textures = add(16, 3)
        val images = IdentityHashMap<Texture, List<TextureBuffer>>()
        for ((index, texture) in textures.withIndex()) images[texture] = listOf(gradient(16, index), gradient(8, index))
        // with its edge repeated once, as in an atlas with padding
        images[textures[1]] = listOf(TextureSampler.SPRITE.fill(gradient(8, 9), 16, 1), gradient(4, 9))
        assertEquals(Vec2i(9), images[textures[1]]!![0].size)

        val batch = LayerBatch.of(slots(textures)) { images[it.texture]!! }.single()
        assertEquals(textures, batch.textures)
        val pixels = batch.pixels { images[it]!! }!!
        for ((index, texture) in textures.withIndex()) for ((level, expected) in direct(16, images[texture]!!).withIndex()) {
            val layer = ByteArray(expected.size).also { pixels[level].get(index * expected.size, it) }
            assertEquals(expected, layer.toList(), "layer $index, level $level")
        }
    }

    @Test
    fun `images of another format or too large are left to single uploads`() {
        val batch = LayerBatch.of(slots(add(16, 1))).single()
        assertNull(batch.pixels { listOf(A8Buffer(Vec2i(16))) })
        assertNull(batch.pixels { listOf(image(17, 1)) })
        assertNull(batch.pixels { listOf(image(16, 1), image(9, 1)) })
    }

    @Test
    fun `a texture that can not be copied is a batch of its own`() {
        val textures = add(16, 6)
        val batches = LayerBatch.of(slots(textures)) { listOf(if (it.layer == 2) A8Buffer(Vec2i(16)) else if (it.layer == 3) image(32, 1) else image(16, 1)) }
        assertEquals(setOf(0 to 2, 2 to 1, 3 to 1, 4 to 2), batches.map { it.layer to it.textures.size }.toSet())
        assertEquals(textures, batches.sortedBy { it.layer }.flatMap { it.textures })
    }

    @Test
    fun `the memory of a batch counts its mipmap levels`() {
        val batch = LayerBatch.of(slots(add(16, 3))).single()
        assertEquals(3L * 16 * 16 * 4, batch.bytes(0))
        assertEquals(3L * (16 * 16 + 8 * 8 + 4 * 4) * 4, batch.bytes(2))
        assertEquals(4096L * 4096 * 4, LayerBatch.of(slots(add(4096, 1))).single().bytes(0))
    }
}
