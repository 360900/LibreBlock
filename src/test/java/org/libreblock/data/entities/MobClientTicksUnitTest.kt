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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.Axes
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.entities.entities.animation.BinaryAnimator
import org.libreblock.data.entities.entities.projectile.ProjectileMotion
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.segment
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.config.options.OptionsSpec
import org.libreblock.gui.rendering.entities.visibility.VisibilityManager

/** Test vectors of entity/mob-client-ticks that need no session. */
class MobClientTicksUnitTest {

    @Test
    fun `hit margin at ticks 2, 5 and 10`() {
        assertEquals(0.0f, ProjectileMotion.hitMargin(0))
        assertEquals(0.0f, ProjectileMotion.hitMargin(2))
        assertEquals(0.15f, ProjectileMotion.hitMargin(5))
        assertEquals(0.3f, ProjectileMotion.hitMargin(8))
        assertEquals(0.3f, ProjectileMotion.hitMargin(10))
    }

    @Test
    fun `target power from the hit offset`() {
        assertEquals(8, ProjectileMotion.targetPower(Vec3d(10.75, 65.0, 5.5), Axes.Y))
        assertEquals(15, ProjectileMotion.targetPower(Vec3d(10.5, 65.0, 5.5), Axes.Y))
        assertEquals(1, ProjectileMotion.targetPower(Vec3d(10.0, 65.0, 5.5), Axes.Y))
        assertEquals(8, ProjectileMotion.targetPower(Vec3d(10.0, 65.25, 5.5), Axes.X))
    }

    @Test
    fun `segment clip of a box`() {
        val box = AABB(Vec3d(1.0, 0.0, -0.5), Vec3d(2.0, 1.0, 0.5))
        assertEquals(Vec3d(1.0, 0.5, 0.0), box.segment(Vec3d(0.0, 0.5, 0.0), Vec3d(4.0, 0.0, 0.0)))
        assertNull(box.segment(Vec3d(0.0, 0.5, 0.0), Vec3d(0.5, 0.0, 0.0)))
        assertNull(box.segment(Vec3d(0.0, 2.5, 0.0), Vec3d(4.0, 0.0, 0.0)))
        assertNull(box.segment(Vec3d(1.5, 0.5, 0.0), Vec3d(4.0, 0.0, 0.0)))
        assertNull(box.segment(Vec3d(1.0, 0.5, 0.0), Vec3d(4.0, 0.0, 0.0)))
        assertNull(box.segment(Vec3d(1.0, 0.5, 0.0), Vec3d(-4.0, 0.0, 0.0)))
        assertNull(box.segment(Vec3d(0.0, 0.5, 0.0), Vec3d(1.0, 0.0, 0.0)))
        assertNull(box.segment(Vec3d(0.0, 0.5, 0.0), Vec3d(0.0001, 0.0, 0.0)))
        assertEquals(Vec3d(1.0, 0.5, 0.50000005), box.segment(Vec3d(0.0, 0.5, 0.50000005), Vec3d(4.0, 0.0, 0.0)))
        assertNull(box.segment(Vec3d(0.0, 0.5, 0.5000002), Vec3d(4.0, 0.0, 0.0)))
    }

    @Test
    fun `render distance helpers`() {
        assertTrue(ProjectileMotion.near(1, 12.0))
        assertFalse(ProjectileMotion.near(2, 12.0))
        assertFalse(ProjectileMotion.near(1, 12.25))
        assertTrue(ProjectileMotion.within(63.9 * 63.9, 0.25 * 4.0 * 64.0))
        assertFalse(ProjectileMotion.within(64.0 * 64.0, 0.25 * 4.0 * 64.0))
    }

    @Test
    fun `view scale of ui options-video`() {
        assertEquals(1.25, VisibilityManager.viewScale(16, 10))
        assertEquals(2.5, VisibilityManager.viewScale(32, 0))
        assertEquals(1.0, VisibilityManager.viewScale(2, 12))
    }

    @Test
    fun `no distance limit beside the view scale rule`() {
        assertEquals(Double.MAX_VALUE, VisibilityManager.limit(-1))
        assertEquals(64.0 * 64.0, VisibilityManager.limit(4))
        // a ghast (box size 4) at 200 blocks with render distance 12: 4 × 64 × 1.5 = 384 blocks
        assertTrue(OptionsSpec.entityVisible(200.0 * 200.0, 4.0, VisibilityManager.viewScale(-1, 12)))
        assertFalse(OptionsSpec.entityVisible(384.0 * 384.0, 4.0, VisibilityManager.viewScale(-1, 12)))
    }

    @Test
    fun `keyframe state tracker`() {
        val state = AnimationState()
        assertFalse(state.started)
        assertEquals(Int.MIN_VALUE, state.start)
        state.fastForward(10, 1.0f)
        assertFalse(state.started)
        state.start(100)
        assertEquals(100, state.start)
        state.startIfStopped(120)
        assertEquals(100, state.start)
        assertEquals(0L, state.elapsed(100.019f))
        assertEquals(575L, state.elapsed(111.5f))
        assertEquals(525L, state.elapsed(110.5f))
        state.fastForward(7, 0.5f)
        assertEquals(97, state.start)
        state.animateWhen(false, 130)
        assertFalse(state.started)
        state.animateWhen(true, 130)
        assertEquals(130, state.start)
        state.stop()
        assertEquals(AnimationState.STOPPED, state.start)
    }

    @Test
    fun `binary animator active for 5 ticks`() {
        val animator = BinaryAnimator(10)
        repeat(5) { animator.tick(true) }
        assertEquals(4, animator.oldTicks)
        assertEquals(5, animator.ticks)
        assertEquals(0.3454915f, animator.factor(0.0f), 1.0E-4f)
        assertEquals(0.5f, animator.factor(1.0f), 1.0E-4f)
        repeat(20) { animator.tick(true) }
        assertEquals(10, animator.ticks)
        repeat(20) { animator.tick(false) }
        assertEquals(0, animator.ticks)
    }
}
