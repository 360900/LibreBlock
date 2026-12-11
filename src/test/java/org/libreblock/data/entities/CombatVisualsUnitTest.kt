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

package org.libreblock.data.entities

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.swing.Swing
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.gui.rendering.camera.arm.HandTransforms
import org.libreblock.gui.rendering.camera.fov.FieldOfView
import org.libreblock.gui.rendering.camera.shaking.CameraShaking
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.model.human.StuckEntityLayer
import org.libreblock.gui.rendering.gui.hud.TotemActivation

/** Test vectors of entity/combat-visuals that need no session. */
class CombatVisualsUnitTest {

    private fun assertMatrix(expected: Mat4f, actual: Mat4f, delta: Float = 1.0E-5f) {
        for (row in 0 until 4) for (column in 0 until 4) {
            assertEquals(expected[row, column], actual[row, column], delta, "[$row, $column]")
        }
    }

    private fun matrix(block: MMat4f.() -> Unit) = MMat4f().apply(block).unsafe

    @Test
    fun `overlay texture packing and sampling`() {
        val neutral = OverlayTexture.pack(0.0f, false)
        assertEquals(neutral, 655360)
        assertEquals(OverlayTexture.sample(neutral), 0xFFFFFFFF.toInt())

        val red = OverlayTexture.pack(0.0f, true)
        assertEquals(red, 196608)
        assertEquals(OverlayTexture.sample(red), 0xB2FF0000.toInt())

        val fullWhite = OverlayTexture.pack(1.0f, false)
        assertEquals(fullWhite, 655375)
        assertEquals(OverlayTexture.sample(fullWhite), 0x3FFFFFFF)
    }

    @Test
    fun `camera hurt tilt`() {
        val tilt = MMat4f()
        assertTrue(CameraShaking.damageTilt(tilt, 5.0f, 10, 45.0f, null, 1.0f))
        assertMatrix(matrix {
            rotateYAssign((-45.0f).rad)
            rotateZAssign((-2.731264f).rad)
            rotateYAssign(45.0f.rad)
        }, tilt.unsafe)

        val never = MMat4f()
        CameraShaking.damageTilt(never, 0.0f, 0, 0.0f, null, 1.0f)
        for (row in 0 until 4) for (column in 0 until 4) assertFalse(never[row, column].isNaN())
        assertMatrix(Mat4f(), never.unsafe, 0.0f)
    }

    @Test
    fun `camera death tilt`() {
        val dying = MMat4f()
        assertTrue(CameraShaking.damageTilt(dying, -1.0f, 10, 0.0f, 10.0f, 1.0f))
        assertMatrix(matrix { rotateZAssign(1.904762f.rad) }, dying.unsafe)

        val clamped = MMat4f()
        CameraShaking.damageTilt(clamped, -1.0f, 10, 0.0f, 25.5f, 1.0f)
        assertMatrix(matrix { rotateZAssign(3.636364f.rad) }, clamped.unsafe)
    }

    @Test
    fun `death hud field of view`() {
        assertEquals(FieldOfView.apply(FieldOfView.HAND, 1.0f, 20.0f, false), 65.0f, 1.0E-4f)
        assertEquals(FieldOfView.apply(FieldOfView.HAND, 0.0f, 20.0f, false), 70.0f, 1.0E-4f)
    }

    @Test
    fun `modified swing duration`() {
        assertEquals(Swing.adjust(6, null, null), 6)
        assertEquals(Swing.adjust(6, 1, 2), 4)
        assertEquals(Swing.adjust(6, null, 2), 12)
        assertEquals(Swing.adjust(6, 5, null), 0)
        assertEquals(Swing.adjust(6, 6, null), -1)
    }

    @Test
    fun `swing re-trigger gate and wrap interpolation`() {
        val swing = Swing()
        assertTrue(swing.start(Hands.MAIN, SwingTypes.WHACK, 6, 6))
        repeat(3) { swing.tick() }
        assertEquals(swing.ticks, 3)
        assertFalse(swing.start(Hands.MAIN, SwingTypes.WHACK, 6, 6))

        swing.tick()
        assertEquals(swing.ticks, 4)
        assertEquals(swing.value0, 2.0f / 6.0f, 1.0E-6f)
        assertEquals(swing.value, 0.5f, 1.0E-6f)
        assertTrue(swing.start(Hands.MAIN, SwingTypes.WHACK, 6, 6))
        swing.tick()
        assertEquals(swing.value0, 0.5f, 1.0E-6f)
        assertEquals(swing.value, 0.0f, 1.0E-6f)
        assertEquals(swing.value(0.5f), 0.75f, 1.0E-6f)

        val haste = Swing()
        assertTrue(haste.start(Hands.MAIN, SwingTypes.WHACK, 6, 4))
        repeat(3) { haste.tick() }
        assertEquals(haste.ticks, 3)
        assertTrue(haste.start(Hands.MAIN, SwingTypes.WHACK, 6, 4))
    }

