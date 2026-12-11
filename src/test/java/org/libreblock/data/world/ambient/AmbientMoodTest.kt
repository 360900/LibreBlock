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

package org.libreblock.data.world.ambient

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.audio.PlayerSounds
import org.libreblock.data.world.positions.BlockPosition
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AmbientMoodTest {
    private fun step(m: Float, sky: Int, block: Int) = PlayerSounds.mood(m, sky, block, 6000)

    @Test
    fun `mood steps`() {
        assertEquals(1.0f / 6000.0f, step(0.0f, 0, 0))
        assertEquals(0.00016666667f, step(0.0f, 0, 0))
        assertEquals(0.499f, step(0.5f, 15, 0))
        assertEquals(0.5f, step(0.5f, 0, 1))
        assertEquals(0.5f - 14.0f / 6000.0f, step(0.5f, 0, 15))
        assertEquals(0.49766666f, step(0.5f, 0, 15), 1.0E-7f)
        assertEquals(0.0f, maxOf(step(0.0005f, 15, 0), 0.0f))
    }

    @Test
    fun `consecutive dark samples drift low`() {
        var m = 0.0f
        repeat(6000) { m = step(m, 0, 0) }
        assertEquals(16776353.0f * Math.scalb(1.0f, -24), m)
        assertTrue(m < 1.0f)
        assertTrue(step(m, 0, 0) >= 1.0f)
    }

    @Test
    fun `mood sound position`() {
        assertTrue(step(0.9999f, 0, 0) >= 1.0f)
        val position = PlayerSounds.moodPosition(Vec3d(0.5, 65.62, 0.5), BlockPosition(0, 70, 0), 2.0)
        assertEquals(0.5, position.x, 1.0E-9)
        assertEquals(72.5, position.y, 1.0E-9)
        assertEquals(0.5, position.z, 1.0E-9)
    }

    @Test
    fun `underwater addition thresholds`() {
        assertEquals(minecraft("ambient.underwater.loop.additions.ultra_rare"), PlayerSounds.addition(0.00005f))
        assertEquals(minecraft("ambient.underwater.loop.additions.rare"), PlayerSounds.addition(0.0005f))
        assertEquals(minecraft("ambient.underwater.loop.additions"), PlayerSounds.addition(0.005f))
        assertNull(PlayerSounds.addition(0.01f))
    }
}
