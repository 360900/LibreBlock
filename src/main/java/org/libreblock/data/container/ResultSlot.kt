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

package org.libreblock.data.container

import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemStack

/** A result slot: accepts nothing (Slot restrictions); [holderless] items draw without a holder, the crafter's has no hover highlight; [whole] takes always remove the whole result, whatever count was asked; [take] uses the menu's inputs; [repeated] ones are made again from what is left. */
open class ResultSlot(
    items: ContainerItems,
    storage: Int,
    x: Int,
    y: Int,
    override val holderless: Boolean = false,
    override val hoverHighlight: Boolean = true,
    private val whole: Boolean = true,
    val repeated: Boolean = false,
    private val take: (taken: ItemStack) -> Unit = {},
) : MenuSlot(items, storage, x, y, SlotSection.RESULT) {
    override fun mayPlace(stack: ItemStack) = false

    override fun remove(count: Int) = if (whole) stack!!.also { stack = null } else super.remove(count)

    override fun onTake(stack: ItemStack): ItemStack {
        take(stack)
        return stack
    }
}
