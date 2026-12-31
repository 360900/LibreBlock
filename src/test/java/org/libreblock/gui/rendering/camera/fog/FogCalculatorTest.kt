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

package org.libreblock.gui.rendering.camera.fog

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.world.environment.AttributeModifier.Override
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.EnvironmentInput
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.libreblock.data.world.environment.EnvironmentAttributes as A

/** Test vectors of rendering/sky: fog. */
class FogCalculatorTest {
    private val overworld = DimensionEnvironment.SHIPPED[DimensionEnvironment.OVERWORLD]!!

    private fun plains(chunks: Int, rain: Float = 0.0f, thunder: Float = 0.0f): FogInput {
        val biome: org.libreblock.data.world.environment.AttributeMap = mapOf(A.SKY_COLOR to Override(EnvColor.rgb(0x78a7ff)))
        val env = EnvironmentInput(overworld, DimensionEnvironment.OVERWORLD, true, { _, _, _ -> biome }, biome.keys, 6000, rain, thunder * rain)
        fun <T : Any> get(attribute: org.libreblock.data.world.environment.EnvironmentAttribute<T>) = Environment.evaluate(attribute, env, Vec3d(0.0, 64.0, 0.0))
        return FogInput(
            renderChunks = chunks, fogColor = get(A.FOG_COLOR), fogStart = get(A.FOG_START), fogEnd = get(A.FOG_END), skyFogEnd = get(A.SKY_FOG_END), cloudFogEnd = get(A.CLOUD_FOG_END),
            skyColor = get(A.SKY_COLOR), sunrise = get(A.SUNRISE_SUNSET_COLOR), sunAngle = get(A.SUN_ANGLE), rain = rain, thunder = thunder * rain, forward = Vec3d(0.0, 0.0, -1.0),
        )
    }

    private fun assertColor(r: Float, g: Float, b: Float, actual: EnvColor, delta: Float = 0.002f) {
        assertEquals(r, actual.r, delta, "red of $actual")
        assertEquals(g, actual.g, delta, "green of $actual")
        assertEquals(b, actual.b, delta, "blue of $actual")
    }

    private fun assertDistances(start: Float, end: Float, sky: Float, cloud: Float, result: FogResult) {
        assertEquals(start, result.start, 0.0001f, "start")
        assertEquals(end, result.end, 0.0001f, "end")
        assertEquals(sky, result.skyEnd, 0.0001f, "sky end")
        assertEquals(cloud, result.cloudEnd, 0.0001f, "cloud end")
    }

    @Test
    fun `atmospheric fog color blends toward the sky`() {
        assertEquals(0xb5d1ff, FogCalculator.calculate(plains(12)).color.rgb())
        assertEquals(0xc0d8ff, FogCalculator.calculate(plains(32)).color.rgb())
        assertColor(0.375f, 0.422f, 0.600f, FogCalculator.calculate(plains(32, rain = 1.0f)).color)
        assertColor(0.186f, 0.209f, 0.298f, FogCalculator.calculate(plains(32, rain = 1.0f, thunder = 1.0f)).color)
    }

    @Test
    fun `boss world fog keeps the attribute blend`() {
        val result = FogCalculator.calculate(plains(12).copy(bossFog = true))
        assertEquals(0xb5d1ff, result.color.rgb())
        assertDistances(0.0f, 96.0f, 96.0f, 96.0f, result)
        assertTrue(result.skipSky)
        assertDistances(10.0f, 96.0f, 96.0f, 96.0f, FogCalculator.calculate(FogInput(fogStart = 40.0f, fogEnd = 200.0f, bossFog = true, renderChunks = 32)))
        val water = FogCalculator.calculate(FogInput(type = FogType.WATER, bossFog = true))
        assertDistances(-8.0f, 24.0f, 24.0f, 24.0f, water)
        assertTrue(water.skipSky)
    }

    @Test
    fun `darkness and blindness darken the fog color`() {
        val darkness = FogCalculator.calculate(plains(12).copy(darkness = 0.5f))
        assertColor(0.1779f, 0.2047f, 0.25f, darkness.color)
        assertDistances(77.625f, 103.5f, 103.5f, 103.5f, darkness)
        assertColor(0.1779f, 0.2047f, 0.25f, FogCalculator.calculate(plains(12).copy(blindness = 10)).color)
        assertEquals(0x000000, FogCalculator.calculate(plains(12).copy(blindness = 20)).color.rgb())
    }

