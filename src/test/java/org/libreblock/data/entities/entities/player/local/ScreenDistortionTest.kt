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

/** Spec rendering/camera rules 34 to 36. */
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
        distortion.tickPortal()
        assertEquals(0.0f, distortion.portal)
    }

    @Test
    fun nausea() {
        val distortion = ScreenDistortion()
        distortion.tickNausea(200)
        assertEquals(1.0f / 150.0f, distortion.nausea, 1.0E-7f)
        repeat(200) { distortion.tickNausea(-1) }
        assertEquals(1.0f, distortion.nausea)
        distortion.tickNausea(60)
        assertEquals(0.95f, distortion.nausea, 1.0E-6f)
        assertEquals(0.975f, distortion.nausea(0.5f), 1.0E-6f)
        distortion.tickNausea(null)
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
        distortion.tickNausea(200)
        distortion.tickSpin()
        assertEquals(27.0f, distortion.spin, 1.0E-5f)
    }
}
