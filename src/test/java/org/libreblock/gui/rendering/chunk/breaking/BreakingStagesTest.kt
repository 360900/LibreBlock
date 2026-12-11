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

package org.libreblock.gui.rendering.chunk.breaking

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.direction.Directions
import org.libreblock.data.world.positions.BlockPosition
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BreakingStagesTest {

    @Test
    fun `highest stage, then highest breaker id`() {
        assertTrue(BreakingStages.wins(4, 9, 4, 3))
        assertFalse(BreakingStages.wins(4, 3, 4, 9))
        assertTrue(BreakingStages.wins(5, 1, 4, 9))
    }

    @Test
    fun range() {
        assertTrue(BreakingStages.isInRange(Vec3d(31.5, 0.5, 0.5), BlockPosition(0, 0, 0)))
        assertFalse(BreakingStages.isInRange(Vec3d(32.6, 0.5, 0.5), BlockPosition(0, 0, 0)))
    }

    @Test
    fun `local mining stages`() {
        assertEquals(-1, BreakingStages.stage(0.0f))
        assertEquals(3, BreakingStages.stage(0.37f))
        assertFalse(BreakingStages.isVisible(10))
        assertFalse(BreakingStages.isVisible(-1))
        assertTrue(BreakingStages.isVisible(9))
    }

    @Test
    fun expiry() {
        assertFalse(BreakingStages.isExpired(400, 0))
        assertTrue(BreakingStages.isExpired(401, 0))
    }

    @Test
    fun decal() {
        val uv = FloatArray(2)
        BreakingStages.decal(Directions.UP, 0.25f, 1.0f, 0.75f, uv, 0)
        assertEquals(listOf(0.25f, 0.75f), uv.toList())
        BreakingStages.decal(Directions.NORTH, 0.25f, 0.5f, 0.0f, uv, 0)
        assertEquals(listOf(-0.25f, -0.5f), uv.toList())
    }
}
