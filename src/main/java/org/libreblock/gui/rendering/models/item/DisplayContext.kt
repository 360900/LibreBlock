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

package org.libreblock.gui.rendering.models.item

import org.libreblock.gui.rendering.models.raw.display.DisplayPositions

enum class DisplayContext(val id: String, val index: Int, val leftHanded: Boolean = false) {
    NONE("none", 0),
    THIRD_PERSON_LEFT_HAND("thirdperson_lefthand", 1, true),
    THIRD_PERSON_RIGHT_HAND("thirdperson_righthand", 2),
    FIRST_PERSON_LEFT_HAND("firstperson_lefthand", 3, true),
    FIRST_PERSON_RIGHT_HAND("firstperson_righthand", 4),
    HEAD("head", 5),
    GUI("gui", 6),
    GROUND("ground", 7),
    FIXED("fixed", 8),
    ON_SHELF("on_shelf", 9),
    ;

    val firstPerson: Boolean get() = this == FIRST_PERSON_LEFT_HAND || this == FIRST_PERSON_RIGHT_HAND

    fun toPosition(): DisplayPositions? = when (this) {
        NONE -> null
        THIRD_PERSON_LEFT_HAND -> DisplayPositions.THIRD_PERSON_LEFT_HAND
        THIRD_PERSON_RIGHT_HAND -> DisplayPositions.THIRD_PERSON_RIGHT_HAND
        FIRST_PERSON_LEFT_HAND -> DisplayPositions.FIRST_PERSON_LEFT_HAND
        FIRST_PERSON_RIGHT_HAND -> DisplayPositions.FIRST_PERSON_RIGHT_HAND
        HEAD -> DisplayPositions.HEAD
        GUI -> DisplayPositions.GUI
        GROUND -> DisplayPositions.GROUND
        FIXED -> DisplayPositions.FIXED
        ON_SHELF -> DisplayPositions.ON_SHELF
    }

    companion object {
        private val BY_NAME = entries.associateBy { it.id }

        fun byName(name: String): DisplayContext? = BY_NAME[name]

        fun fromPosition(position: DisplayPositions): DisplayContext = when (position) {
            DisplayPositions.THIRD_PERSON_LEFT_HAND -> THIRD_PERSON_LEFT_HAND
            DisplayPositions.THIRD_PERSON_RIGHT_HAND -> THIRD_PERSON_RIGHT_HAND
            DisplayPositions.FIRST_PERSON_LEFT_HAND -> FIRST_PERSON_LEFT_HAND
            DisplayPositions.FIRST_PERSON_RIGHT_HAND -> FIRST_PERSON_RIGHT_HAND
            DisplayPositions.HEAD -> HEAD
            DisplayPositions.GUI -> GUI
            DisplayPositions.GROUND -> GROUND
            DisplayPositions.FIXED -> FIXED
            DisplayPositions.ON_SHELF -> ON_SHELF
            DisplayPositions.WORLD -> NONE
        }
    }
}
