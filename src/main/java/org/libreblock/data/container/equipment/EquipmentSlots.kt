/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.container.equipment

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.enums.AliasableEnum
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum

/** Index spaces of inventory/player-slots rule 11; the ordinal is the set_equipment wire id, main hand is backed by the selected hotbar slot. */
enum class EquipmentSlots(
    val component: Int,
    val backing: Int?,
    val menu: Int?,
    val command: Int,
    val breakEvent: Int,
    val limit: Int? = 1,
    vararg names: String = arrayOf(),
) : AliasableEnum {
    MAIN_HAND(0, null, null, 98, 47, null, "mainhand"),
    OFF_HAND(5, 40, 45, 99, 48, null, "offhand"),
    FEET(1, 36, 8, 100, 52),
    LEGS(2, 37, 7, 101, 51),
    CHEST(3, 38, 6, 102, 50),
    HEAD(4, 39, 5, 103, 49),
    BODY(6, 41, null, 105, 65),
    SADDLE(7, 42, null, 106, 68),
    ;

    override val names: Array<String> = names.unsafeCast()

    companion object : ValuesEnum<EquipmentSlots> {
        override val VALUES = values()
        override val NAME_MAP: Map<String, EquipmentSlots> = EnumUtil.getEnumValues(VALUES)

        val ARMOR_SLOTS = arrayOf(FEET, LEGS, CHEST, HEAD)

        /** Slots matched by each equipment slot group wire id (rule 14). */
        val GROUPS = arrayOf(VALUES, arrayOf(MAIN_HAND), arrayOf(OFF_HAND), arrayOf(MAIN_HAND, OFF_HAND), arrayOf(FEET), arrayOf(LEGS), arrayOf(CHEST), arrayOf(HEAD), arrayOf(FEET, LEGS, CHEST, HEAD, BODY), arrayOf(BODY), arrayOf(SADDLE))
    }
}
