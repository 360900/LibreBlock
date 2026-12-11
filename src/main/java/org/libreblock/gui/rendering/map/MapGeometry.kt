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

package org.libreblock.gui.rendering.map

import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapRecord
import org.libreblock.gui.rendering.light.LightmapBuffer
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

object MapGeometry {
    const val MAP_Z = -0.01f
    const val HAND_BG_Z = 0.0f
    const val DECORATION_BASE_Z = -0.02f
    const val DECORATION_STEP_Z = -0.003f
    const val LABEL_TEXT_Z = -0.125f
    const val LABEL_BG_Z = -0.115f
    const val LABEL_BG_ARGB = 0x80000000.toInt()
    const val LABEL_MAX_SCALE = 2.0f / 3.0f
    const val LABEL_TARGET_WIDTH = 25.0f
    const val LABEL_Y_OFFSET = 4.0f

    const val FULL_BRIGHT_LIGHT = 15728880
    const val GLOW_FRAME_MAP_LIGHT = 15728850

    data class QuadVertex(val x: Float, val y: Float, val z: Float, val u: Float, val v: Float)

    data class LabelLayout(
        val widthUnits: Int,
        val advance: Float,
        val scale: Float,
        val originX: Float,
        val originY: Float,
        val textZ: Float = LABEL_TEXT_Z,
        val bgZ: Float = LABEL_BG_Z,
        val bgMinX: Float = -1.0f,
        val bgMinY: Float = -1.0f,
        val bgMaxX: Float = advance,
        val bgMaxY: Float = 9.0f,
        val bgArgb: Int = LABEL_BG_ARGB,
    )

    val MAP_QUAD: Array<QuadVertex> = arrayOf(
        QuadVertex(0.0f, 128.0f, MAP_Z, 0.0f, 1.0f),
        QuadVertex(128.0f, 128.0f, MAP_Z, 1.0f, 1.0f),
        QuadVertex(128.0f, 0.0f, MAP_Z, 1.0f, 0.0f),
        QuadVertex(0.0f, 0.0f, MAP_Z, 0.0f, 0.0f),
    )

    val HAND_BG_QUAD: Array<QuadVertex> = arrayOf(
        QuadVertex(-7.0f, 135.0f, HAND_BG_Z, 0.0f, 1.0f),
        QuadVertex(135.0f, 135.0f, HAND_BG_Z, 1.0f, 1.0f),
        QuadVertex(135.0f, -7.0f, HAND_BG_Z, 1.0f, 0.0f),
        QuadVertex(-7.0f, -7.0f, HAND_BG_Z, 0.0f, 0.0f),
    )

    fun visibleDecorations(record: MapRecord, frameOnly: Boolean): List<MapPin> {
        val list = record.decorations
        if (!frameOnly) return list
        return list.filter { it.type.shownOnFrame }
    }

    fun decorationZ(drawnIndex: Int): Float = DECORATION_BASE_Z + DECORATION_STEP_Z * drawnIndex

    fun decorationQuad(
        pin: MapPin,
        drawnIndex: Int,
        u0: Float = 0.0f,
        v0: Float = 0.0f,
        u1: Float = 1.0f,
        v1: Float = 1.0f,
    ): Array<QuadVertex> {
        val cx = pin.centerX
        val cy = pin.centerY
        val z = decorationZ(drawnIndex)
        val rad = Math.toRadians(pin.angleDegrees.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()

        fun corner(a: Float, b: Float, u: Float, v: Float) = QuadVertex(
            x = cx + a * c - b * s,
            y = cy + a * s + b * c,
            z = z,
            u = u,
            v = v,
        )

        return arrayOf(
            corner(-4.5f, 4.5f, u0, v0),
            corner(3.5f, 4.5f, u1, v0),
            corner(3.5f, -3.5f, u1, v1),
            corner(-4.5f, -3.5f, u0, v1),
        )
    }

    fun decorationLabel(pin: MapPin, textAdvance: Float): LabelLayout {
        val w = ceil(textAdvance).toInt().coerceAtLeast(0)
        val s = if (w == 0) LABEL_MAX_SCALE else (LABEL_TARGET_WIDTH / w.toFloat()).coerceIn(0.0f, LABEL_MAX_SCALE)
        return LabelLayout(
            widthUnits = w,
            advance = textAdvance,
            scale = s,
            originX = pin.centerX - w * s / 2.0f,
            originY = pin.centerY + LABEL_Y_OFFSET,
        )
    }

    fun packLight(block: Int, sky: Int): Int = ((sky and 0xF) shl 20) or ((block and 0xF) shl 4)

    fun lightColor(buffer: LightmapBuffer, packedLight: Int): RGBColor {
        val sky = ((packedLight ushr 20) and 0xF).coerceIn(0, 15)
        val block = ((packedLight ushr 4) and 0xF).coerceIn(0, 15)
        return buffer[sky, block]
    }
}
