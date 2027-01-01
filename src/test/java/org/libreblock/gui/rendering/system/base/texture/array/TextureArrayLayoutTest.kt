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

package org.libreblock.gui.rendering.system.base.texture.array

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TextureArrayLayoutTest {
    private val loader = object : TextureLoader {
        override fun load(context: RenderContext) = error("not loaded")
    }

    private fun textures(count: Int) = List(count) { Texture(loader) }

    private fun units() = TextureUnits().apply { repeat(FIXED_UNITS) { allocate() } }

    private fun TextureArrayLayout.round(textures: Map<Int, Int>) = textures.mapValues { (resolution, count) -> textures(count).also { add(resolution, it, MAX_LAYERS) } }

    @Test
    fun `joining a world keeps every array within the texture units`() {
        val units = units()
        val layout = TextureArrayLayout(units)
        layout.round(mapOf(16 to 2))
        val atlas = layout.round(mapOf(16 to 2, 32 to 6, 256 to 4))
        layout.remove(atlas.values.flatten())
        layout.round(mapOf(16 to 243, 32 to 237, 64 to 4, 128 to 15, 256 to 119))
        layout.round(mapOf(16 to 346, 32 to 188, 64 to 477, 128 to 65, 256 to 11, 512 to 4, 1024 to 3))

        assertEquals(7, layout.size)
        assertEquals(FIXED_UNITS + 7, units.used)
        assertTrue(units.used <= units.limit)
    }

    @Test
    fun `later uploads append to the array of their resolution`() {
        val layout = TextureArrayLayout(units())
        val base = layout.round(mapOf(16 to 3)).getValue(16)
        val session = layout.round(mapOf(16 to 2)).getValue(16)

        assertEquals(1, layout.size)
        assertEquals(listOf(0, 1, 2), base.map { layout[it]!!.layer })
        assertEquals(listOf(3, 4), session.map { layout[it]!!.layer })
        assertSame(layout[base[0]]!!.array, layout[session[0]]!!.array)
        assertEquals(5, layout[base[0]]!!.array.layers)
    }

    @Test
    fun `removed textures free their layers and empty arrays release their unit`() {
        val units = units()
        val layout = TextureArrayLayout(units)
        val base = layout.round(mapOf(16 to 2)).getValue(16)
        val session = layout.round(mapOf(16 to 2, 64 to 1))
        val array = layout[base[0]]!!.array

        assertEquals(listOf(array), layout.remove(base) + layout.remove(session.getValue(16)))
        assertEquals(FIXED_UNITS + 1, units.used)
        assertEquals(listOf(FIXED_UNITS + 1), layout.indices)

        val next = layout.round(mapOf(16 to 1)).getValue(16)
        assertEquals(FIXED_UNITS, layout[next[0]]!!.array.unit)
        assertEquals(0, layout[next[0]]!!.layer)
    }

    @Test
    fun `freed layers are reused before an array grows`() {
        val layout = TextureArrayLayout(units())
        val base = layout.round(mapOf(32 to 1)).getValue(32)
        val session = layout.round(mapOf(32 to 3)).getValue(32)
        layout.remove(session.subList(0, 2))

        val next = textures(3)
        layout.add(32, next, MAX_LAYERS)
        assertEquals(listOf(1, 2, 4), next.map { layout[it]!!.layer })
        assertEquals(5, layout[base[0]]!!.array.layers)
    }

    @Test
    fun `free layers at the end are given back`() {
        val layout = TextureArrayLayout(units())
        val textures = textures(120)
        layout.add(64, textures, MAX_LAYERS)
        val array = layout[textures[0]]!!.array
        layout.remove(textures.subList(28, 120).shuffled())
        assertEquals(28, array.layers)
        assertEquals(28, array.used)

        layout.remove(listOf(textures[10], textures[26]))
        assertEquals(28, array.layers)
        layout.remove(listOf(textures[27]))
        assertEquals(26, array.layers)
        assertEquals(25, array.used)
        val next = textures(2)
        layout.add(64, next, MAX_LAYERS)
        assertEquals(listOf(10, 26), next.map { layout[it]!!.layer })
    }

    @Test
    fun `only a full array takes another unit`() {
        val units = units()
        val layout = TextureArrayLayout(units)
        val textures = textures(5)
        layout.add(16, textures, 2)
        layout.add(16, textures, 2)

        assertEquals(3, layout.size)
        assertEquals(listOf(0, 1, 0, 1, 0), textures.map { layout[it]!!.layer })
        assertEquals(FIXED_UNITS + 3, units.used)
    }

    @Test
    fun `an array takes no more layers than one buffer holds`() {
        val layout = TextureArrayLayout(units())
        val textures = textures(3)
        layout.add(16384, textures, MAX_LAYERS) { Vec2i(16384, 16) }
        assertEquals(listOf(0, 0, 0), textures.map { layout[it]!!.layer })
        assertEquals(3, layout.size)
        for (texture in textures) {
            val array = layout[texture]!!.array
            assertEquals(Vec2i(16384, 16), array.size)
            assertEquals(1, array.capacity)
            assertEquals(1_048_576L, ArrayGrowth.bytes(array.size, 0))
        }
    }

    @Test
    fun `the device limit determines the resolution for a large texture`() {
        val size = Vec2i(5001, 32)
        assertEquals(8192, TextureArrayLayout.resolution(size, 16384))
        assertEquals(-1, TextureArrayLayout.resolution(size, 4096))
        assertEquals(16384, TextureArrayLayout.resolution(Vec2i(16384, 1), 16384))
        assertEquals(-1, TextureArrayLayout.resolution(Vec2i(16385, 1), 16384))
        assertEquals(-1, TextureArrayLayout.resolution(Vec2i(32768, 1), 32768))
        val layout = TextureArrayLayout(units())
        val texture = textures(1).single()
        layout.add(64, listOf(texture), MAX_LAYERS)
        layout.refit(mapOf(texture to size), MAX_LAYERS)
        assertEquals(8192, layout[texture]!!.resolution)
        assertEquals(size, layout[texture]!!.array.size)
    }

    @Test
    fun `too many arrays overflow the texture units`() {
        val units = units()
        val layout = TextureArrayLayout(units)
        assertFailsWith<IllegalStateException> { layout.add(16, textures(units.limit), 1) }
    }

    @Test
    fun `without a free unit textures go to the smallest larger array with room`() {
        val units = TextureUnits(FIXED_UNITS + 3).apply { repeat(FIXED_UNITS) { allocate() } }
        val layout = TextureArrayLayout(units)
        layout.add(256, textures(1), 2)
        layout.add(64, textures(1), 2)
        layout.add(1024, textures(1), 2)
        val small = textures(3)
        layout.add(16, small, 2)

        assertEquals(3, layout.size)
        assertEquals(listOf(64, 256, 1024), small.map { layout[it]!!.array.resolution })
        assertEquals(listOf(1, 1, 1), small.map { layout[it]!!.layer })
        assertEquals(FIXED_UNITS + 3, units.used)
        assertFailsWith<IllegalStateException> { layout.add(2048, textures(1), 2) }
    }

    @Test
    fun `refitting moves a resized texture into a freed layer and back without growing`() {
        val units = TextureUnits(2)
        val layout = TextureArrayLayout(units)
        val (sprite, small, large, removed) = textures(4)
        val (frame, smallSlot) = layout.add(16, listOf(sprite, small), 2)
        val (largeSlot, hole) = layout.add(32, listOf(large, removed), 2)
        layout.remove(listOf(removed))

        repeat(3) {
            layout.refit(mapOf(sprite to Vec2i(16, 32), small to Vec2i(16)), 2)
            assertSame(hole.array, layout[sprite]!!.array)
            assertEquals(hole.layer, layout[sprite]!!.layer)
            assertEquals(2, hole.array.layers)
            layout.refit(mapOf(sprite to Vec2i(16), small to Vec2i(16)), 2)
            assertSame(frame.array, layout[sprite]!!.array)
            assertEquals(frame.layer, layout[sprite]!!.layer)
            assertSame(smallSlot, layout[small])
            assertSame(largeSlot, layout[large])
            assertEquals(2, units.used)
            assertEquals(2, frame.array.layers)
            assertEquals(1, hole.array.layers)
        }
    }

    @Test
    fun `refitting keeps a larger fallback slot while the needed resolution is unchanged`() {
        val units = TextureUnits(1)
        val layout = TextureArrayLayout(units)
        val (large, small) = textures(2)
        layout.add(64, listOf(large), 2)
        layout.add(16, listOf(small), 2)
        val fallback = layout[small]!!
        assertEquals(64, fallback.array.resolution)

        layout.refit(mapOf(large to Vec2i(64), small to Vec2i(8)), 2)
        assertSame(fallback, layout[small])
    }

    @Test
    fun `a failed refit keeps every slot and unit`() {
        val units = TextureUnits(2)
        val layout = TextureArrayLayout(units)
        val small = textures(3)
        val large = textures(2)
        val slots = layout.add(16, small, 3) + layout.add(32, large, 3)

        assertFailsWith<IllegalStateException> { layout.refit(small.take(2).associateWith { Vec2i(16, 32) }, 3) }
        assertFailsWith<IllegalStateException> { layout.refit(mapOf(small[0] to Vec2i(2049, 16)), 3) }
        for (slot in slots) assertSame(slot, layout[slot.texture])
        assertEquals(listOf(0, 1), layout.indices)
        assertEquals(2, units.used)

        layout.remove(large)
        layout.refit(small.take(2).associateWith { Vec2i(16, 32) }, 3)
        assertEquals(32, layout[small[0]]!!.array.resolution)
        assertSame(slots[2], layout[small[2]])
        layout.remove(small)
        assertEquals(0, units.used)
    }

    @Test
    fun `the unit limit follows the driver up to what shader ids address`() {
        assertEquals(TextureUnits.MINIMUM, TextureUnits().limit)
        val units = TextureUnits(64)
        assertEquals(ShaderTextureIds.MAX_ARRAYS, units.limit)
        repeat(FIXED_UNITS) { units.allocate() }
        units.limit = 8
        assertEquals(8, units.limit)
        assertFailsWith<IllegalStateException> { units.limit = FIXED_UNITS - 1 }
    }

    @Test
    fun `filling all shared units cannot take the GUI picture sampler`() {
        val units = TextureUnits(reservePicture = true)
        assertEquals((0 until TextureUnits.MINIMUM - 1).toList(), List(TextureUnits.MINIMUM - 1) { units.allocate() })
        assertTrue(!units.available)
        assertFailsWith<IllegalStateException> { units.allocate() }
        assertEquals(TextureUnits.MINIMUM - 1, units.picture)
    }

    @Test
    fun `shaders get a sampler array of the unit limit`() {
        val defines = TextureUnits(20).defines()
        assertEquals(20, defines["TEXTURE_UNITS"])
        val switch = defines.getValue("TEXTURE_SWITCH(index, op)").toString()
        assertTrue(switch.startsWith("switch (int(index)) { case 0: return op(uTextures[0]);"))
        assertTrue("case 19: return op(uTextures[19]); }" in switch)
        assertTrue("case 20:" !in switch)
    }

    @Test
    fun `textures are sorted into the smallest fitting resolution`() {
        assertEquals(16, TextureArrayLayout.resolution(Vec2i(12, 12)))
        assertEquals(16384, TextureArrayLayout.resolution(Vec2i(16384, 16)))
        assertEquals(32, TextureArrayLayout.resolution(Vec2i(16, 17)))
        assertEquals(1024, TextureArrayLayout.resolution(Vec2i(1024, 512)))
        assertEquals(4096, TextureArrayLayout.resolution(Vec2i(4096, 16)))
        assertEquals(-1, TextureArrayLayout.resolution(Vec2i(4096, 16), 2048))
    }

    private companion object {
        const val FIXED_UNITS = 3 // dynamic, maps and font
        const val MAX_LAYERS = 2048
    }
}
