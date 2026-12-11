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

package org.libreblock.data.world.map

import java.nio.ByteBuffer

object MapColors {
    val BASE_COLORS = intArrayOf(
        0x000000, 0x7fb238, 0xf7e9a3, 0xc7c7c7, 0xff0000, 0xa0a0ff, 0xa7a7a7, 0x007c00,
        0xffffff, 0xa4a8b8, 0x976d4d, 0x707070, 0x4040ff, 0x8f7748, 0xfffcf5, 0xd87f33,
        0xb24cd8, 0x6699d8, 0xe5e533, 0x7fcc19, 0xf27fa5, 0x4c4c4c, 0x999999, 0x4c7f99,
        0x7f3fb2, 0x334cb2, 0x664c33, 0x667f33, 0x993333, 0x191919, 0xfaee4d, 0x5cdbd5,
        0x4a80ff, 0x00d93a, 0x815631, 0x700200, 0xd1b1a1, 0x9f5224, 0x95576c, 0x706c8a,
        0xba8524, 0x677535, 0xa04d4e, 0x392923, 0x876b62, 0x575c5c, 0x7a4958, 0x4c3e5c,
        0x4c3223, 0x4c522a, 0x8e3c2e, 0x251610, 0xbd3031, 0x943f61, 0x5c191d, 0x167e86,
        0x3a8e8c, 0x562c3e, 0x14b485, 0x646464, 0xd8af93, 0x7fa796,
    )

    val SHADE_FACTORS = intArrayOf(180, 220, 255, 135)

    val PALETTE = IntArray(256) { v -> computeArgb(v) }

    private fun computeArgb(v: Int): Int {
        val base = v ushr 2
        if (base == 0 || base >= BASE_COLORS.size) return 0
        val rgb = BASE_COLORS[base]
        val factor = SHADE_FACTORS[v and 3]
        val r = ((rgb ushr 16) and 0xFF) * factor / 255
        val g = ((rgb ushr 8) and 0xFF) * factor / 255
        val b = (rgb and 0xFF) * factor / 255
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun argb(colorByte: Byte): Int = PALETTE[colorByte.toInt() and 0xFF]

    fun fillRgba(colors: ByteArray, dst: ByteBuffer) {
        dst.clear()
        for (i in 0 until MapRecord.PIXEL_COUNT) {
            val argb = PALETTE[colors[i].toInt() and 0xFF]
            dst.put((argb ushr 16).toByte())
            dst.put((argb ushr 8).toByte())
            dst.put(argb.toByte())
            dst.put((argb ushr 24).toByte())
        }
        dst.flip()
    }
}
