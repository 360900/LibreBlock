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

package org.libreblock.gui.rendering.entities

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor

class OverlayTextureTest {

    @Test
    fun texels() {
        assertEquals(RGBAColor(255, 0, 0, 178), OverlayTexture.color(OverlayTexture.pack(0.0f, true)))
        assertEquals(RGBAColor(255, 255, 255, 255), OverlayTexture.color(OverlayTexture.pack(0.0f, false)))
        assertEquals(RGBAColor(255, 255, 255, 63), OverlayTexture.color(OverlayTexture.pack(1.0f, false)))
        assertEquals(RGBAColor(255, 255, 255, 255), OverlayTexture.color())
        assertEquals(0xB2FF0000.toInt(), OverlayTexture.texel(0, 3))
        assertEquals(0x3FFFFFFF, OverlayTexture.texel(15, 10))
    }

    @Test
    fun `hurt mix`() {
        val overlay = OverlayTexture.color(OverlayTexture.pack(0.0f, true))
        val alpha = overlay.alphaf
        val color = floatArrayOf(0.2f, 0.6f, 0.8f)
        val overlayColor = floatArrayOf(overlay.redf, overlay.greenf, overlay.bluef)
        val mixed = FloatArray(3) { overlayColor[it] * (1.0f - alpha) + color[it] * alpha }
        assertEquals(0.44157f, mixed[0], 1.0E-5f)
        assertEquals(0.41882f, mixed[1], 1.0E-5f)
        assertEquals(0.55843f, mixed[2], 1.0E-5f)
        val cpu = OverlayTexture.mix(RGBColor(0.2f, 0.6f, 0.8f), OverlayTexture.texel(0, 3))
        assertEquals(0.44157f, cpu.redf, 1.0f / 255.0f)
        assertEquals(0.41882f, cpu.greenf, 1.0f / 255.0f)
        assertEquals(0.55843f, cpu.bluef, 1.0f / 255.0f)
    }
}
