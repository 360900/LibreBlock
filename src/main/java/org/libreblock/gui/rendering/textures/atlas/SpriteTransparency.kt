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

package org.libreblock.gui.rendering.textures.atlas

import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import kotlin.math.ceil
import kotlin.math.floor

/** Two-flag sprite transparency classification (rule 51). */
data class SpriteTransparency(
    val transparent: Boolean,
    val translucent: Boolean,
) {
    fun toLegacy(): TextureTransparencies = when {
        translucent -> TextureTransparencies.TRANSLUCENT
        transparent -> TextureTransparencies.TRANSPARENT
        else -> TextureTransparencies.OPAQUE
    }

    companion object {
        val OPAQUE = SpriteTransparency(transparent = false, translucent = false)

        fun classifyWholeSheet(sheet: TextureBuffer): SpriteTransparency {
            var transparent = false
            var translucent = false
            val w = sheet.size.x
            val h = sheet.size.y
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val a = sheet.getA(x, y)
                    if (a == 0) transparent = true
                    else if (a < 255) translucent = true
                    if (transparent && translucent) return SpriteTransparency(true, true)
                }
            }
            return SpriteTransparency(transparent, translucent)
        }

        fun classifySubRect(
            sheet: RGBA8Buffer,
            frameWidth: Int,
            frameHeight: Int,
            wholeSheet: SpriteTransparency,
            animation: SpriteAnimationSpec?,
            u0: Float,
            v0: Float,
            u1: Float,
            v1: Float,
        ): SpriteTransparency {
            if ((!wholeSheet.transparent && !wholeSheet.translucent) || (u0 == 0.0f && v0 == 0.0f && u1 == 1.0f && v1 == 1.0f)) {
                return wholeSheet
            }
            val xStart = floor(u0 * frameWidth).toInt().coerceIn(0, frameWidth)
            val xEnd = ceil(u1 * frameWidth).toInt().coerceIn(0, frameWidth)
            val yStart = floor(v0 * frameHeight).toInt().coerceIn(0, frameHeight)
            val yEnd = ceil(v1 * frameHeight).toInt().coerceIn(0, frameHeight)

            var transparent = false
            var translucent = false
            val cells = animation?.distinctCells ?: intArrayOf(0)
            for (cell in cells) {
                val origin = animation?.cellOrigin(cell, frameWidth, frameHeight)
                val ox = origin?.x ?: 0
                val oy = origin?.y ?: 0
                for (y in yStart until yEnd) {
                    for (x in xStart until xEnd) {
                        val a = sheet.getA(ox + x, oy + y)
                        if (a == 0) transparent = true
                        else if (a < 255) translucent = true
                        if (transparent && translucent) return SpriteTransparency(true, true)
                    }
                }
            }
            return SpriteTransparency(transparent, translucent)
        }
    }
}
