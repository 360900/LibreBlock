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

package org.libreblock.gui.rendering.tint.sampler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The cache lookup without a compute lambda keeps the caching of rendering/item-glint-dye rule 16: white is never stored. */
class BiomeTintCacheTest {
    private val resolver = Any()

    @Test
    fun `unset until set`() {
        val cache = BiomeTintCache()
        assertEquals(BiomeTintCache.UNSET, cache.get(resolver, 17, 64, -3))
        cache.set(resolver, 17, 64, -3, 0xFF336699.toInt())
        assertEquals(0xFF336699.toInt(), cache.get(resolver, 17, 64, -3))
        assertEquals(BiomeTintCache.UNSET, cache.get(resolver, 17, 65, -3))
        assertEquals(BiomeTintCache.UNSET, cache.get(Any(), 17, 64, -3))
    }

    @Test
    fun `compute fills the same entry`() {
        val cache = BiomeTintCache()
        assertEquals(0xFF102030.toInt(), cache.get(resolver, 1, 2, 3) { 0xFF102030.toInt() })
        assertEquals(0xFF102030.toInt(), cache.get(resolver, 1, 2, 3))
        assertEquals(0xFF102030.toInt(), cache.get(resolver, 1, 2, 3) { error("cached") })
    }

    @Test
    fun `white is not cached`() {
        val cache = BiomeTintCache()
        assertEquals(-1, cache.get(resolver, 0, 0, 0) { -1 })
        assertEquals(BiomeTintCache.UNSET, cache.get(resolver, 0, 0, 0))
    }

    @Test
    fun `blend of one color`() {
        assertEquals(0xFF203040.toInt(), BiomeTintCache.blend(2, 5, 6, 7) { _, _, _ -> 0xFF203040.toInt() })
        assertEquals(0xFF000000.toInt() or (0x0F shl 16), BiomeTintCache.blend(1, 0, 0, 0) { x, _, z -> if (x == 0 && z == 0) 0xFF870000.toInt() else 0xFF000000.toInt() })
    }
}
