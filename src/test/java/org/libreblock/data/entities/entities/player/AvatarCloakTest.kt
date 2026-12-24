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

package org.libreblock.data.entities.entities.player

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.entities.easteregg.EntityEasterEggs
import org.libreblock.physics.entities.living.player.PlayerPhysics
import kotlin.math.PI
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of rendering/skins-capes section 6 (cape physics) and the upside-down names. */
class AvatarCloakTest {

    @Test
    fun `cloak springs toward the avatar`() {
        val cloak = AvatarCloak()
        cloak.tick(Vec3d(4.0, 0.0, -8.0))
        assertEquals(Vec3d.EMPTY, cloak.position0)
        assertEquals(Vec3d(1.0, 0.0, -2.0), cloak.position)
    }

    @Test
    fun `cloak snaps per axis beyond ten blocks`() {
        val cloak = AvatarCloak()
        cloak.tick(Vec3d(10.0, 10.001, -10.0))
        assertEquals(Vec3d(0.0, 10.001, 0.0), cloak.position0)
        assertEquals(Vec3d(2.5, 10.001, -2.5), cloak.position)
    }

    @Test
    fun `bob ground, air and riding ticks`() {
        var bob = PlayerPhysics.nextBob(0.0f, true, 0.2)
        assertEquals(0.04f, bob, 1.0E-7f)
        val airborne = PlayerPhysics.nextBob(bob, false, 0.2)
        assertEquals(0.024f, airborne, 1.0E-7f)
        bob = PlayerPhysics.nextBob(airborne, true, 0.0) // riding: velocity zeroed, then bob reset to 0
        assertEquals(0.0144f, bob, 1.0E-7f)
    }

    @Test
    fun `cape angles`() {
        val angles = AvatarCloak.angles(Vec3d(0.1, 0.5, -0.8), 0.0f, 0, 0.0f, 0.0f, 0.0f)
        assertEquals(5.0f, angles.flap, 1.0E-5f)
        assertEquals(80.0f, angles.lean, 1.0E-4f)
        assertEquals(-10.0f, angles.lean2, 1.0E-4f)
        assertEquals(51.0f, angles.pitch, 1.0E-4f)
        assertEquals(-5.0f, angles.roll, 1.0E-4f)
        assertEquals(185.0f, angles.yaw, 1.0E-4f)
    }

    @Test
    fun `cape flap exceeds the clamp with the walk term`() {
        val angles = AvatarCloak.angles(Vec3d(-0.5, 4.0, -2.0), 0.0f, 0, 0.0f, (PI / 12).toFloat(), 0.1f)
        assertEquals(35.2f, angles.flap, 1.0E-5f)
        assertEquals(150.0f, angles.lean)
        assertEquals(20.0f, angles.lean2)
    }

    @Test
    fun `fall flying damps lean before the clamp`() {
        assertEquals(150.0f, AvatarCloak.angles(Vec3d(0.0, 0.0, -2.0), 0.0f, 5, 0.0f, 0.0f, 0.0f).lean)
        assertEquals(99.0f, AvatarCloak.angles(Vec3d(0.0, 0.0, -1.0), 0.0f, 0, 1.0f, 0.0f, 0.0f).lean, 1.0E-4f)
    }

    @Test
    fun `interpolated cloak offset`() {
        val cloak = AvatarCloak()
        cloak.tick(Vec3d(4.0, 0.0, -8.0))
        assertEquals(Vec3d(0.5, 0.0, -1.0), cloak.offset(0.5f, Vec3d.EMPTY, Vec3d(0.0, 0.0, 0.0)))
        assertEquals(Vec3d(-3.0, 0.0, 6.0), cloak.offset(1.0f, Vec3d.EMPTY, Vec3d(4.0, 0.0, -8.0)))
    }

    @Test
    fun `upside down names`() {
        assertTrue(EntityEasterEggs.isFlipName("Dinnerbone"))
        assertTrue(EntityEasterEggs.isFlipName("Grumm"))
        assertFalse(EntityEasterEggs.isFlipName("§4Dinnerbone".take(11)))
        assertFalse(EntityEasterEggs.isFlipName("dinnerbone"))
    }

    @Test
    fun `an infinite position repairs, not-a-number stays`() {
        val infinite = AvatarCloak()
        infinite.tick(Vec3d(5.0, 0.0, 0.0))
        infinite.tick(Vec3d(Double.POSITIVE_INFINITY, 0.0, 0.0))
        assertEquals(Double.POSITIVE_INFINITY, infinite.position.x)
        infinite.tick(Vec3d(2.9999999E7, 0.0, 0.0))
        assertEquals(2.9999999E7, infinite.position.x)

        val broken = AvatarCloak()
        broken.tick(Vec3d(5.0, 0.0, 0.0))
        for (x in doubleArrayOf(Double.NaN, 5.0)) {
            broken.tick(Vec3d(x, 0.0, 4.0))
            assertTrue(broken.position.x.isNaN())
        }
        assertEquals(1.75, broken.position.z)

        val twice = AvatarCloak()
        repeat(2) { twice.tick(Vec3d(Double.POSITIVE_INFINITY, 0.0, 0.0)) }
        assertTrue(twice.position.x.isNaN())
    }

    @Test
    fun `a broken cloak axis passes the clamps`() {
        val sideways = AvatarCloak.angles(Vec3d(Double.NaN, 0.1, 0.0), 0.0f, 0, 0.0f, 0.0f, 0.0f)
        assertTrue(sideways.lean.isNaN())
        assertTrue(sideways.lean2.isNaN())
        assertEquals(1.0f, sideways.flap, 1.0E-5f)
        val flap = AvatarCloak.angles(Vec3d(0.0, Double.NaN, 0.0), 0.0f, 0, 0.0f, 0.0f, 0.0f)
        assertTrue(flap.flap.isNaN())
        assertFalse(flap.lean.isNaN())
        assertEquals(0.0f, AvatarCloak.angles(Vec3d.EMPTY, 0.0f, 0, 0.0f, Float.NaN, 1.0f).flap)
    }
}
