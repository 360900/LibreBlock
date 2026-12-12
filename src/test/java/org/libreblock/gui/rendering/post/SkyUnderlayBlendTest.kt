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
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings
import kotlin.test.assertEquals

/** The world target, cleared to transparent and later put over the sky, must look like drawing straight onto the sky (rendering/sky rules 25 and 39b; rendering/world-border statement 21). */
class SkyUnderlayBlendTest {
    private val sky = floatArrayOf(0.47f, 0.65f, 1.0f, 1.0f)

    private fun factor(function: BlendingFunctions, source: FloatArray) = when (function) {
        BlendingFunctions.ZERO -> 0.0f
        BlendingFunctions.ONE -> 1.0f
        BlendingFunctions.SOURCE_ALPHA -> source[3]
        BlendingFunctions.ONE_MINUS_SOURCE_ALPHA -> 1.0f - source[3]
        else -> throw IllegalArgumentException(function.name)
    }

    private fun blend(source: FloatArray, destination: FloatArray, sourceRGB: BlendingFunctions, destinationRGB: BlendingFunctions, sourceAlpha: BlendingFunctions, destinationAlpha: BlendingFunctions) = FloatArray(4) {
        if (it < 3) source[it] * factor(sourceRGB, source) + destination[it] * factor(destinationRGB, source)
        else source[3] * factor(sourceAlpha, source) + destination[3] * factor(destinationAlpha, source)
    }

    private fun translucent(source: FloatArray, destination: FloatArray) = DefaultSettings.TRANSLUCENT.let { blend(source, destination, it.sourceRGB, it.destinationRGB, it.sourceAlpha, it.destinationAlpha) }

    private fun underlay(world: FloatArray) = PostBlend.OVER.let { blend(world, sky, it.sourceRGB, it.destinationRGB, it.sourceAlpha, it.destinationAlpha) }

    private fun assertColor(expected: FloatArray, actual: FloatArray) {
        for (channel in 0 until 3) assertEquals(expected[channel], actual[channel], 1.0e-5f, "channel $channel")
    }

    @Test
    fun `a noon cloud bottom over the sky is drawn once by its alpha`() {
        val cloud = floatArrayOf(0.7f, 0.7f, 0.7f, 0.8f)
        val result = underlay(translucent(cloud, FloatArray(4)))
        assertColor(floatArrayOf(0.7f * 0.8f + 0.47f * 0.2f, 0.7f * 0.8f + 0.65f * 0.2f, 0.7f * 0.8f + 0.2f), result)
        assertColor(translucent(cloud, sky), result)
    }

    @Test
    fun `stacked translucent layers equal drawing them onto the sky`() {
        val first = floatArrayOf(0.2f, 0.4f, 0.9f, 0.5f)
        val second = floatArrayOf(1.0f, 1.0f, 1.0f, 0.3f)
        assertColor(translucent(second, translucent(first, sky)), underlay(translucent(second, translucent(first, FloatArray(4)))))
    }

    @Test
    fun `the world border adds its colour over terrain and over the sky`() {
        val border = floatArrayOf(0.1254902f, 0.627451f, 1.0f, 0.5f)
        val terrain = floatArrayOf(0.4f, 0.5f, 0.2f, 1.0f)
        fun wall(destination: FloatArray) = WorldBorderRenderer.WorldBorderLayer.settings.let { blend(border, destination, it.sourceRGB, it.destinationRGB, it.sourceAlpha, it.destinationAlpha) }
        assertColor(floatArrayOf(0.4f + 0.0627451f, 0.5f + 0.3137255f, 0.2f + 0.5f), underlay(wall(terrain)))
        assertColor(floatArrayOf(0.47f + 0.0627451f, 0.65f + 0.3137255f, 1.5f), underlay(wall(FloatArray(4))))
    }

    @Test
    fun `opaque pixels replace the sky and empty pixels keep it`() {
        val opaque = floatArrayOf(0.3f, 0.6f, 0.1f, 1.0f)
        assertColor(opaque, underlay(opaque))
        assertColor(sky, underlay(FloatArray(4)))
    }
}
