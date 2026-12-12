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


package org.libreblock.gui.rendering.framebuffer.world.overlay

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The screen overlays blend as translucent (spec rendering/shaders-core, Blend functions; fluid/client-rendering statement 28; ui/hud statement 5c). */
class OverlayBlendTest {

    @Test
    fun `overlays blend by source alpha without a depth test`() {
        val settings = OverlayManager.SETTINGS
        assertTrue(settings.blending)
        assertFalse(settings.depthTest)
        assertEquals(BlendingFunctions.SOURCE_ALPHA, settings.sourceRGB)
        assertEquals(BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, settings.destinationRGB)
        assertEquals(BlendingFunctions.ONE, settings.sourceAlpha)
        assertEquals(BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, settings.destinationAlpha)
    }

    @Test
    fun `the water overlay changes a pixel by a tenth of the texture at most`() {
        val tint = HudSpec.waterColor(1.0f)
        assertEquals(0x19FFFFFF, tint)
        val alpha = (tint ushr 24) / 255.0f
        fun blend(source: Int, destination: Int) = source * factor(OverlayManager.SETTINGS.sourceRGB, alpha) + destination * factor(OverlayManager.SETTINGS.destinationRGB, alpha)
        assertEquals(202.0f * (1.0f - alpha) + 255.0f * alpha, blend(255, 202), 1.0e-3f)
        assertEquals(80.0f * (1.0f - alpha), blend(0, 80), 1.0e-3f)
        assertTrue(blend(255, 80) - 80 < 18.0f)
    }

    private fun factor(function: BlendingFunctions, alpha: Float) = when (function) {
        BlendingFunctions.SOURCE_ALPHA -> alpha
        BlendingFunctions.ONE_MINUS_SOURCE_ALPHA -> 1.0f - alpha
        BlendingFunctions.ONE -> 1.0f
        BlendingFunctions.ZERO -> 0.0f
        else -> throw IllegalArgumentException(function.name)
    }
}
