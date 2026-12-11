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


package org.libreblock.gui.rendering.camera

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Spec rendering/camera rules 7 and 21. */
class CameraTickerTest {

    private fun steady(eye: Float, fov: Float = 1.0f) = CameraTicker().apply { repeat(64) { tick(eye, fov) } }

    @Test
    fun `standing eye is steady`() {
        val ticker = steady(1.62f)
        assertEquals(1.62f, ticker.eye(0.0f), 1.0E-6f)
        assertEquals(1.62f, ticker.eye(0.7f), 1.0E-6f)
    }

    @Test
    fun sneaking() {
        val ticker = steady(1.62f)
        val heights = floatArrayOf(1.445f, 1.3575f, 1.31375f, 1.291875f)
        for ((index, height) in heights.withIndex()) {
            ticker.tick(1.27f, 1.0f)
            if (index == 0) assertEquals(1.57625f, ticker.eye(0.25f), 1.0E-5f)
            assertEquals(height, ticker.eye, 1.0E-5f)
        }
    }

    @Test
    fun swimming() {
        val ticker = steady(1.62f)
        for (height in floatArrayOf(1.01f, 0.705f, 0.5525f)) {
            ticker.tick(0.4f, 1.0f)
            assertEquals(height, ticker.eye, 1.0E-5f)
        }
    }

    @Test
    fun `client start`() {
        val ticker = CameraTicker()
        assertEquals(0.0f, ticker.fov(1.0f))
        assertEquals(0.0f, ticker.eye(1.0f))
        ticker.tick(1.62f, 1.0f)
        assertEquals(35.0f, 70.0f * ticker.fov(1.0f), 1.0E-5f)
        assertEquals(0.81f, ticker.eye(1.0f), 1.0E-6f)
    }

    @Test
    fun `sprint starts`() {
        val ticker = steady(1.62f)
        val expected = floatArrayOf(1.075f, 1.1125f, 1.13125f)
        for ((index, value) in expected.withIndex()) {
            ticker.tick(1.62f, 1.15f)
            assertEquals(value, ticker.fov, 1.0E-5f)
            if (index == 1) assertEquals(76.5625f, 70.0f * ticker.fov(0.5f), 1.0E-4f)
        }
    }

    @Test
    fun spyglass() {
        val ticker = steady(1.62f)
        for (value in floatArrayOf(0.55f, 0.325f, 0.2125f, 0.15625f, 0.128125f)) {
            ticker.tick(1.62f, 0.1f)
            assertEquals(value, ticker.fov, 1.0E-5f)
        }
        repeat(64) { ticker.tick(1.62f, 0.1f) }
        assertEquals(7.0f, 70.0f * ticker.fov, 1.0E-4f)
    }

    @Test
    fun `speed is capped by the clamp`() {
        val ticker = steady(1.62f, 2.0f)
        assertEquals(1.5f, ticker.fov)
        assertEquals(105.0f, 70.0f * ticker.fov, 1.0E-4f)
    }
}
