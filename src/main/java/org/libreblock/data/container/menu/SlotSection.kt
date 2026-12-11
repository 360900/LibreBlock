/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.container.menu

/** Slot sections in their fixed order (spec inventory/containers, Menu layouts); the order drives drawing and Tab stops. */
enum class SlotSection(val rank: Int) {
    EQUIPMENT(1),
    CONTAINER(2),
    INPUT(4),
    SECOND_INPUT(5),
    FUEL(6),
    RESULT(8),
    INVENTORY(10),
    HOTBAR(11),
    DESTROY_ITEM(11),
    ;
}
