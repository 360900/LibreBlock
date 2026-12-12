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


package org.libreblock.data.entities.entities.player.local

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.protocol.network.session.play.tick.Ticks

/** Spec rendering/camera rules 34 to 36; the nausea factor is the effect blend of entity/effects 12 to 16. */
class ScreenDistortionTest {

    @Test
    fun portal() {
        val distortion = ScreenDistortion()
        assertTrue(distortion.tickPortal(true))
        assertEquals(0.0125f, distortion.portal)
        assertFalse(distortion.tickPortal(true))
        assertEquals(0.025f, distortion.portal)
        assertEquals(0.01875f, distortion.portal(0.5f), 1.0E-7f)
        distortion.tickPortal(false)
        assertEquals(0.0f, distortion.portal)
        repeat(100) { distortion.tickPortal(true) }
        assertEquals(1.0f, distortion.portal)
        distortion.tickPortal(false)
        assertEquals(0.95f, distortion.portal, 1.0E-6f)
    }

    @Test
    fun `portal flag is consumed`() {
        val distortion = ScreenDistortion()
        distortion.insidePortal = true
        assertTrue(distortion.tickPortal())
        assertFalse(distortion.insidePortal)
        assertTrue(distortion.inPortal)
        distortion.tickPortal()
        assertFalse(distortion.inPortal)
        assertEquals(0.0f, distortion.portal)
    }

    @Test
    fun nausea() {
        val rising = StatusEffectInstance(VisionEffect.Nausea, 0, Ticks(200)).apply { start(true, null) }
        rising.tick()
        assertEquals(1.0f / 150.0f, rising.blend, 1.0E-7f)
        val nausea = StatusEffectInstance(VisionEffect.Nausea, 0, Ticks(-1)).apply { start(true, null) }
        repeat(200) { nausea.tick() }
        assertEquals(1.0f, nausea.blend)
        val fading = StatusEffectInstance(VisionEffect.Nausea, 0, Ticks(61)).apply { start(false, null) }
        fading.tick()
        assertEquals(0.95f, fading.blend, 1.0E-6f)
        assertEquals(0.975f, fading.blend(0.5f), 1.0E-6f)
        val distortion = ScreenDistortion()
        distortion.tickSpin(fading.blend)
        assertEquals(fading.blend, distortion.nausea)
        distortion.tickSpin(0.0f)
        assertEquals(0.0f, distortion.nausea)
    }

    @Test
    fun spin() {
        val distortion = ScreenDistortion()
        distortion.tickSpin()
        assertEquals(0.0f, distortion.spin)
        distortion.tickPortal(true)
        distortion.tickSpin()
        assertEquals(20.0f, distortion.spin)
        assertEquals(30.0f, distortion.angle(0.5f))
        distortion.tickPortal(false)
        distortion.tickSpin(1.0f / 150.0f)
        assertEquals(27.0f, distortion.spin, 1.0E-5f)
    }
}