    @Test
    fun `nether fog distances`() {
        assertDistances(10.0f, 96.0f, 512.0f, 2048.0f, FogCalculator.calculate(FogInput(fogStart = 10.0f, fogEnd = 96.0f, renderChunks = 32)))
    }

    @Test
    fun `water fog`() {
        val clear = FogCalculator.calculate(FogInput(type = FogType.WATER, waterVision = 0.0f))
        assertEquals(0x050533, clear.color.rgb())
        assertDistances(-8.0f, 24.0f, 24.0f, 24.0f, clear)
        val adapted = FogCalculator.calculate(FogInput(type = FogType.WATER, waterVision = FogCalculator.waterVision(600)))
        assertEquals(0x1919ff, adapted.color.rgb())
        assertEquals(-8.0f, adapted.start)
        assertEquals(96.0f, adapted.end)
        assertFalse(adapted.skipSky)
    }

    @Test
    fun `lava and powder snow fog`() {
        val lava = FogCalculator.calculate(FogInput(type = FogType.LAVA))
        assertEquals(0x991900, lava.color.rgb())
        assertDistances(0.25f, 1.0f, 1.0f, 1.0f, lava)
        assertDistances(0.0f, 5.0f, 5.0f, 5.0f, FogCalculator.calculate(FogInput(type = FogType.LAVA, fireResistance = true)))
        assertDistances(-8.0f, 96.0f, 96.0f, 96.0f, FogCalculator.calculate(FogInput(type = FogType.LAVA, spectator = true)))
        val snow = FogCalculator.calculate(FogInput(type = FogType.POWDER_SNOW))
        assertEquals(0x9fbbcc, snow.color.rgb())
        assertEquals(0.0f, snow.start)
        assertEquals(2.0f, snow.end)
    }

    @Test
    fun `lava and powder snow keep their fog under blindness and darkness`() {
        val lava = FogCalculator.calculate(FogInput(type = FogType.LAVA, blindness = 300, renderChunks = 12))
        assertEquals(0x991900, lava.color.rgb())
        assertDistances(0.25f, 1.0f, 1.0f, 1.0f, lava)
        val snow = FogCalculator.calculate(FogInput(type = FogType.POWDER_SNOW, darkness = 1.0f, renderChunks = 12))
        assertEquals(0x9fbbcc, snow.color.rgb())
        assertDistances(0.0f, 2.0f, 2.0f, 2.0f, snow)
    }

    @Test
    fun `blindness and darkness distances`() {
        val water = FogCalculator.calculate(FogInput(type = FogType.WATER, blindness = 300, renderChunks = 12))
        assertDistances(1.25f, 5.0f, 4.0f, 4.0f, water)
        assertEquals(0x000000, water.color.rgb())
        assertDistances(1.25f, 5.0f, 4.0f, 4.0f, FogCalculator.calculate(FogInput(blindness = 300, darkness = 1.0f, renderChunks = 12)))
        assertDistances(1.25f, 5.0f, 4.0f, 4.0f, FogCalculator.calculate(FogInput(blindness = 300, renderChunks = 12)))
        assertEquals(0x000000, FogCalculator.calculate(FogInput(blindness = 300, fogColor = EnvColor.WHITE, renderChunks = 12)).color.rgb())
        assertDistances(24.625f, 98.5f, 78.8f, 78.8f, FogCalculator.calculate(FogInput(blindness = 10, renderChunks = 12)))
        assertDistances(11.25f, 15.0f, 15.0f, 15.0f, FogCalculator.calculate(FogInput(darkness = 1.0f, renderChunks = 12)))
        assertEquals(5.0f, FogCalculator.blindnessDistance(-1, 192.0f))
    }

    /** Below 4 chunks only the sunrise term is skipped, e = 3 gives f = 1 − 0.3203125^0.25 */
    @Test
    fun `fog color blends toward the sky below 4 chunks`() {
        val input = FogInput(fogColor = EnvColor.WHITE, skyColor = EnvColor.BLACK, sunrise = EnvColor(1.0f, 0.0f, 0.0f, 1.0f), forward = Vec3d(1.0, 0.0, 0.0), renderChunks = 3)
        assertColor(0.7523f, 0.7523f, 0.7523f, FogCalculator.color(input))
    }

