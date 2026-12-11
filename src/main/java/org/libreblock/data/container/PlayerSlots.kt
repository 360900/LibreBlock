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

package org.libreblock.data.container

import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation

/** Slot index spaces of the player inventory (inventory/player-slots). */
object PlayerSlots {
    const val HOTBAR = 9
    const val STORAGE = 36
    const val SIZE = 43
    const val OFFHAND = 40
    const val BODY = 41
    const val SADDLE = 42
    const val MENU_SIZE = 46
    const val BLOCK = 36
    const val POP_TIME = 5

    const val CURSOR_COMMAND = 499
    const val DESTROY_POSITION = 41

    /** Menus without the default layout of a player block closing the menu (inventory/containers, Menu layouts). */
    private val SIZES = mapOf("player_inventory" to MENU_SIZE, "crafter_3x3" to 46, "lectern" to 1)
    private val BASES = mapOf(
        "generic_9x1" to 9, "generic_9x2" to 18, "generic_9x3" to 27, "generic_9x4" to 36, "generic_9x5" to 45, "generic_9x6" to 54,
        "generic_3x3" to 9, "crafter_3x3" to 9, "jukebox" to 27, "anvil" to 3, "beacon" to 1, "blast_furnace" to 3, "brewing_stand" to 5,
        "crafting" to 10, "enchantment" to 2, "furnace" to 3, "grindstone" to 3, "hopper" to 5, "loom" to 4, "merchant" to 3,
        "shulker_box" to 27, "smithing" to 4, "smoker" to 3, "cartography_table" to 3, "stonecutter" to 2,
    )

    /** Rule 9: player inventory menu slot to backing index. */
    fun backing(menu: Int): Int? = when (menu) {
        in 5..8 -> 44 - menu
        in 9..35 -> menu
        in 36..44 -> menu - 36
        45 -> OFFHAND
        else -> null
    }

    fun menu(backing: Int): Int? = when (backing) {
        in 0 until HOTBAR -> 36 + backing
        in HOTBAR until STORAGE -> backing
        in 36..39 -> 44 - backing
        OFFHAND -> 45
        else -> null
    }

    /** Rule 10: slot of a menu whose player block starts at [base]. */
    fun backing(slot: Int, base: Int): Int? = when (slot - base) {
        in 0..26 -> slot - base + 9
        in 27..35 -> slot - base - 27
        else -> null
    }

    fun slot(backing: Int, base: Int): Int? = when (backing) {
        in 0 until HOTBAR -> base + 27 + backing
        in HOTBAR until STORAGE -> base + backing - 9
        else -> null
    }

    fun row(backing: Int) = (backing - 9) / 9
    fun column(backing: Int) = (backing - 9) % 9

    /** First slot of the player block of a menu type; lectern and unknown menus have none. */
    fun base(type: ResourceLocation): Int? = if (type.namespace == Namespaces.DEFAULT) BASES[type.path] else null
    fun horseBase(columns: Int) = 2 + 3 * columns

    /** Slot count of a menu type, null when unknown. */
    fun size(type: ResourceLocation): Int? = if (type.namespace == Namespaces.DEFAULT) SIZES[type.path] ?: BASES[type.path]?.plus(BLOCK) else null

    /** Rule 19: hotbar row (45 to 53) of the creative picker on non-inventory tabs. */
    fun pickerBacking(slot: Int) = slot - 45
    fun pickerWire(slot: Int) = slot - 9
    fun pickerSlot(backing: Int) = 45 + backing

    /** Rule 19: list position of the survival inventory tab to the player menu slot it wraps; the destroy slot (41) has none. */
    fun survivalMenu(position: Int): Int? = if (position in 0 until DESTROY_POSITION) position + 5 else null

    /** Rule 21: backing index a command slot id resolves to on a player. */
    fun commandBacking(id: Int, selected: Int): Int? = when (id) {
        in 0 until STORAGE -> id
        98 -> selected
        99 -> OFFHAND
        in 100..103 -> id - 64
        105 -> BODY
        106 -> SADDLE
        else -> null
    }

    /** Rule 21: player inventory menu slot of a command slot id, the crafting grid (500 to 503) included. */
    fun commandMenu(id: Int, selected: Int): Int? = if (id in 500..503) id - 499 else commandBacking(id, selected)?.let(::menu)

    fun commandEnderChest(id: Int): Int? = if (id in 200..226) id - 200 else null
}
