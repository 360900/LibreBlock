/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.camera.fov

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Spec rendering/camera rules 21 to 25 (steady modifiers at option 70). */
class FieldOfViewTest {

    private fun modifier(flying: Boolean = false, speed: Float = 0.1f, bow: Int? = null, scoping: Boolean = false, effects: Float = 1.0f) = FieldOfView.playerModifier(flying, 0.1f, speed, bow, scoping, effects)

    private fun steady(modifier: Float, option: Float = 70.0f, effects: Float = 1.0f, death: Float? = null, fluid: Boolean = false): Float {
        return FieldOfView.world(option, modifier.coerceIn(FieldOfView.MIN_MODIFIER, FieldOfView.MAX_MODIFIER), effects, death, fluid)
    }

    @Test
    fun walking() {
        assertEquals(1.0f, modifier())
        assertEquals(70.0f, steady(modifier()))
    }

    @Test
    fun sprinting() {
        assertEquals(1.15f, modifier(speed = 0.1f * 1.3f), 1.0E-6f)
        assertEquals(80.5f, steady(modifier(speed = 0.1f * 1.3f)), 1.0E-4f)
    }

    @Test
    fun flying() {
        assertEquals(77.0f, steady(modifier(flying = true)), 1.0E-4f)
        assertEquals(88.55f, steady(modifier(flying = true, speed = 0.1f * 1.3f)), 1.0E-4f)
    }

    @Test
    fun effects() {
        assertEquals(84.0f, steady(modifier(speed = 0.1f * (1.0f + 0.2f * 2))), 1.0E-4f)
        assertEquals(64.75f, steady(modifier(speed = 0.1f * (1.0f - 0.15f))), 1.0E-4f)
        assertEquals(105.0f, steady(modifier(speed = 0.1f * (1.0f + 0.2f * 10))), 1.0E-4f)
    }

    @Test
    fun bow() {
        assertEquals(0.9625f, modifier(bow = 10), 1.0E-6f)
        assertEquals(67.375f, steady(modifier(bow = 10)), 1.0E-4f)
        assertEquals(0.85f, modifier(bow = 20), 1.0E-6f)
        assertEquals(59.5f, steady(modifier(bow = 20)), 1.0E-4f)
    }

    @Test
    fun spyglass() {
        assertEquals(0.1f, modifier(scoping = true))
        assertEquals(7.0f, steady(modifier(scoping = true)), 1.0E-4f)
        assertEquals(7.0f, steady(modifier(scoping = true, effects = 0.0f), effects = 0.0f), 1.0E-4f)
    }

    @Test
    fun `reduced effects`() {
        assertEquals(1.0375f, modifier(speed = 0.1f * 1.3f, effects = 0.25f), 1.0E-6f)
        assertEquals(72.625f, steady(modifier(speed = 0.1f * 1.3f, effects = 0.25f), effects = 0.25f), 1.0E-4f)
    }

    @Test
    fun underwater() {
        assertEquals(60.000001f, steady(1.0f, fluid = true), 1.0E-4f)
        assertEquals(65.0f, steady(1.0f, effects = 0.5f, fluid = true), 1.0E-4f)
    }

    @Test
    fun dead() {
        assertEquals(67.358f, steady(1.0f, death = 10.0f), 1.0E-3f)
        assertEquals(65.0f, steady(1.0f, death = 20.0f), 1.0E-3f)
        assertEquals(65.0f, steady(1.0f, death = 25.0f), 1.0E-3f)
    }

    @Test
    fun `option 110 sprinting`() {
        assertEquals(126.5f, steady(modifier(speed = 0.1f * 1.3f), option = 110.0f), 1.0E-4f)
    }

    @Test
    fun hand() {
        assertEquals(70.0f, FieldOfView.apply(FieldOfView.HAND, 1.0f, null, false))
        assertEquals(60.000001f, FieldOfView.apply(FieldOfView.HAND, 1.0f, null, true), 1.0E-4f)
    }

    @Test
    fun `a walking speed that is not a number leaves the smoothed value in its range`() {
        val target = FieldOfView.playerModifier(false, Float.NaN, 0.1f, null, false, 1.0f)
        assertEquals(1.0f, FieldOfView.smooth(1.0f, target))
        assertEquals(FieldOfView.MIN_MODIFIER, FieldOfView.smooth(0.0f, target))
        assertEquals(1.0f, FieldOfView.smooth(1.0f, 1.0f))
    }
}
