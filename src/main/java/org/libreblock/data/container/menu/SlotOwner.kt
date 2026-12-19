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

import org.libreblock.data.container.ContainerItems

/** The container a menu slot belongs to; the Shift double-click collect only takes from slots of the clicked slot's owner. */
sealed interface SlotOwner {

    /** The slots stored in [items], compared by identity. */
    class Storage(val items: ContainerItems) : SlotOwner {
        override fun equals(other: Any?) = other is Storage && other.items === items
        override fun hashCode() = System.identityHashCode(items)
    }

    /** The player inventory's crafting result, a container of its own. */
    object CraftResult : SlotOwner

    /** The player inventory's 2 × 2 crafting grid, a container of its own. */
    object CraftGrid : SlotOwner
}
