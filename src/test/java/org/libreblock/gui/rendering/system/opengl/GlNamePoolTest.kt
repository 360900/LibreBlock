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

package org.libreblock.gui.rendering.system.opengl

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class GlNamePoolTest {

    @Test
    fun `hands out every generated name once, generating a batch at a time`() {
        var calls = 0
        var counter = 0
        val pool = GlNamePool { names -> calls++; for (index in names.indices) names[index] = ++counter }

        val names = List(GlNamePool.BATCH * 2 + 1) { pool.next() }

        assertEquals((1..GlNamePool.BATCH * 3).take(names.size), names)
        assertEquals(3, calls)
    }

    @Test
    fun `generates nothing before a name is needed`() {
        var calls = 0
        GlNamePool { calls++ }
        assertEquals(0, calls)
    }
}