    @Test
    fun `boss darkening of the fog color`() {
        assertColor(0.527f, 0.508f, 0.600f, FogCalculator.color(FogInput(fogColor = EnvColor.rgb(0xc0d8ff), skyColor = EnvColor.rgb(0xc0d8ff), renderChunks = 2, bossDarkening = 1.0f)))
    }

    @Test
    fun `rain fog and ends`() {
        assertDistances(-160.0f, 768.0f, 512.0f, 2048.0f, FogCalculator.calculate(FogInput(rainFog = 1.0f, renderChunks = 32)))
        assertEquals(1.0f, FogCalculator.rainFog(0.0f, 1.0f, 15, true, 5.0f))
        assertEquals(0.1f, FogCalculator.rainFog(0.0f, 1.0f, 15, false, 1.0f), 0.00001f)
        assertEquals(0.0f, FogCalculator.rainFog(0.0f, 1.0f, 8, true, 1.0f))
        for ((ticks, expected) in mapOf(1.0f to 0.2f, 5.0f to 1.0f, 7.5f to 1.5f, 10.0f to 2.0f, 15.0f to 3.0f)) {
            assertEquals(expected, FogCalculator.rainFog(0.0f, 1.0f, 15, true, ticks), 1.0E-6f)
        }
        assertEquals(1.8f, FogCalculator.rainFog(2.0f, 1.0f, 15, true, 1.0f), 1.0E-6f)
        assertEquals(-1.0f, FogCalculator.rainFog(1.0f, 0.0f, 15, true, 10.0f), 1.0E-6f)
    }

    @Test
    fun `cloud fog end`() {
        assertEquals(96.0f, FogCalculator.calculate(FogInput(type = FogType.WATER, waterVision = 1.0f)).cloudEnd)
        assertEquals(4.0f, FogCalculator.calculate(FogInput(blindness = -1)).cloudEnd)
        assertEquals(2048.0f, FogCalculator.calculate(FogInput(cloudRangeChunks = 128, cloudFogEnd = 2048.0f)).cloudEnd)
    }

    @Test
    fun `render distance fog`() {
        val far = FogCalculator.calculate(FogInput(renderChunks = 12))
        assertEquals(172.8f, far.renderStart, 0.0001f)
        assertEquals(192.0f, far.renderEnd)
        val near = FogCalculator.calculate(FogInput(renderChunks = 4))
        assertEquals(57.6f, near.renderStart, 0.0001f)
        assertEquals(64.0f, near.renderEnd)
    }

    @Test
    fun `void darkness`() {
        assertEquals(0.5f, FogCalculator.voidDarkness(-48.0, -64, false))
        assertColor(0.25f, 0.25f, 0.25f, FogCalculator.color(FogInput(fogColor = EnvColor.WHITE, skyColor = EnvColor.WHITE, renderChunks = 2, cameraY = -48.0)))
        assertEquals(1.0f, FogCalculator.voidDarkness(-65.0, -64, true))
    }

    @Test
    fun `water vision and night vision`() {
        assertEquals(0.0f, FogCalculator.waterVision(0))
        assertEquals(1.0f, FogCalculator.waterVision(600))
        assertEquals(0.6f, FogCalculator.waterVision(100))
        assertEquals(10, FogCalculator.tickWaterVision(0, eyeInWater = true, spectator = true))
        assertEquals(600, FogCalculator.tickWaterVision(600, eyeInWater = true, spectator = false))
        assertEquals(0, FogCalculator.tickWaterVision(5, eyeInWater = false, spectator = false))
        assertEquals(0.5237f, FogCalculator.nightVision(100, 1.0f), 0.0001f)
        assertEquals(1.0f, FogCalculator.nightVision(-1, 0.5f))
        assertEquals(1.0f, FogCalculator.nightVision(201, 0.5f))
    }

    @Test
    fun `near plane extent`() {
        val (height, width) = FogCalculator.nearPlane(70.0f, 1920, 1080)
        assertEquals(0.03501, height, 0.00001)
        assertEquals(0.06224, width, 0.00001)
    }

