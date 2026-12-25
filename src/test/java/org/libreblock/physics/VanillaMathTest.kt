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

package org.libreblock.physics

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class VanillaMathTest {

    @Test
    fun `degrees wrap to the bit`() {
        val below = Math.nextDown(180.0f)
        val cases = mapOf(0.0f to 0.0f, -0.0f to -0.0f, below to below, 180.0f to -180.0f, -180.0f to -180.0f, Math.nextDown(-180.0f) to below, 540.0f to -180.0f, -540.0f to -180.0f, 360.0f to 0.0f, -360.0f to -0.0f, 390.0f to 30.0f, -190.0f to 170.0f)
        for ((degrees, wrapped) in cases) {
            assertEquals(wrapped.toRawBits(), VanillaMath.wrapDegrees(degrees).toRawBits(), "$degrees")
            if (degrees != Math.nextDown(-180.0f)) assertEquals(wrapped.toDouble().toRawBits(), VanillaMath.wrapDegrees(degrees.toDouble()).toRawBits(), "$degrees")
        }
        assertEquals(Float.NaN, VanillaMath.wrapDegrees(Float.POSITIVE_INFINITY))
        assertEquals(Double.NaN, VanillaMath.wrapDegrees(Double.NaN))
    }
}
