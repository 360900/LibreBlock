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

package org.libreblock.util.math

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.particle.ParticleMath
import org.libreblock.physics.VanillaMath

class SineTableTest {

    private fun assertTurn(degrees: Float, sin: Float, cos: Float) {
        val radians = degrees * VanillaMath.DEGREES_TO_RADIANS
        assertEquals(sin to cos, SineTable.sin(radians.toDouble()) to SineTable.cos(radians.toDouble()))
        assertEquals(sin to cos, VanillaMath.sin(radians) to VanillaMath.cos(radians))
        assertEquals(sin to cos, ParticleMath.sin(radians) to ParticleMath.cos(radians))
    }

    @Test
    fun `quarter turns are exact`() {
        assertTurn(0.0f, 0.0f, 1.0f)
        assertTurn(90.0f, 1.0f, 0.0f)
        assertTurn(180.0f, 0.0f, -1.0f)
        assertTurn(270.0f, -1.0f, 0.0f)
    }

    @Test
    fun `angles less than half a step from a quarter turn are exact`() {
        assertTurn(90.0025f, 1.0f, 0.0f)
        assertTurn(89.9975f, 1.0f, 0.0f)
        assertEquals(-9.58738E-5f, VanillaMath.cos(90.004f * VanillaMath.DEGREES_TO_RADIANS), 1.0E-9f)
    }

    @Test
    fun `negative angles negate the sine`() {
        assertTurn(-90.0f, -1.0f, 0.0f)
        assertTurn(-180.0f, -0.0f, -1.0f)
    }
}
