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

package org.libreblock.data.world.chunk.light.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Layers, spec `light/engine` 1.3 and 3.4.2. */
class LightLayerTest {

    @Test
    fun `cell k is the low nibble for even k`() {
        val layer = LightLayer(ByteArray(LightLayer.SIZE).also { it[0] = 0x21; it[1] = 0x0F })
        assertEquals(layer[0], 1)
        assertEquals(layer[1], 2)
        assertEquals(layer[2], 15)
        assertEquals(layer[3], 0)
    }

    @Test
    fun `byte-less layer reads its value and keeps it when written`() {
        val layer = LightLayer(null, 15)
        assertEquals(layer[4095], 15)
        layer[0] = 3
        assertEquals(layer[0], 3)
        assertEquals(layer[1], 15)
        assertEquals(layer[4095], 15)
    }

    @Test
    fun `empty array is byte-less 0`() {
        val layer = LightLayer.of(ByteArray(0))
        assertTrue(layer.byteless)
        assertEquals(layer.value, 0)
    }

    @Test
    fun `bottom row is repeated into all rows`() {
        val layer = LightLayer(ByteArray(LightLayer.SIZE) { if (it < 128) it.toByte() else 0x55 })
        val bytes = layer.repeatBottom().bytes!!
        for (j in 0 until LightLayer.SIZE) assertEquals(bytes[j], (j % 128).toByte())
    }

    @Test
    fun `byte-less layer is copied as is`() {
        val copy = LightLayer(null, 9).repeatBottom()
        assertTrue(copy.byteless)
        assertEquals(copy.value, 9)
    }

    @Test
    fun `shared copy keeps its levels when the layer is written`() {
        val layer = LightLayer(ByteArray(LightLayer.SIZE) { 0x11 })
        val published = layer.share()
        assertSame(layer.bytes, published.bytes)
        layer[0] = 7
        assertNotSame(layer.bytes, published.bytes)
        assertEquals(7, layer[0])
        assertEquals(1, published[0])
        assertEquals(1, layer[1])
        val next = layer.share()
        layer[1] = 9
        assertEquals(1, next[1])
        assertEquals(7, next[0])
        assertEquals(9, layer[1])
    }

    @Test
    fun `shared byte-less copy keeps its value`() {
        val layer = LightLayer(null, 15)
        val published = layer.share()
        layer[0] = 3
        assertTrue(published.byteless)
        assertEquals(15, published[0])
        assertEquals(3, layer[0])
    }

    @Test
    fun `fill leaves layers with bytes alone`() {
        val layer = LightLayer(ByteArray(LightLayer.SIZE))
        layer.fill(15)
        assertEquals(layer[0], 0)
        val byteless = LightLayer()
        byteless.fill(15)
        assertEquals(byteless[0], 15)
    }
}