    @Test
    fun `unclamped swing duration clears early`() {
        val zero = Swing()
        zero.start(Hands.MAIN, SwingTypes.WHACK, 6, 0)
        zero.tick()
        assertTrue(zero.active != null)
        zero.tick()
        assertTrue(zero.active == null)
        assertEquals(zero.value, 0.0f)

        val negative = Swing()
        negative.start(Hands.MAIN, SwingTypes.WHACK, 6, -1)
        negative.tick()
        assertTrue(negative.active == null)
    }

    @Test
    fun `first person empty hand whack`() {
        assertMatrix(matrix {
            translateAssign(0.34000005f, -0.6f, -1.0028427f)
            rotateYAssign(45.0f.rad)
            rotateYAssign(70.0f.rad)
            rotateZAssign((-3.901806f).rad)
            translateAssign(-1.0f, 3.6f, 3.5f)
            rotateZAssign(120.0f.rad)
            rotateXAssign(200.0f.rad)
            rotateYAssign((-135.0f).rad)
            translateAssign(5.6f, 0.0f, 0.0f)
        }, matrix { HandTransforms.arm(this, 1.0f, SwingTypes.WHACK, 0.25f, 0.0f) }, 1.0E-4f)
    }

    @Test
    fun `first person held item whack`() {
        assertMatrix(matrix {
            translateAssign(0.56f, -0.52f, -0.72f)
            translateAssign(-0.4f, 0.0f, -0.14142136f)
            rotateYAssign(41.098194f.rad)
            rotateZAssign((-20.0f).rad)
            rotateXAssign((-80.0f).rad)
            rotateYAssign((-45.0f).rad)
        }, matrix {
            HandTransforms.itemArm(this, 1.0f, 0.0f)
            HandTransforms.itemSwing(this, 1.0f, SwingTypes.WHACK, 0.25f)
        })
    }

    @Test
    fun `crossbow during riptide keeps the held item path`() {
        assertFalse(HandTransforms.spinPose(crossbow = true, using = false, riptide = true))
        assertTrue(HandTransforms.spinPose(crossbow = false, using = false, riptide = true))
        assertFalse(HandTransforms.spinPose(crossbow = false, using = true, riptide = true))
    }

    @Test
    fun `totem screen animation transform`() {
        assertEquals(TotemActivation.smooth(0.5f), 0.4984375f, 1.0E-6f)
        val transform = TotemActivation.computeTransform(20, 0.0f, 0.0f, 0.0f, 1920.0f, 1080.0f)
        assertEquals(transform.translation.x, 0.0f, 1.0E-6f)
        assertEquals(transform.translation.y, 0.0f, 1.0E-6f)
        assertEquals(transform.translation.z, -1.0001075f, 1.0E-5f)
        assertEquals(transform.scale, 0.8f)
        assertEquals(transform.rotateYDeg, 899.98925f, 1.0E-3f)
        assertEquals(transform.rotateXDeg, -3.92165f, 1.0E-4f)
        assertEquals(transform.rotateZDeg, -3.92165f, 1.0E-4f)
        assertEquals(transform.light, 15728880)
        assertEquals(transform.overlay, 655360)

        val frozen = TotemActivation.worldPartialTick(frozen = true, stepTicks = 0, paused = false, pausedPartial = 0.25f, livePartial = 0.3f)
        assertEquals(frozen, 1.0f)
        assertEquals((40 - 20 + frozen) / 40.0f, 0.525f, 1.0E-6f)
    }

    @Test
    fun `item break particle rotation convention`() {
        val velocity = EntityAngles.rotateY(EntityAngles.rotateX(Vec3d(0.0, 0.15, 0.0), -90.0f), -0.0f)
        assertEquals(velocity.x, 0.0, 1.0E-6)
        assertEquals(velocity.y, 0.0, 1.0E-6)
        assertEquals(velocity.z, 0.15, 1.0E-6)

        val offset = EntityAngles.rotateY(EntityAngles.rotateX(Vec3d(0.0, -0.6, 0.6), -90.0f), -0.0f)
        assertEquals(offset.x, 0.0, 1.0E-6)
        assertEquals(offset.y, -0.6, 1.0E-6)
        assertEquals(offset.z, -0.6, 1.0E-6)
    }

    @Test
    fun `stuck arrows and stingers deterministic placement`() {
        val arrows = StuckEntityLayer.placements(42, 3, stinger = false)
        assertEquals(arrows.size, 3)
        assertEquals(arrows, StuckEntityLayer.placements(42, 3, stinger = false))

        val stingers = StuckEntityLayer.placements(42, 5, stinger = true)
        assertEquals(stingers.size, 5)
        for (p in stingers) {
            assertTrue(p.mx == 0.5f || p.mx == 1.0f || p.my == 0.5f || p.my == 1.0f || p.mz == 0.5f || p.mz == 1.0f)
        }
    }
}
