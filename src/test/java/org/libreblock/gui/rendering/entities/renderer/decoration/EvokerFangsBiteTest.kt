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


package org.libreblock.gui.rendering.entities.renderer.decoration

import org.libreblock.data.entities.entities.monster.EvokerFangs.Companion.bite
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Bite progress and pre-scale vectors of other/gaps-13. */
class EvokerFangsBiteTest {
    private val ulp24 = 1.0f / (1 shl 24)

    private fun scale(bite: Float): Float {
        val pose = ModelPose(EvokerFangsRenderer.MESH)
        EvokerFangsRenderer.animate(pose, bite)
        return pose[EntityMesh.ROOT].sx
    }

    @Test
    fun notStarted() {
        for (life in listOf(22, 10, 2, -5)) for (a in listOf(0.0f, 0.5f, 1.0f)) assertEquals(0.0f, bite(false, life, a))
    }

    @Test
    fun progress() {
        assertEquals(0.0f, bite(true, 22, 0.0f))
        assertEquals(0.024999976f, bite(true, 22, 0.5f))
        assertEquals(0.05f, bite(true, 21, 0.0f), 1e-6f)
        assertEquals(Math.nextDown(0.4f), bite(true, 14, 0.0f))
        assertEquals(0.39999997615814209, bite(true, 14, 0.0f).toDouble())
        assertEquals(1.0f, scale(bite(true, 14, 0.0f)))
        assertEquals(0.6f, bite(true, 10, 0.0f), 1e-6f)
    }

    @Test
    fun shrinking() {
        assertEquals(0.9f, bite(true, 4, 0.0f))
        assertEquals(1.0f, scale(bite(true, 4, 0.0f)))
        assertEquals(0.925f, bite(true, 4, 0.5f), 1e-6f)
        assertEquals(0.75f, scale(bite(true, 4, 0.5f)), 1e-5f)
        assertEquals(0.95f, bite(true, 3, 0.0f), 1e-6f)
        assertEquals(0.5f, scale(bite(true, 3, 0.0f)), 1e-5f)
        assertEquals(0.975f, bite(true, 3, 0.5f), 1e-6f)
        assertEquals(0.25f, scale(bite(true, 3, 0.5f)), 1e-5f)
    }

    @Test
    fun done() {
        for (a in listOf(0.0f, 0.3f, 0.999f, 1.0f)) {
            assertEquals(1.0f, bite(true, 2, a))
            assertEquals(0.0f, scale(bite(true, 2, a)))
            assertEquals(1.0f, bite(true, 22 - 20, a))
        }
        assertEquals(1.0f, bite(true, -5, 0.5f))
    }

    @Test
    fun frozen() {
        assertEquals(0.05f, bite(true, 22, 1.0f), 1e-6f)
    }

    @Test
    fun firstFrameAfterOneTick() {
        assertEquals(0.065f, bite(true, 21, 0.3f), 1e-6f)
    }

    @Test
    fun floatEdges() {
        assertEquals(0.0f, bite(true, 22, Math.scalb(1.0f, -20)))
        assertEquals(Math.scalb(1.0f, -23), bite(true, 22, Math.scalb(1.0f, -19)))
        assertEquals(0.9f, bite(true, 4, ulp24))
        assertEquals(1.0f, scale(bite(true, 4, ulp24)))
        assertEquals(Math.nextUp(0.9f), bite(true, 4, 3 * ulp24))
        assertTrue(scale(bite(true, 4, 3 * ulp24)) < 1.0f)
        assertEquals(1.0f, bite(true, 3, 1.0f - 10 * ulp24))
        assertEquals(0.0f, scale(bite(true, 3, 1.0f - 10 * ulp24)))
        assertEquals(1.0f - ulp24, bite(true, 3, 1.0f - 11 * ulp24))
        assertTrue(scale(bite(true, 3, 1.0f - 11 * ulp24)) > 0.0f)
    }

    /** Statement 5: renders at time t after the event frame's render see n + a = t + f + k. */
    private fun render(t: Double, f: Double, k: Int): Float {
        val total = t + f + k
        val n = floor(total).toInt()
        return bite(true, 22 - n, (total - n).toFloat())
    }

    /** Ticks of time before the removal render at t = 22 whose bite passes [filter], sampled every 1/100 tick. */
    private fun span(f: Double, k: Int, filter: (Float) -> Boolean) = (0 until 2200).count { filter(render(it / 100.0, f, k)) } / 100.0

    @Test
    fun timelineWithoutTick() {
        assertEquals(0.0125f, render(0.0, 0.25, 0), 1e-6f)
        assertEquals(19.75, span(0.25, 0) { it != 0.0f && it < 1.0f }, 1e-9)
        assertEquals(2.25, span(0.25, 0) { it == 1.0f }, 1e-9)
    }

    @Test
    fun timelineWithTick() {
        assertEquals(0.0625f, render(0.0, 0.25, 1), 1e-6f)
        assertEquals(18.75, span(0.25, 1) { it != 0.0f && it < 1.0f }, 1e-9)
        assertEquals(3.25, span(0.25, 1) { it == 1.0f }, 1e-9)
    }
}
