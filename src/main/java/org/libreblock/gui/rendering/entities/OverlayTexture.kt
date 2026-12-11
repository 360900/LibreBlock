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

import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import kotlin.math.floor

object OverlayTexture {
    const val SIZE = 16
    const val RED_TEXEL = 0xB2FF0000.toInt()
    const val RED_ROW = 3
    const val WHITE_ROW = 10
    const val NO_OVERLAY = WHITE_ROW shl 16

    val TEXELS: IntArray = IntArray(SIZE * SIZE).apply {
        for (v in 0 until SIZE) {
            for (u in 0 until SIZE) {
                this[v * SIZE + u] = if (v < 8) {
                    RED_TEXEL
                } else {
                    val alpha = floor((1.0 - (u / 15.0) * 0.75) * 255.0).toInt()
                    (alpha shl 24) or 0x00FFFFFF
                }
            }
        }
    }

    fun texel(u: Int, v: Int): Int = TEXELS[v * SIZE + u]

    fun sample(packed: Int): Int = texel(packed and 0xFFFF, packed ushr 16)

    /** The overlay texel of [packed] as the shaders' overlay uniform (rendering/shaders-core, rule 23). */
    fun color(packed: Int = NO_OVERLAY): RGBAColor = sample(packed).let { RGBAColor((it ushr 16) and 0xFF, (it ushr 8) and 0xFF, it and 0xFF, it ushr 24) }

    fun pack(whiteProgress: Float, red: Boolean): Int {
        val u = floor(whiteProgress * 15.0f).toInt().coerceIn(0, 15)
        val v = if (red) RED_ROW else WHITE_ROW
        return u or (v shl 16)
    }

    fun mix(base: RGBColor, overlayArgb: Int): RGBColor {
        val a = ((overlayArgb ushr 24) and 0xFF) / 255.0f
        if (a >= 1.0f) return base
        val or = ((overlayArgb ushr 16) and 0xFF) / 255.0f
        val og = ((overlayArgb ushr 8) and 0xFF) / 255.0f
        val ob = (overlayArgb and 0xFF) / 255.0f
        val inv = 1.0f - a
        return RGBColor(base.redf * a + or * inv, base.greenf * a + og * inv, base.bluef * a + ob * inv)
    }
}
