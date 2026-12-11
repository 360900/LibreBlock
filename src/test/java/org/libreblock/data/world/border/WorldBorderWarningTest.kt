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

package org.libreblock.data.world.border

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.direction.Directions
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorldBorderWarningTest {

    private fun strength(border: WorldBorder, x: Double) = HudSpec.borderStrength(border.getDistanceTo(x, 0.0), border.warningDistance())

    @Test
    fun `static warning tint`() {
        val border = WorldBorder().apply { setSize(100.0) }
        assertEquals(5.0, border.warningDistance())
        assertEquals(0.5f, strength(border, 47.5))
        assertEquals(0xFF007F7F.toInt(), HudSpec.borderTint(0.0f, strength(border, 47.5)))
        assertEquals(0.39999998f, strength(border, 47.0))
        assertEquals(0xFF006565.toInt(), HudSpec.borderTint(0.0f, strength(border, 47.0)))
    }

    @Test
    fun `resizing widens the warning distance`() {
        val border = WorldBorder().apply { warningTime = 240 }
        border.lerpSize(200.0, 100.0, 800)
        assertEquals(0.125, border.lerpSpeed)
        assertEquals(30.0, border.warningDistance())
        assertEquals(0.5f, HudSpec.borderStrength(15.0, border.warningDistance()))

        repeat(720) { border.tick() }
        assertEquals(110.0, border.size, 1.0E-9)
        assertEquals(10.0, border.warningDistance(), 1.0E-9)
    }

    @Test
    fun `zero warning blocks`() {
        val border = WorldBorder().apply { setSize(100.0); warningBlocks = 0 }
        assertEquals(0.0f, strength(border, 40.0))
        assertEquals(1.0f, strength(border, 60.0))
    }

    @Test
    fun `instant resize with zero warning time gives no tint`() {
        val border = WorldBorder().apply { setSize(100.0); warningTime = 0 }
        border.lerpSize(100.0, 60.0, 0)
        assertEquals(Double.NaN, border.warningDistance())
        assertEquals(0.0f, strength(border, 29.0))
        border.warningTime = -1
        assertEquals(5.0, border.warningDistance())
        border.warningTime = 1
        assertEquals(5.0, border.warningDistance())
    }

    @Test
    fun `projectile ray is clipped at the border`() {
        val border = WorldBorder().apply { setSize(20.0) }
        val hit = border.clip(Vec3d(0.0, 64.0, 0.0), Vec3d(20.0, 64.0, 0.0))!!
        assertEquals(9.99999000000025, hit.position.x, 1.0E-14)
        assertEquals(10.0 - 1.0E-5f.toDouble(), hit.position.x)
        assertEquals(64.0, hit.position.y)
        assertEquals(0.0, hit.position.z)
        assertEquals(BlockPosition(9, 64, 0), hit.blockPosition)
        assertEquals(Directions.EAST, hit.direction)

        assertNull(border.clip(Vec3d(0.0, 64.0, 0.0), Vec3d(5.0, 64.0, 0.0)))
        assertNull(border.clip(Vec3d(12.0, 64.0, 0.0), Vec3d(20.0, 64.0, 0.0)))
    }
}
