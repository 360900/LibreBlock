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

package org.libreblock.gui.rendering.post

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderRenderer
import org.libreblock.gui.rendering.chunk.breaking.BlockBreakRenderer
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** rendering/shaders-core 8: the background is already present when translucent features draw. */
class SkyCompositionTest {
    private val sky = floatArrayOf(0.47f, 0.65f, 1.0f, 1.0f)
    private val stone = floatArrayOf(0.3f, 0.6f, 0.1f, 1.0f)
    private val ice = floatArrayOf(0.2f, 0.4f, 0.9f, 0.5f)

    private fun factor(function: BlendingFunctions, source: FloatArray, destination: FloatArray, channel: Int) = when (function) {
        BlendingFunctions.ZERO -> 0.0f
        BlendingFunctions.ONE -> 1.0f
        BlendingFunctions.SOURCE_COLOR -> source[channel]
        BlendingFunctions.DESTINATION_COLOR -> destination[channel]
        BlendingFunctions.SOURCE_ALPHA -> source[3]
        BlendingFunctions.ONE_MINUS_SOURCE_ALPHA -> 1.0f - source[3]
        else -> throw IllegalArgumentException(function.name)
    }

    private fun RenderSettings.blend(source: FloatArray, destination: FloatArray): FloatArray {
        if (!blending) return source
        return FloatArray(4) {
            source[it] * factor(if (it < 3) sourceRGB else sourceAlpha, source, destination, it) +
                destination[it] * factor(if (it < 3) destinationRGB else destinationAlpha, source, destination, it)
        }
    }

    private fun translucent(source: FloatArray, destination: FloatArray) = DefaultSettings.TRANSLUCENT.blend(source, destination)

    private fun present(world: FloatArray) = WorldFramebuffer.PRESENT.blend(world, sky)

    private fun assertColor(expected: FloatArray, actual: FloatArray) {
        for (channel in expected.indices) assertEquals(expected[channel], actual[channel], 1.0e-5f, "channel $channel")
    }

    /** rendering/sky 25, 39b */
    @Test
    fun `a noon cloud bottom over the sky is drawn once by its alpha`() {
        val cloud = floatArrayOf(0.7f, 0.7f, 0.7f, 0.8f)
        val result = present(translucent(cloud, sky))
        assertColor(floatArrayOf(0.7f * 0.8f + 0.47f * 0.2f, 0.7f * 0.8f + 0.65f * 0.2f, 0.7f * 0.8f + 0.2f), result)
        assertColor(translucent(cloud, sky), result)
    }

    @Test
    fun `stacked translucent layers equal drawing them onto the sky`() {
        val second = floatArrayOf(1.0f, 1.0f, 1.0f, 0.3f)
        assertColor(floatArrayOf(0.5345f, 0.6675f, 0.965f, 1.0f), present(translucent(second, translucent(ice, sky))))
    }

    /** rendering/world-border 21 */
    @Test
    fun `the world border adds its colour over terrain and over the sky`() {
        val border = floatArrayOf(0.1254902f, 0.627451f, 1.0f, 0.5f)
        val terrain = floatArrayOf(0.4f, 0.5f, 0.2f, 1.0f)
        fun wall(destination: FloatArray) = present(WorldBorderRenderer.WorldBorderLayer.settings.blend(border, destination))
        assertColor(floatArrayOf(0.4f + 0.0627451f, 0.5f + 0.3137255f, 0.2f + 0.5f), wall(terrain))
        assertColor(floatArrayOf(0.47f + 0.0627451f, 0.65f + 0.3137255f, 1.5f), wall(sky))
    }

    @Test
    fun `opaque pixels replace the sky and empty pixels keep it`() {
        // rendering/shaders-core 8, 42: overwrite at far depth, never alpha-test the solid destination.
        val blit = SkyRenderer.BlitLayer.settings
        assertTrue(blit.depthTest && blit.depthMask)
        assertEquals(DepthFunctions.GREATER_OR_EQUAL, blit.depth)
        assertFalse(blit.blending)
        assertFalse(blit.polygonOffset)
        assertColor(stone, present(OpaqueLayer.settings.blend(stone, sky)))
        assertColor(sky, present(blit.blend(sky, FloatArray(4))))
    }

    /** rendering/terrain 84–86, 109; rendering/block-breaking-outline 19 (stage 4 stone and translucent block). */
    @Test
    fun `solid cracks precede sky blit and translucent cracks precede classic terrain or enter OIT`() {
        val solid = BlockBreakRenderer.SolidDestroyLayer
        val translucent = BlockBreakRenderer.TranslucentDestroyLayer
        val order = listOf(SkyRenderer.BackgroundLayer, OpaqueLayer, solid, SkyRenderer.BlitLayer, translucent, TranslucentLayer)
        assertTrue(order.zipWithNext().all { (a, b) -> a.priority < b.priority })
        assertEquals(order, order.filter { it.transparency.inOrder(false) })
        assertEquals(order.take(4), order.filter { it.transparency.inOrder(true) })
        assertEquals(listOf(translucent, TranslucentLayer), order.filter { it.transparency.inPass(true) })
        for (settings in listOf(solid.settings, translucent.settings)) {
            assertTrue(settings.depthTest && settings.faceCulling && settings.polygonOffset)
            assertFalse(settings.depthMask)
            assertEquals(DepthFunctions.GREATER_OR_EQUAL, settings.depth)
            assertEquals(1.0f, settings.polygonOffsetFactor)
            assertEquals(10.0f, settings.polygonOffsetUnit)
        }
    }

    /** rendering/shaders-core 32 and rendering/post-effects 34, 36: crack alpha replaces alpha, not scene coverage. */
    @Test
    fun `classic cracks multiply the backing once and leave the ice contribution intact`() {
        for (alpha in listOf(0.25f, 0.5f, 1.0f)) {
            val crack = floatArrayOf(0.25f, 0.25f, 0.25f, alpha)
            val solid = BlockBreakRenderer.SolidDestroyLayer.settings.blend(crack, stone)
            assertColor(floatArrayOf(0.15f, 0.3f, 0.05f, alpha), present(solid))

            fun crackedIce(background: FloatArray) = present(translucent(ice, BlockBreakRenderer.TranslucentDestroyLayer.settings.blend(crack, background)))
            assertColor(floatArrayOf(0.2175f, 0.3625f, 0.7f, 0.5f + 0.5f * alpha), crackedIce(sky))
            assertColor(floatArrayOf(0.175f, 0.35f, 0.475f, 0.5f + 0.5f * alpha), crackedIce(stone))
        }
        assertFalse(WorldFramebuffer.PRESENT.blending)
        assertFalse(WorldFramebuffer.PRESENT.depthTest)
        assertFalse(WorldFramebuffer.PRESENT.depthMask)
    }
}
