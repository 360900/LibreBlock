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

package org.libreblock.data.container.types

import org.libreblock.data.container.Container
import org.libreblock.data.container.ResultSlot
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.container.ContainerButtonC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerSlotStateChangedC2SP

/** Chest menus generic_9x1 to generic_9x6: the grid, then the player block (Menu layouts). */
open class ChestMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int, val rows: Int, place: (ItemStack) -> Boolean = { true }, blockY: Int = 31 + 18 * rows, dataSlots: Int = 0) : Container(session, type, title, id, dataSlots) {
    init {
        for (row in 0 until rows) for (column in 0 until 9) own(column + row * 9, 8 + column * 18, 18 + row * 18, SlotSection.CONTAINER, place = place)
        playerBlock(8, blockY)
    }

    override fun quickMove(index: Int) = if (index < rows * 9) move(index, rows * 9, slots.size, true) else move(index, 0, rows * 9, false)
}

/** shulker_box: three rows that refuse items which cannot go inside container items. */
class ShulkerBoxMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : ChestMenu(session, type, title, id, 3, { ItemRules.fitsInsideContainer(it) }, 84)

/** jukebox: 27 slots and the playlist position data slot; it moves like a chest, the spec has no quick-move row for it. */
class JukeboxMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : ChestMenu(session, type, title, id, 3, dataSlots = 1) {
    init {
        data[0] = -1
    }

    /** Data slot 0, the last playlist position, −1 when none. */
    val playlist get() = data[0]
}

/** generic_3x3, the dispenser and dropper menu. */
class DispenserMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id) {
    init {
        for (row in 0 until 3) for (column in 0 until 3) own(column + row * 3, 62 + column * 18, 17 + row * 18, SlotSection.CONTAINER)
        playerBlock(8, 84)
    }

    override fun quickMove(index: Int) = if (index < 9) move(index, 9, 45, true) else move(index, 0, 9, false)
}

/** hopper: five slots in a row. */
class HopperMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id) {
    init {
        for (index in 0 until 5) own(index, 44 + index * 18, 20, SlotSection.CONTAINER)
        playerBlock(8, 51)
    }

    override fun quickMove(index: Int) = if (index < 5) move(index, 5, 41, true) else move(index, 0, 5, false)
}

/** crafter_3x3: the grid with its disabled flags (data 0 to 8), the player block, the result 45 and the powered flag (data 9). */
class CrafterMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 10) {
    init {
        for (row in 0 until 3) for (column in 0 until 3) add(GridSlot(this, column + row * 3, 26 + column * 18, 17 + row * 18))
        playerBlock(8, 84)
        add(object : ResultSlot(items, 45, 134, 35, holderless = true, hoverHighlight = false) {
            override fun mayPickup() = false
        })
    }

    override val playerStart get() = 9

    fun disabled(slot: Int) = data.getOrElse(slot) { 0 } == 1
    val powered get() = data[9] == 1

    override fun quickMove(index: Int) = when {
        index == 45 -> null
        index < 9 -> move(index, 9, 45, true)
        else -> move(index, 0, 9, false)
    }

    /** The crafter slot toggle (Animated widgets, Crafter slots): normal clicks and swaps on an empty grid slot, never for a spectator. */
    override fun beforeClick(slotIndex: Int, button: Int, mode: Int) {
        if (slotIndex !in 0 until 9 || spectator || slots[slotIndex].stack != null) return
        val disabled = disabled(slotIndex)
        val enable = when (mode) {
            PICKUP -> if (disabled) true else if (floating == null) false else return
            SWAP -> if (disabled && inventory.getInventoryItem(button) != null) true else return
            else -> return
        }
        setData(slotIndex, if (enable) 0 else 1)
        session.connection.send(ContainerSlotStateChangedC2SP(slotIndex, id, enable))
        session.world.audio?.play2D(BUTTON_CLICK, 0.4f, if (enable) 1.0f else 0.75f)
    }

    companion object {
        val BUTTON_CLICK = minecraft("ui.button.click")
    }

    class GridSlot(private val menu: CrafterMenu, index: Int, x: Int, y: Int) : MenuSlot(menu.items, index, x, y, SlotSection.INPUT) {
        override fun mayPlace(stack: ItemStack) = !menu.disabled(index)
    }
}

/** lectern: one book slot at (0, 0) and the page data slot; the book view draws no slots. */
class LecternMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 1) {
    init {
        own(0, 0, 0, SlotSection.CONTAINER)
    }

    override val playerStart get() = slots.size

    val page get() = data[0]
    val book get() = this[0]

    /** Incremented whenever data slot 0 receives a value different from its previous one, so the book view follows the server's page. */
    @Volatile
    var pageChanges = 0
        private set

    /** The book in slot 0 when data slot 0 last changed, the content that page is clamped against. */
    @Volatile
    var pageBook: ItemStack? = null
        private set

    override fun setData(index: Int, value: Int) {
        val changed = index == 0 && value != data[0]
        super.setData(index, value)
        if (!changed) return
        pageBook = book
        pageChanges++
    }

    fun button(button: Int) = session.connection.send(ContainerButtonC2SP(id, button))

    companion object {
        const val PREVIOUS = 1
        const val NEXT = 2
        const val TAKE = 3
    }
}
