/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.text

object ChatComponentUtil {

    /**
     * Whether [text] has no visible characters: it is empty or every UTF-16 unit is a space, line or paragraph
     * separator, one of the control characters U+0009 to U+000D, or one of U+001C to U+001F.
     * Other characters, including U+0085, are not blank.
     */
    fun isBlank(text: String): Boolean {
        for (c in text) {
            val code = c.code
            if (code in 0x09..0x0D || code in 0x1C..0x1F) continue
            when (Character.getType(c)) {
                Character.SPACE_SEPARATOR.toInt(), Character.LINE_SEPARATOR.toInt(), Character.PARAGRAPH_SEPARATOR.toInt() -> continue
                else -> return false
            }
        }
        return true
    }

    fun BaseComponent.removeTrailingNewlines() = trimTrailingNewlines()
}
