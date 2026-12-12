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

import org.libreblock.data.entities.entities.LightningBolt
import org.libreblock.gui.rendering.renderer.renderer.DefaultRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LightningBoltRendererTest {

    @Test
    fun onlyTheEntityRendererDrawsTheBolt() {
        assertTrue(DefaultRenderer.play.none { "Lightning" in it::class.java.name })
    }

    @Test
    fun visibleWithinSixtyFourBlocksTimesTheViewScale() {
        assertTrue(LightningBolt.visible(63.9 * 63.9, 1.0))
        assertFalse(LightningBolt.visible(64.0 * 64.0, 1.0))
        assertTrue(LightningBolt.visible(159.9 * 159.9, 2.5))
        assertFalse(LightningBolt.visible(160.0 * 160.0, 2.5))
    }

    @Test
    fun additiveCulledDepthWritingState() {
        val settings = LightningBoltRenderer.SETTINGS
        assertTrue(settings.blending)
        assertEquals(BlendingFunctions.SOURCE_ALPHA, settings.sourceRGB)
        assertEquals(BlendingFunctions.ONE, settings.destinationRGB)
        assertEquals(BlendingFunctions.SOURCE_ALPHA, settings.sourceAlpha)
        assertEquals(BlendingFunctions.ONE, settings.destinationAlpha)
        assertTrue(settings.faceCulling)
        assertTrue(settings.depthTest)
        assertTrue(settings.depthMask)
    }

    @Test
    fun sideQuadsFaceOutwards() {
        for (segment in SpriteEntityLogic.Lightning.segments(42L)) {
            for (quad in SpriteEntityLogic.Lightning.quads(segment)) {
                val triangles = LightningBoltRenderer.QUAD_TRIANGLES.map { quad[it] }.chunked(3)
                for ((a, b, c) in triangles) {
                    val ux = b.x - a.x; val uy = b.y - a.y; val uz = b.z - a.z
                    val vx = c.x - a.x; val vy = c.y - a.y; val vz = c.z - a.z
                    val nx = uy * vz - uz * vy
                    val nz = ux * vy - uy * vx
                    val t = ((a.y + b.y + c.y) / 3.0f - 16.0f * segment.index) / 16.0f
                    val mx = (a.x + b.x + c.x) / 3.0f - (segment.lowerX + t * (segment.upperX - segment.lowerX))
                    val mz = (a.z + b.z + c.z) / 3.0f - (segment.lowerZ + t * (segment.upperZ - segment.lowerZ))
                    assertTrue(nx * mx + nz * mz > 0.0f, "inward face in $segment")
                }
            }
        }
    }
}