    @Test
    fun `fog type of a camera inside a shallow lava block`() {
        val lava = FogCalculator.Fluid(FogType.LAVA, 4.0 / 9.0, false)
        val (height, width) = FogCalculator.nearPlane(70.0f, 1920, 1080)
        val type = FogCalculator.type(Vec3d(0.5, 64.95, 0.5), Vec3d(0.0, 0.0, 1.0), Vec3d(0.0, 1.0, 0.0), Vec3d(1.0, 0.0, 0.0), height, width, { _, y, _ -> if (y == 64) lava else null }, { _, _, _ -> false })
        assertEquals(FogType.ATMOSPHERIC, type)
        val water = FogCalculator.Fluid(FogType.WATER, 0.8888, true)
        assertEquals(FogType.WATER, FogCalculator.type(Vec3d(0.5, 64.5, 0.5), Vec3d(0.0, 0.0, 1.0), Vec3d(0.0, 1.0, 0.0), Vec3d(1.0, 0.0, 0.0), height, width, { _, y, _ -> if (y == 64) water else null }, { _, _, _ -> false }))
        assertEquals(FogType.POWDER_SNOW, FogCalculator.type(Vec3d(0.5, 64.5, 0.5), Vec3d(0.0, 0.0, 1.0), Vec3d(0.0, 1.0, 0.0), Vec3d(1.0, 0.0, 0.0), height, width, { _, _, _ -> null }, { _, y, _ -> y == 64 }))
    }

    private fun assertColor(expected: EnvColor, actual: EnvColor) {
        assertEquals(expected.r, actual.r, 1.0e-5f)
        assertEquals(expected.g, actual.g, 1.0e-5f)
        assertEquals(expected.b, actual.b, 1.0e-5f)
    }

    @Test
    fun `improved fog blends terrain toward the sky pixel`() {
        val terrain = EnvColor(0.2f, 0.2f, 0.2f)
        val fog = EnvColor(0.7f, 0.8f, 1.0f)
        val sky = EnvColor(0.4f, 0.6f, 1.0f)
        assertColor(EnvColor(0.5325f, 0.675f, 0.96f), FogCalculator.fragment(terrain, 0.95f, 0.0f, fog, sky, true))
        assertColor(EnvColor(0.675f, 0.77f, 0.96f), FogCalculator.fragment(terrain, 0.95f, 0.0f, fog, sky, false))
        assertColor(sky, FogCalculator.fragment(terrain, 0.5f, 1.0f, fog, sky, true))
    }

    @Test
    fun `disabled fog uploads sentinel values`() {
        val state = FogState().apply {
            enabled = false
            color = EnvColor.WHITE
            start = 1.0f; end = 2.0f; renderStart = 3.0f; renderEnd = 4.0f; skyEnd = 5.0f; cloudEnd = 6.0f
        }
        assertEquals(0.0f, state.uniformColor.x)
        assertEquals(0.0f, state.uniformColor.y)
        assertEquals(0.0f, state.uniformColor.z)
        assertEquals(0.0f, state.uniformColor.w)
        for (value in listOf(state.uniformStart, state.uniformEnd, state.uniformRenderStart, state.uniformRenderEnd, state.uniformSkyEnd, state.uniformCloudEnd)) {
            assertEquals(Float.MAX_VALUE, value)
        }
        state.enabled = true
        assertEquals(1.0f, state.uniformColor.w)
        assertEquals(1.0f, state.uniformStart)
        assertEquals(6.0f, state.uniformCloudEnd)
    }

    @Test
    fun `improved transparency composites clouds behind terrain`() {
        val sky = EnvColor(0.4f, 0.6f, 1.0f)
        val cloud = EnvColor(0.4f, 0.4f, 0.4f, 0.5f)
        assertColor(EnvColor(0.6f, 0.7f, 0.9f), FogCalculator.background(sky, cloud, 0.9f, 0.5f, true))
        assertColor(EnvColor(0.6f, 0.7f, 0.9f), FogCalculator.background(sky, cloud, 0.5f, 0.5f, true))
        assertColor(sky, FogCalculator.background(sky, cloud, 0.3f, 0.5f, true))
        assertColor(sky, FogCalculator.background(sky, EnvColor.TRANSPARENT, 0.9f, 0.5f, true))
        assertColor(sky, FogCalculator.background(sky, cloud, 0.9f, 0.5f, false))
    }
}
