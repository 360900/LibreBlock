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

package org.libreblock.gui.rendering.light.updater.normal

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.dimension.AmbientLight
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.gui.rendering.camera.fog.FogCalculator
import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LightTextureTest {
    private val overworld = EnvColor.rgb(0x0a0a0a)

    private fun bytes(inputs: LightTexture.Inputs, block: Int, sky: Int) = LightTexture.texel(inputs, block, sky).map { LightTexture.quantize(it) }

    @Test
    fun `clear noon`() {
        val noon = LightTexture.Inputs(skyFactor = 1.0f, ambient = overworld)
        assertEquals(listOf(24, 24, 24), bytes(noon, 0, 0))
        assertEquals(listOf(108, 108, 108), bytes(noon, 0, 7))
    }

    @Test
    fun `clear night`() {
        val night = LightTexture.Inputs(skyFactor = 0.24f, skyColor = EnvColor.rgb(0x7a7aff), ambient = overworld)
        assertEquals(listOf(71, 71, 129), bytes(night, 0, 15))
    }

    @Test
    fun `night vision`() {
        val inputs = LightTexture.Inputs(skyFactor = 1.0f, ambient = overworld, nightVision = 1.0f)
        assertEquals(listOf(201, 201, 201), bytes(inputs, 0, 0))
    }

    @Test
    fun `night vision scale at the rebuild`() {
        assertEquals(0.5237f, FogCalculator.nightVision(100, 1.0f), 1.0e-4f)
        assertEquals(1.0f, FogCalculator.nightVision(-1, 1.0f))
    }

    @Test
    fun `gameplay brightness`() {
        assertEquals(0.1795f, AmbientLight(0.0f)[7], 1.0e-4f)
        assertEquals(0.2615f, AmbientLight(0.1f)[7], 1.0e-4f)
        assertEquals(0.3846f, AmbientLight(0.25f)[7], 1.0e-4f)
    }

    @Test
    fun `darkness inputs`() {
        assertEquals(0.25f, LightTexture.darknessOption(0.5f))
        assertEquals(0.5f, LightTexture.brightness(0.5f, 0.0f, 1.0f))
        assertEquals(0.0f, LightTexture.brightness(0.5f, 1.0f, 1.0f))
        assertEquals(0.45f, LightTexture.darknessScale(1, 1.0f, 1.0f), 1.0e-6f)
        assertEquals(0.0f, LightTexture.darknessScale(41, 1.0f, 1.0f))
        assertEquals(0.0f, LightTexture.darknessScale(1, 0.0f, 1.0f))
    }

    @Test
    fun `boss darkening and darkness subtract`() {
        val dark = LightTexture.Inputs(skyFactor = 1.0f, ambient = overworld, bossDarkening = 1.0f, brightness = 0.0f)
        val color = LightTexture.texel(dark, 0, 15)
        assertEquals((0.039215688f + 1.0f) * 0.7f, color[0], 1.0e-6f)
        assertEquals(1.0f * 0.6f + 0.039215688f * 0.6f, color[1], 1.0e-6f)
        val black = LightTexture.texel(LightTexture.Inputs(skyFactor = 1.0f, darknessScale = 1.0f), 0, 15)
        assertEquals(listOf(0.0f, 0.0f, 0.0f), black.toList())
    }

    @Test
    fun `block light color`() {
        val inputs = LightTexture.Inputs(skyFactor = 0.0f, brightness = 0.0f, blockFactor = 1.0f)
        val full = LightTexture.texel(inputs, 15, 0)
        assertEquals(1.0f, full[0], 1.0e-6f)
        assertEquals(0xd8 / 255.0f + (1.0f - 0xd8 / 255.0f) * 0.9f, full[1], 1.0e-6f)
    }

    @Test
    fun `flicker step`() {
        assertEquals((0.0f + (0.75f - 0.25f) * 0.5f * 0.5f * 0.1f) * 0.9f, LightTexture.flicker(0.0f, 0.75f, 0.25f, 0.5f, 0.5f))
    }

    @Test
    fun `end flash adds to the sky factor at partial tick 1`() {
        // previous intensity 0, current 1: the frame at partial 0.4 would interpolate to 0.4, the rebuild reads the current tick's 1
        val clock = LightTextureClock()
        assertFalse(clock.frame())
        clock.tick()
        assertTrue(clock.frame())
        assertEquals(1.24f, LightTexture.skyFactor(0.24f, 1.0f, false, false))
        assertFalse(clock.frame())
        assertEquals(0.24f + 1.0f / 3.0f, LightTexture.skyFactor(0.24f, 1.0f, false, true))
        assertEquals(0.24f, LightTexture.skyFactor(0.24f, 1.0f, true, false))
    }

    @Test
    fun `a light level that is not a number is stored as 0`() {
        assertEquals(0, LightTexture.quantize(Float.NaN))
        assertEquals(128, LightTexture.quantize(0.5f))
        assertEquals(255, LightTexture.quantize(2.0f))
    }

    @Test
    fun `a texel allocates its colour and nothing else`() {
        val inputs = LightTexture.Inputs(skyFactor = 0.24f, ambient = overworld)
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        fun allocated(): Long {
            val before = threads.currentThreadAllocatedBytes
            repeat(1000) { LightTexture.texel(inputs, it and 15, (it shr 4) and 15) }
            return (threads.currentThreadAllocatedBytes - before) / 1000
        }
        allocated()
        val bytes = allocated()
        assertTrue(bytes <= 40, "$bytes bytes per texel")
    }
}
