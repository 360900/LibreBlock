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


package org.libreblock.gui.rendering.entities.renderer.projectile

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Thrown items and the firework rocket of rendering/entity-models behavior 83. */
class ThrownItemTest {
    private val trig = 5e-4f

    private fun assertVec(expected: Vec3f, actual: Vec3f, delta: Float = trig) {
        assertEquals(expected.x, actual.x, delta, "x of $actual")
        assertEquals(expected.y, actual.y, delta, "y of $actual")
        assertEquals(expected.z, actual.z, delta, "z of $actual")
    }

    @Test
    fun fireball() {
        assertEquals(3.0f, ThrownItemRenderer.FIREBALL.scale)
        assertTrue(ThrownItemRenderer.FIREBALL.fullBright)
        assertEquals(0.75f, ThrownItemRenderer.SMALL_FIREBALL.scale)
        assertTrue(ThrownItemRenderer.SMALL_FIREBALL.fullBright)
        // camera yaw 0 and pitch 0: the item turns 180 degrees around Y and is scaled 3
        val matrix = MMat4f().apply { ThrownItemRenderer.transform(this, 3.0f, 0.0f, 0.0f) }.unsafe
        assertVec(Vec3f(-3.0f, 0.0f, 0.0f), matrix * Vec3f(1.0f, 0.0f, 0.0f))
        assertVec(Vec3f(0.0f, 3.0f, 0.0f), matrix * Vec3f(0.0f, 1.0f, 0.0f))
    }

    @Test
    fun iceBall() {
        assertEquals(1.0f, ThrownItemRenderer.ICE_BALL.scale)
        assertFalse(ThrownItemRenderer.ICE_BALL.fullBright)
        for (config in listOf(ThrownItemRenderer.SNOWBALL, ThrownItemRenderer.EGG, ThrownItemRenderer.ENDER_PEARL, ThrownItemRenderer.EXPERIENCE_BOTTLE, ThrownItemRenderer.SPLASH_POTION, ThrownItemRenderer.LINGERING_POTION)) {
            assertEquals(1.0f, config.scale)
            assertFalse(config.fullBright)
        }
        assertTrue(ThrownItemRenderer.EYE_OF_ENDER.fullBright)
        assertEquals(1.0f, ThrownItemRenderer.EYE_OF_ENDER.scale)
    }

    @Test
    fun cameraFacing() {
        // camera looking straight down (pitch 90) with yaw 180: the item's +Z normal points up toward the camera
        val matrix = MMat4f().apply { ThrownItemRenderer.transform(this, 1.0f, 180.0f, 90.0f) }.unsafe
        assertVec(Vec3f(0.0f, 1.0f, 0.0f), matrix * Vec3f(0.0f, 0.0f, 1.0f))
    }

    @Test
    fun fireworkShotAtAngle() {
        assertEquals(1.0f, ThrownItemRenderer.FIREWORK_ROCKET.scale)
        assertFalse(ThrownItemRenderer.FIREWORK_ROCKET.fullBright)
        val matrix = MMat4f().apply { ThrownItemRenderer.angled(this) }.unsafe
        // Z 180, Y 180, then X 90: the item's up axis ends along −Z and its X axis is unchanged
        assertVec(Vec3f(0.0f, 0.0f, -1.0f), matrix * Vec3f(0.0f, 1.0f, 0.0f))
        assertVec(Vec3f(1.0f, 0.0f, 0.0f), matrix * Vec3f(1.0f, 0.0f, 0.0f))
    }
}
