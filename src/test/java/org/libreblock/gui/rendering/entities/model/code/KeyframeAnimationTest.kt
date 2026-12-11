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


package org.libreblock.gui.rendering.entities.model.code

import org.libreblock.gui.rendering.entities.model.code.KeyframeAnimation.Keyframe
import org.libreblock.gui.rendering.entities.model.code.KeyframeAnimation.Target
import kotlin.test.Test
import kotlin.test.assertEquals

/** Test vectors of rendering/entity-models, keyframe animation tables. */
class KeyframeAnimationTest {

    private fun frames(vararg frames: Pair<Float, Float>, catmull: Boolean = false) = frames.map { Keyframe(it.first, floatArrayOf(it.second, 0.0f, 0.0f), catmull) }

    @Test
    fun `catmull rom applies to the segment ending at a C keyframe`() {
        val channel = KeyframeAnimation.Channel("leg", Target.ROTATION, listOf(
            Keyframe(0.5f, floatArrayOf(-45.0f, 0.0f, 0.0f), false),
            Keyframe(0.55f, floatArrayOf(-45.0f, 0.0f, 0.0f), false),
            Keyframe(0.6f, floatArrayOf(-92.5f, 0.0f, 0.0f), true),
            Keyframe(0.7f, floatArrayOf(-90.0f, 0.0f, 0.0f), false),
        ))
        assertEquals(-68.90625f, channel.sample(0.575f)[0], 1.0E-4f)
        val linear = KeyframeAnimation.Channel("leg", Target.ROTATION, frames(0.55f to -45.0f, 0.6f to -92.5f))
        assertEquals(-68.75f, linear.sample(0.575f)[0], 1.0E-4f)
    }

    @Test
    fun `elapsed time truncates to whole milliseconds`() {
        assertEquals(0.0f, KeyframeAnimation.elapsed(100.019f, 100.0f))
        assertEquals(0.575f, KeyframeAnimation.elapsed(111.5f, 100.0f), 1.0E-6f)
    }

    @Test
    fun `scale sample at half amplitude`() {
        val animation = KeyframeAnimation.parse(1.0f, false, "`body` scale 0:(1,1,1.2)L")
        val pose = ModelPose(EntityMesh.mesh(16, 16) { part("body") })
        animation.apply(pose, 0.0f, 0.5f)
        assertEquals(1.1f, pose["body"].sz, 1.0E-6f)
        assertEquals(1.0f, pose["body"].sx)
    }

    @Test
    fun `walk amplitude is speed times factor capped at one`() {
        val animation = KeyframeAnimation.parse(1.0f, true, "`body` rotation 0:(10,0,0)L; 1:(10,0,0)L")
        val pose = ModelPose(EntityMesh.mesh(16, 16) { part("body") })
        animation.walk(pose, 0.0f, 0.2f, 16.5f, 2.5f)
        assertEquals(Math.toRadians(5.0).toFloat(), pose["body"].pitch, 1.0E-6f)
    }

    @Test
    fun `position samples negate Y`() {
        val animation = KeyframeAnimation.parse(1.0f, false, "`leg` position 0:(0,0,0)L; 0.25:(−1,2,−1)L")
        val pose = ModelPose(EntityMesh.mesh(16, 16) { part("leg", -2, 21, -4) })
        animation.apply(pose, 0.25f)
        assertEquals(-3.0f, pose["leg"].x)
        assertEquals(19.0f, pose["leg"].y)
        assertEquals(-5.0f, pose["leg"].z)
    }
}
