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
package org.libreblock.util.nbt

/** Java modified UTF-8, used by NBT strings and compound keys. */
object ModifiedUtf8 {

    fun decode(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size)
        var index = 0
        while (index < bytes.size) {
            val first = bytes[index].toInt() and 0xFF
            when {
                first and 0x80 == 0 -> {
                    out.append(first.toChar())
                    index++
                }

                first and 0xE0 == 0xC0 -> {
                    require(index + 1 < bytes.size) { "Truncated modified UTF-8" }
                    val second = bytes[index + 1].toInt() and 0xFF
                    require(second and 0xC0 == 0x80) { "Invalid modified UTF-8" }
                    out.append((first and 0x1F shl 6 or (second and 0x3F)).toChar())
                    index += 2
                }

                first and 0xF0 == 0xE0 -> {
                    require(index + 2 < bytes.size) { "Truncated modified UTF-8" }
                    val second = bytes[index + 1].toInt() and 0xFF
                    val third = bytes[index + 2].toInt() and 0xFF
                    require(second and 0xC0 == 0x80 && third and 0xC0 == 0x80) { "Invalid modified UTF-8" }
                    out.append((first and 0x0F shl 12 or (second and 0x3F shl 6) or (third and 0x3F)).toChar())
                    index += 3
                }

                else -> throw IllegalArgumentException("Four-byte modified UTF-8 sequence")
            }
        }
        return out.toString()
    }

    fun encode(value: String): ByteArray {
        val out = java.io.ByteArrayOutputStream(value.length)
        for (char in value) {
            val code = char.code
            when {
                code == 0 -> {
                    out.write(0xC0)
                    out.write(0x80)
                }

                code <= 0x7F -> out.write(code)
                code <= 0x7FF -> {
                    out.write(0xC0 or (code shr 6))
                    out.write(0x80 or (code and 0x3F))
                }

                else -> {
                    out.write(0xE0 or (code shr 12))
                    out.write(0x80 or (code shr 6 and 0x3F))
                    out.write(0x80 or (code and 0x3F))
                }
            }
        }
        return out.toByteArray()
    }
}
