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

package org.libreblock.gui.rendering.light

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.dimension.effects.minecraft.NetherEffects

class CardinalLightsTest {

    @Test
    fun level() {
        assertEquals(1.0f, CardinalLights.LEVEL.diffuse(Vec3f(0.0f, 1.0f, 0.0f)), 1.0E-5f)
        assertEquals(0.4f, CardinalLights.LEVEL.diffuse(Vec3f(0.0f, -1.0f, 0.0f)), 1.0E-5f)
        assertEquals(0.73955f, CardinalLights.LEVEL.diffuse(Vec3f(0.0f, 0.0f, -1.0f)), 1.0E-5f)
        assertEquals(0.49701f, CardinalLights.LEVEL.diffuse(Vec3f(1.0f, 0.0f, 0.0f)), 1.0E-5f)
    }

    @Test
    fun `the dimension's cardinal light picks the preset, not its effects`() {
        assertEquals(CardinalLights.NETHER, CardinalLights.of(DimensionProperties(cardinalLight = CardinalLight.NETHER)))
        assertEquals(CardinalLights.LEVEL, CardinalLights.of(DimensionProperties(effects = NetherEffects)))
    }

    @Test
    fun nether() {
        assertEquals(0.88507f, CardinalLights.NETHER.diffuse(Vec3f(0.0f, 1.0f, 0.0f)), 1.0E-5f)
        assertEquals(0.88507f, CardinalLights.NETHER.diffuse(Vec3f(0.0f, -1.0f, 0.0f)), 1.0E-5f)
    }
}
