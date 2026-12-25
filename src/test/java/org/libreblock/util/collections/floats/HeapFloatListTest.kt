/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.util.collections.floats

import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HeapFloatListTest : AbstractFloatListTest() {

    override fun create(initialSize: Int) = HeapFloatList(initialSize)

    @Test
    fun `a large list is not copied for every few values`() {
        val list = HeapFloatList(100)
        var copies = 0
        repeat(1_000_000) {
            val capacity = list.capacity
            list.add(1.0f)
            if (list.capacity != capacity) copies++
        }
        assertTrue(copies < 50, "$copies copies")
    }
}
