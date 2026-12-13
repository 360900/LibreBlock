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

package org.libreblock.data.registries.shapes

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList

class ShapeInternerTest {

    private fun slab() = AABB(0.0, 0.0, 0.0, 1.0, 0.5, 1.0)
    private fun post() = AABB(0.375, 0.0, 0.375, 0.625, 1.0, 0.625)

    @Test
    fun `equal boxes are one instance`() {
        val first = ShapeInterner.intern(slab())
        assertSame(first, ShapeInterner.intern(slab()))
        assertEquals(slab(), first)
        assertNotSame(first, ShapeInterner.intern(post()))
    }

    @Test
    fun `equal box lists are one instance made of shared boxes`() {
        val first = ShapeInterner.intern(AABBList(arrayOf(slab(), post()))) as AABBList
        assertSame(first, ShapeInterner.intern(AABBList(arrayOf(slab(), post()))))
        assertSame(ShapeInterner.intern(slab()), first.aabbs[0])
        assertSame(ShapeInterner.intern(post()), first.aabbs[1])
        assertNotSame(first, ShapeInterner.intern(AABBList(arrayOf(post(), slab()))))
    }

    @Test
    fun `no shape stays none`() {
        assertNull(ShapeInterner.intern(null))
    }
}
