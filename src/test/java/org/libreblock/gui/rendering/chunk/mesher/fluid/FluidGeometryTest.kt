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

package org.libreblock.gui.rendering.chunk.mesher.fluid

import org.junit.jupiter.api.Test
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.dimension.AmbientLight
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.gui.rendering.camera.fog.FogCalculator
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidSectionMesher.Companion.shade
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import kotlin.test.assertEquals

/** Test vectors of fluid/client-rendering: top and side uvs, brightness bytes, water vision and the underwater overlay. */
class FluidGeometryTest {

    private fun top(x: Double, z: Double) = FloatArray(8).apply { FluidGeometry.topUV(x, z, this) }.toList()

    @Test
    fun `top uv east`() = assertEquals(listOf(0.75f, 0.25f, 0.25f, 0.25f, 0.25f, 0.75f, 0.75f, 0.75f), top(1.0, 0.0))

    @Test
    fun `top uv south`() = assertEquals(listOf(0.25f, 0.25f, 0.25f, 0.75f, 0.75f, 0.75f, 0.75f, 0.25f), top(0.0, 1.0))

    @Test
    fun `top uv west`() = assertEquals(listOf(0.25f, 0.75f, 0.75f, 0.75f, 0.75f, 0.25f, 0.25f, 0.25f), top(-1.0, 0.0))

    @Test
    fun `top uv north`() = assertEquals(listOf(0.75f, 0.75f, 0.75f, 0.25f, 0.25f, 0.25f, 0.25f, 0.75f), top(0.0, -1.0))

    @Test
    fun `side uv`() {
        val uv = FloatArray(8)
        FluidGeometry.sideUV(0.8878889f, 0.7397408f, uv)
        for ((expected, actual) in listOf(0.0f, 0.05605555f, 0.5f, 0.1301296f, 0.5f, 0.5f, 0.0f, 0.5f).zip(uv.toList())) assertEquals(expected, actual, 1.0E-7f)
    }

    private fun brightness(light: CardinalLight) = listOf(Directions.UP, Directions.DOWN, Directions.NORTH, Directions.SOUTH, Directions.WEST, Directions.EAST).map { FluidGeometry.brightness(light, it) }

    @Test
    fun `default brightness`() = assertEquals(listOf(255, 128, 204, 204, 153, 153), brightness(CardinalLight.DEFAULT))

    @Test
    fun `nether brightness`() = assertEquals(listOf(230, 230, 184, 184, 138, 138), brightness(CardinalLight.NETHER))

    @Test
    fun `cardinal light key`() {
        assertEquals(CardinalLight.NETHER, CardinalLight.of("nether"))
        assertEquals(CardinalLight.DEFAULT, CardinalLight.of("default"))
        assertEquals(CardinalLight.DEFAULT, CardinalLight.of(null))
    }

    @Test
    fun `brightness shades tint`() {
        assertEquals(0x808080, shade(0xFFFFFF, 128))
        assertEquals(0x3F76E4, shade(0x3F76E4, 255))
    }

    @Test
    fun `water vision`() {
        assertEquals(listOf(0.0f, 0.3f, 0.6f, 0.8f, 0.9992f, 1.0f), listOf(0, 50, 100, 350, 599, 600).map { FogCalculator.waterVision(it) })
    }

    @Test
    fun `spectator water vision`() {
        var time = 0
        repeat(10) { time = FogCalculator.tickWaterVision(time, eyeInWater = true, spectator = true) }
        assertEquals(100, time)
        assertEquals(0.6f, FogCalculator.waterVision(time))
        repeat(50) { time = FogCalculator.tickWaterVision(time, eyeInWater = true, spectator = true) }
        assertEquals(600, time)
        assertEquals(1.0f, FogCalculator.waterVision(time))
    }

    @Test
    fun `water vision after leaving water`() {
        var time = 600
        repeat(10) {
            time = FogCalculator.tickWaterVision(time, eyeInWater = false, spectator = false)
            assertEquals(0.0f, FogCalculator.waterVision(time, eyeInWater = false))
        }
        assertEquals(500, time)
        time = FogCalculator.tickWaterVision(time, eyeInWater = true, spectator = false)
        assertEquals(501, time)
        assertEquals(0.9208f, FogCalculator.waterVision(time, eyeInWater = true))
    }

    @Test
    fun `underwater overlay colour`() {
        val overworld = AmbientLight(0.0f)
        assertEquals(listOf(0x19000000, 0x19555555, 0x19FFFFFF), listOf(0, 10, 15).map { HudSpec.waterColor(overworld[it]) })
        assertEquals(0x19191919, HudSpec.waterColor(AmbientLight(0.1f)[0]))
    }

    @Test
    fun `underwater overlay uv`() {
        val u = HudSpec.waterU(90.0f)
        val v = HudSpec.waterV(-32.0f)
        assertEquals(-1.40625f, u)
        assertEquals(-0.5f, v)
        assertEquals(listOf(2.59375f, 3.5f, -1.40625f, 3.5f, -1.40625f, -0.5f, 2.59375f, -0.5f), listOf(u + 4, v + 4, u, v + 4, u, v, u + 4, v))
    }
}
