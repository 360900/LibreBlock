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

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantRWLock
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.PlayerItemManager
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.libreblock.protocol.via.OldRecipes
import org.libreblock.protocol.via.ViaTranslation

/** A menu (spec inventory/containers): its slots, data slots, carried stack and the click handler shared with the server. */
abstract class Container(
    val session: PlaySession,
    val type: ContainerType,
    val title: ChatComponent? = null,
    val id: Int,
    dataSlots: Int = 0,
) {
    val lock = ReentrantRWLock()
    val items = ContainerItems(lock)
    val slots: MutableList<MenuSlot> = ArrayList()
    val data = IntArray(dataSlots)
    var serverRevision = 0
    open var floating: ItemStack? by observed(null)
    var revision by observed(0L)
        private set

    private var quickCraftStatus = 0
    private var quickCraftType = -1
    val quickCraftSlots: MutableSet<MenuSlot> = LinkedHashSet()

    /** The selected item of a bundle by slot index (bundle rules), cleared when the slot changes. */
    val bundleSelection: MutableMap<Int, Int> = HashMap()
    var carriedBundleSelection = -1

    /** Counts slot list rebuilds, so state kept per slot object can be dropped when the slots are replaced. */
    var slotRebuilds = 0
        protected set

    /** Runs just before the slot list is replaced, while the outgoing slots are still in place (the screen leaves its hovered slot). */
    var beforeSlotRebuild: (() -> Unit)? = null

    open val inventory: PlayerInventory get() = session.player.items.inventory
    val infiniteMaterials get() = session.player.abilities.infiniteMaterials
    val spectator get() = session.player.gamemode == Gamemodes.SPECTATOR

    val size get() = slots.size

    operator fun get(slot: Int): ItemStack? = slots.getOrNull(slot)?.stack

    protected fun <T : MenuSlot> add(slot: T): T {
        slot.index = slots.size
        slots += slot
        return slot
    }

    protected fun own(index: Int, x: Int, y: Int, section: SlotSection, icon: String? = null, limit: Int = MenuSlot.MAX_STACK, place: (ItemStack) -> Boolean = { true }) = add(MenuSlot(items, index, x, y, section, icon, limit, place))

    protected fun result(index: Int, x: Int, y: Int, holderless: Boolean = false, whole: Boolean = true, take: () -> Unit = {}) = add(ResultSlot(items, index, x, y, holderless, whole = whole, take = { take(); it }))

    /** Servers before 1.13 name clicks and number enlarged maps in their own way, see [ToldResult] for what they tell of a result. */
    private val early get() = ViaTranslation.older(session.connection, ProtocolVersion.v1_13)
    private val countsNothing get() = ViaTranslation.countsNothing(session.connection)

    /** A result that servers before 1.17 make again from [inputs] without telling: since 1.13 it is there again with the same kinds of items left after a take. */
    protected fun repeatedResult(index: Int, x: Int, y: Int, inputs: IntRange, holderless: Boolean = false, take: () -> Unit): ResultSlot = add(
        ResultSlot(items, index, x, y, holderless, repeated = true) { taken ->
            val before = if (ViaTranslation.older(session.connection, ProtocolVersion.v1_17) && !early) stacks(inputs) else null
            take()
            if (before != null && sameKinds(before, stacks(inputs))) slots[index].stack = taken
            if (!early) return@ResultSlot taken
            told?.used()
            OldRecipes.numbered(session, taken)
        },
    )

    /** The crafting result as the server told it, for menus with a crafting grid. */
    protected open val told: ToldResult? get() = null

    internal fun stacks(range: IntRange) = range.map { slots[it].stack }

    /** The 27 main slots and the 9 hotbar slots of the player, sharing the player inventory's storage. */
    protected fun playerBlock(x: Int, y: Int, hotbarY: Int = y + 58) {
        val inventory = inventory.items
        for (row in 0 until 3) for (column in 0 until 9) add(MenuSlot(inventory, PlayerInventory.MAIN_SLOTS_START + column + row * 9, x + column * 18, y + row * 18, SlotSection.INVENTORY))
        for (column in 0 until 9) add(MenuSlot(inventory, PlayerInventory.HOTBAR_OFFSET + column, x + column * 18, hotbarY, SlotSection.HOTBAR))
    }

    /** The first menu index of the player block. */
    open val playerStart: Int get() = slots.size - 36

    open fun setItem(slot: Int, stack: ItemStack?) {
        val target = slots.getOrNull(slot) ?: return
        if (target.stack != stack) {
            bundleSelection -= slot
            target.stack?.bundleSelectedIndex = -1
        }
        val told = told?.takeIf { (slot == it.slot || slot in it.inputs) && it.active }
        when {
            told == null -> target.stack = stack
            slot == told.slot -> told.tell(stack)
            else -> told.changeCell(slot, stack)
        }
        onSlotChanged(slot)
        changed()
    }

    /** The server's whole contents, also its answer to a click it refused. */
    fun setItems(stacks: Array<ItemStack?>) {
        val told = told?.takeIf { it.active } ?: return stacks.forEachIndexed(::setItem)
        told.contents(stacks.getOrNull(told.slot)) { stacks.forEachIndexed(::setItem) }
    }

    private var clicks: Short = 0

    /** What a click is sent with: the revision, or for servers before 1.17 a number that comes back with the answer, each menu counts its own. */
    internal fun numberClick(): Int {
        if (!ViaTranslation.older(session.connection, ProtocolVersion.v1_17)) return serverRevision
        val number = (++clicks).toInt()
        told?.clicked(number)
        return number
    }

    /** The server accepted the click [number]; only servers before 1.17 say so. */
    fun clickAnswered(number: Int) {
        told?.answered(number)
        changed()
    }

    /** The server refused the click [number], its contents follow. */
    internal fun clickRefused(number: Int) {
        told?.refused(number)
    }

    internal fun stopWaiting() {
        val told = told ?: return
        lock.locked { told.stopWaiting() }
    }

    /** Once per player tick while the menu is open. */
    internal fun tickWaiting() {
        val told = told?.takeIf { it.active } ?: return
        lock.locked { told.tick() }
    }

    /** Whether a click on [slotIndex] would hit a result that is not shown (not yet told, or none) and a server before 1.17 would craft it without telling. Before 1.13 only the drop key needs a result. */
    internal fun hitsUntoldResult(slotIndex: Int, mode: Int): Boolean {
        val slot = slots.getOrNull(slotIndex) as? ResultSlot ?: return false
        if (!slot.repeated || slot.stack != null || quickCrafting || !ViaTranslation.older(session.connection, ProtocolVersion.v1_17)) return false
        return if (early) mode == THROW else mode == PICKUP || mode == QUICK_MOVE || mode == SWAP || mode == THROW
    }

    protected open fun onSlotChanged(slot: Int) = Unit

    open fun setData(index: Int, value: Int) {
        if (index !in data.indices) return
        data[index] = value
        changed()
    }

    fun changed() {
        revision++
    }

    internal open fun onOpen() = Unit

    /** The menu's own step when its screen is closed, replaced or covered; the menu itself may stay open. */
    open fun onClose() = Unit

    /** Closes from the client: the close packet, then the player inventory menu (closing rule 1); [force] closes without a packet. */
    fun close(force: Boolean = false) {
        val items = session.player.items
        val left = synchronized(items) { lock.locked { detach(items) } } // in the order of a close from the server
        if (!left || force) return
        session.connection.send(CloseContainerC2SP(id))
        if (this is PlayerInventory && ViaTranslation.older(session.connection, ProtocolVersion.v1_17)) floating = null // these servers throw the carried stack without telling
    }

    /** False when another menu is open by now. */
    private fun detach(items: PlayerItemManager): Boolean {
        onClose()
        if (id != PlayerInventory.CONTAINER_ID && this !is ClientContainer) items.containers.remove(id, this)
        if (!items.leave(this)) return false
        emptied()
        return true
    }

    /** The server empties the grid of this menu. */
    internal fun emptied() {
        told?.takeIf { it.active }?.let { lock.locked { it.closed() } }
    }

    /** The menu's quick-move rule (Quick move destinations): returns the original stack when anything moved, else null. */
    open fun quickMove(index: Int): ItemStack? = null

    open fun canTakeForPickAll(slot: MenuSlot) = true
    open fun canDragTo(slot: MenuSlot) = true
    open fun clickButton(button: Int): Boolean = false

    /** Runs before a click is applied and sent, such as the crafter slot toggle. */
    open fun beforeClick(slotIndex: Int, button: Int, mode: Int) = Unit

    /** Everything a local click can change: the slot storages, the carried stack, the data slots and the menu's own state. */
    class Snapshot internal constructor(val storages: List<Pair<ContainerItems, Map<Int, ItemStack>>>, val floating: ItemStack?, val data: IntArray, val state: Any?)

    fun snapshot() = Snapshot((slots.map { it.items } + listOf(inventory.items)).distinct().map { it to it.slots.toMap() }, floating, data.copyOf(), saveState())

    /** Puts back exactly what [snapshot] holds, without running any derivation or clearing rule (gaps-10 statement 12). */
    fun restore(snapshot: Snapshot) {
        for ((items, saved) in snapshot.storages) {
            for (key in items.slots.keys.toList()) if (key !in saved) items -= key
            for ((key, stack) in saved) if (items[key] !== stack) items[key] = stack
        }
        floating = snapshot.floating
        snapshot.data.copyInto(data)
        restoreState(snapshot.state)
        changed()
    }

    /** The menu's own state that a click changes beyond slots and data slots, such as merchant use counts. */
    protected open fun saveState(): Any? = null
    protected open fun restoreState(state: Any?) = Unit

    /** Whether [stack] is added to [existing]; a cursor stack put into a slot has to be the same. */
    internal fun joins(stack: ItemStack, existing: ItemStack) = if (early) OldRecipes.joins(session, stack, existing) else ItemRules.same(stack, existing)

    /** Moves [stack] into slots [start] until [end] (exclusive), merging first; returns what is left. */
    fun moveTo(stack: ItemStack, start: Int, end: Int, backward: Boolean): ItemStack? {
        var stack: ItemStack? = stack
        val range = if (backward) (end - 1 downTo start) else (start until end)
        if (ItemRules.maxStackSize(stack!!) > 1) {
            for (index in range) {
                val current = stack ?: break
                val slot = slots[index]
                val existing = slot.stack ?: continue
                if (!joins(current, existing)) continue
                val total = existing.count + current.count
                val max = slot.maxStackSize(existing)
                if (total <= max) {
                    slot.stack = existing.counted(total)
                    stack = null
                } else if (existing.count < max) {
                    stack = current.with(count = current.count - (max - existing.count))
                    slot.stack = existing.with(count = max)
                }
            }
        }
        val current = stack ?: return null
        for (index in range) {
            val slot = slots[index]
            if (slot.stack != null || !slot.mayPlace(current)) continue
            val count = minOf(current.count, when {
                countsNothing -> current.count
                early -> slot.limit // more than the item stacks to, which only commands and the creative mode make
                else -> slot.maxStackSize(current)
            })
            slot.stack = current.with(count = count)
            return current.with(count = current.count - count)
        }
        return current
    }

    /** One quick-move step from [index] to [start] until [end]: the usual pattern that returns the original stack when anything moved. */
    protected fun move(index: Int, start: Int, end: Int, backward: Boolean): ItemStack? {
        val slot = slots[index]
        val stack = slot.stack ?: return null
        val left = moveTo(stack, start, end, backward)
        if (left?.count == stack.count) return null
        slot.stack = left
        return stack
    }

    /**
     * One quick-move step from result [index] that takes the result as crafted; with [keep] a partial move keeps the remainder until the server's update and swings the main hand, else the remainder vanishes.
     * Servers before 1.17 tell nothing of the remainder: it is gone, except on 1.12, where the client keeps it until the server tells the result.
     */
    protected fun moveResult(index: Int, start: Int, end: Int, keep: Boolean = true): ItemStack? {
        val slot = slots[index]
        if (early && !ViaTranslation.older(session.connection, ProtocolVersion.v1_11)) slot.stack = slot.stack?.let { OldRecipes.numbered(session, it) } // also if it does not fit
        val stack = slot.stack ?: return null
        val left = moveTo(stack, start, end, true)
        if (left?.count == stack.count) return null
        slot.stack = null
        slot.onTake(stack)
        if (left != null && keep) {
            if (!ViaTranslation.older(session.connection, ProtocolVersion.v1_17) || early && !ViaTranslation.older(session.connection, ProtocolVersion.v1_12)) slot.stack = left
            drop(left)
        }
        return stack
    }

    /** Uses one item of every filled cell of the [size] crafting grid slots from [start]; a leftover goes into the cell or the inventory, and one that does not fit is dropped or, with infinite materials, lost. */
    protected fun useGrid(start: Int, size: Int) {
        if (ViaTranslation.older(session.connection, ProtocolVersion.v1_17)) return OldCrafting(this).use(start until start + size)
        for (index in start until start + size) {
            val slot = slots[index]
            val stack = slot.stack ?: continue
            val rest = stack.with(count = stack.count - 1)
            slot.stack = rest
            val leftover = leftover(stack) ?: continue
            when {
                rest == null -> slot.stack = leftover
                ItemRules.same(rest, leftover) -> slot.stack = rest.with(count = rest.count + 1)
                else -> give(leftover)
            }
        }
    }

    /** The empty container a used ingredient [stack] leaves. */
    internal fun leftover(stack: ItemStack) = CRAFTING_LEFTOVERS[stack.item.identifier]?.let { session.registries.item[it] }?.let { ItemStack(it) }

    /** Puts [stack] into the inventory; what does not fit is dropped or, with infinite materials, lost. Returns how many were dropped. */
    internal fun give(stack: ItemStack): Int {
        val left = inventory.add(stack)?.takeIf { !infiniteMaterials } ?: return 0
        drop(left)
        return left.count
    }

    /** The click handler (Client click model, rules 7 to 14) applied to this menu. */
    open fun click(slotIndex: Int, button: Int, mode: Int) {
        quickMoved = null
        quickRepeated = null
        when {
            mode == QUICK_CRAFT -> quickCraft(slotIndex, button)
            quickCraftStatus != 0 -> resetQuickCraft()
            (mode == PICKUP || mode == QUICK_MOVE) && (button == 0 || button == 1) -> pickup(slotIndex, button, mode)
            mode == SWAP && (button in 0 until 9 || button == OFFHAND_BUTTON) -> swap(slotIndex, button)
            mode == CLONE -> clone(slotIndex)
            mode == THROW -> throwItems(slotIndex, button)
            mode == PICKUP_ALL -> pickupAll(slotIndex, button)
        }
        told?.takeIf { it.active }?.show()
        changed()
    }

    private fun pickup(slotIndex: Int, button: Int, mode: Int) {
        if (slotIndex == OUTSIDE) {
            val carried = floating ?: return
            if (button == 0) {
                drop(carried)
                floating = null
            } else {
                drop(carried.counted(1))
                floating = if (carried.count == 1) null else carried.counted(carried.count - 1)
            }
            return
        }
        if (slotIndex < 0) return
        val slot = slots.getOrNull(slotIndex) ?: return
        if (mode == QUICK_MOVE) {
            if (!slot.mayPickup()) return
            if ((slot.stack?.count ?: 1) <= 0) return
            slot.stack?.let { lastQuickMoved = it }
            var moved = quickMove(slotIndex)
            quickMoved = moved
            while (moved != null) {
                if (!(if (early) OldRecipes.repeats(session, slot.stack, moved) else ItemRules.sameItem(slot.stack, moved))) break
                quickRepeated = moved
                moved = quickMove(slotIndex)
            }
            return
        }
        if (bundleOverride(slot, button)) return
        val stack = slot.stack
        val carried = floating
        if (((stack?.count ?: 1) <= 0 || (carried?.count ?: 1) <= 0) && (carried == null || slot.mayPlace(carried))) return pickupNothing(slot, stack, carried, button)
        if (stack == null) {
            if (carried != null) floating = slot.safeInsert(carried, if (button == 0) carried.count else 1, mostPut(carried))
            return
        }
        if (!slot.mayPickup()) return
        if (carried == null) {
            floating = slot.tryRemove(if (button == 0) stack.count else (stack.count + 1) / 2, Int.MAX_VALUE)
        } else if (slot.mayPlace(carried)) {
            if (ItemRules.same(stack, carried)) {
                floating = slot.safeInsert(carried, if (button == 0) carried.count else 1)
            } else if (carried.count <= slot.maxStackSize(carried, mostPut(carried))) {
                floating = stack
                slot.stack = carried
            }
        } else if (joins(stack, carried)) {
            val taken = slot.tryRemove(stack.count, ItemRules.maxStackSize(carried) - carried.count) ?: return
            floating = (if (early && !ItemRules.same(taken, stack)) taken else carried).counted(carried.count + taken.count) // a new map number is the one of all
        }
    }

    /** A plain click where the slot or the cursor has a stack without items, measured on 1.8.9. A cursor with less than none takes items out of the slot, one with none that puts one down has one too few. */
    private fun pickupNothing(slot: MenuSlot, stack: ItemStack?, carried: ItemStack?, button: Int) {
        if (carried == null || stack != null && !ItemRules.same(stack, carried)) {
            if (!slot.mayPickup()) return
            if (carried != null && carried.count > slot.maxStackSize(carried)) return
            floating = stack
            slot.stack = carried
            return
        }
        val count = when {
            stack != null -> minOf(if (button == 0) carried.count else 1, slot.maxStackSize(carried) - stack.count)
            button == 0 -> carried.count
            else -> 0
        }
        if (stack != null || button == 0) slot.stack = carried.counted((stack?.count ?: 0) + count)
        floating = if (carried.count == count) null else carried.counted(carried.count - count)
    }

    /** The stack the first step of the latest click moved by shift-clicking, null when nothing moved. */
    var quickMoved: ItemStack? = null
        private set

    /** The stack of the last step that left the item in the slot, so that another one was tried. */
    var quickRepeated: ItemStack? = null
        private set

    /** The last shift-clicked stack, for the Shift double-click collect. */
    var lastQuickMoved: ItemStack? = null

    /** How many of [stack] a click puts down where nothing of it lies. */
    private fun mostPut(stack: ItemStack) = if (ViaTranslation.putsWholeStacks(session.connection)) OLD_STACK else ItemRules.maxStackSize(stack)

    private fun swap(slotIndex: Int, button: Int) {
        val slot = slots.getOrNull(slotIndex) ?: return
        val inventory = inventory
        val source = inventory.getInventoryItem(button)
        val stack = slot.stack
        if (source == null && stack == null) return
        if (source == null) {
            if (!slot.mayPickup()) return
            inventory.setInventoryItem(button, stack)
            slot.stack = null
            val taken = slot.onTake(stack!!)
            if (taken !== stack && !ViaTranslation.older(session.connection, ProtocolVersion.v1_11)) inventory.setInventoryItem(button, taken)
        } else if (stack == null) {
            if (!slot.mayPlace(source)) return
            val max = slot.maxStackSize(source, mostPut(source))
            if (source.count > max) {
                slot.stack = source.with(count = max)
                inventory.setInventoryItem(button, source.with(count = source.count - max))
            } else {
                inventory.setInventoryItem(button, null)
                slot.stack = source
            }
        } else if (slot.mayPickup() && slot.mayPlace(source)) {
            val max = if (ViaTranslation.swapsByRoom(session.connection)) slot.maxStackSize(source) else slot.maxStackSize(source, mostPut(source))
            if (source.count > max) {
                slot.stack = source.with(count = max)
                inventory.setInventoryItem(button, source.with(count = source.count - max))
                inventory.add(stack)?.let { drop(it) }
            } else {
                inventory.setInventoryItem(button, stack)
                slot.stack = source
            }
        } else if (countsNothing && slot is ResultSlot && slot.mayPickup() && (0 until 36).any { inventory.getInventoryItem(it) == null }) { // the inventory takes what was there
            inventory.setInventoryItem(button, stack)
            inventory.add(source)?.let { drop(it) }
            slot.stack = null
            slot.onTake(stack)
        }
    }

    private fun clone(slotIndex: Int) {
        if (!infiniteMaterials || floating != null || slotIndex < 0) return
        val stack = slots.getOrNull(slotIndex)?.stack ?: return
        floating = stack.with(count = ItemRules.maxStackSize(stack))
    }

    private fun throwItems(slotIndex: Int, button: Int) {
        if (floating != null || slotIndex < 0 || (button != 0 && button != 1) || session.player.items.creative.sync.throttled) return
        val slot = slots.getOrNull(slotIndex) ?: return
        if ((slot.stack?.count ?: 1) <= 0) {
            slot.stack = null
            return
        }
        val count = if (button == 0) 1 else slot.stack?.count ?: return
        var taken = slot.tryRemove(count, Int.MAX_VALUE) ?: return
        drop(taken)
        if (button != 1 || ViaTranslation.older(session.connection, ProtocolVersion.v1_17)) return // these servers throw a result once
        while (ItemRules.sameItem(slot.stack, taken)) {
            val next = slot.stack?.count ?: return
            taken = slot.tryRemove(next, Int.MAX_VALUE) ?: return
            drop(taken)
        }
    }

    private fun pickupAll(slotIndex: Int, button: Int) {
        if (slotIndex < 0) return
        val clicked = slots.getOrNull(slotIndex) ?: return
        var carried = floating ?: return
        if (clicked.stack != null && clicked.mayPickup()) return
        val indices = if (button == 0) slots.indices else slots.indices.reversed()
        val max = ItemRules.maxStackSize(carried)
        for (pass in 0..1) {
            for (index in indices) {
                if (carried.count >= max) break
                val slot = slots[index]
                val stack = slot.stack ?: continue
                if (!canQuickReplace(slot, carried, true) || !slot.mayPickup() || !canTakeForPickAll(slot)) continue
                if (pass == 0 && stack.count == ItemRules.maxStackSize(stack)) continue
                if (stack.count <= 0) {
                    carried = carried.counted(carried.count + stack.count)
                    slot.stack = null
                    continue
                }
                val taken = slot.tryRemove(stack.count, max - carried.count) ?: continue
                carried = carried.counted(carried.count + taken.count)
            }
        }
        floating = carried
    }

    private fun quickCraft(slotIndex: Int, button: Int) {
        val previous = quickCraftStatus
        quickCraftStatus = button and 3
        val carried = floating
        if ((previous != 1 || quickCraftStatus != 2) && previous != quickCraftStatus) return resetQuickCraft()
        if (carried == null) return resetQuickCraft()
        when (quickCraftStatus) {
            0 -> {
                quickCraftType = (button shr 2) and 3
                if (quickCraftType == 0 || quickCraftType == 1 || (quickCraftType == 2 && infiniteMaterials)) {
                    quickCraftStatus = 1
                    quickCraftSlots.clear()
                } else {
                    resetQuickCraft()
                }
            }

            1 -> {
                val slot = slots.getOrNull(slotIndex) ?: return
                if (canQuickCraft(slot, carried)) quickCraftSlots += slot
            }

            2 -> {
                if (quickCraftSlots.size == 1 && !ViaTranslation.putsWholeStacks(session.connection)) {
                    val index = quickCraftSlots.first().index
                    val type = quickCraftType
                    resetQuickCraft()
                    click(index, type, PICKUP)
                    return
                }
                var remaining = carried.count
                for (slot in quickCraftSlots) {
                    if (!canQuickReplace(slot, carried, true) || !slot.mayPlace(carried) || !(quickCraftType == 2 || carried.count >= quickCraftSlots.size) || !canDragTo(slot)) continue
                    val existing = slot.stack?.count ?: 0
                    val max = minOf(ItemRules.maxStackSize(carried), slot.maxStackSize(carried))
                    val count = minOf(placeCount(quickCraftType, carried, quickCraftSlots.size) + existing, max)
                    remaining -= count - existing
                    slot.stack = carried.counted(count)
                }
                if (quickCraftSlots.isNotEmpty()) floating = carried.with(count = remaining)
                resetQuickCraft()
            }

            else -> resetQuickCraft()
        }
    }

    fun canQuickCraft(slot: MenuSlot, carried: ItemStack) = canQuickReplace(slot, carried, true) && slot.mayPlace(carried) && (quickCraftType == 2 || carried.count > quickCraftSlots.size) && canDragTo(slot)

    val quickCrafting get() = quickCraftStatus != 0
    val quickCraftKind get() = quickCraftType

    fun resetQuickCraft() {
        quickCraftStatus = 0
        quickCraftSlots.clear()
    }

    /** Bundle item override (Bundle item override, rules 1 to 8); true when it consumed the click. */
    protected open fun bundleOverride(slot: MenuSlot, button: Int): Boolean = BundleClicks.click(this, slot, button)

    /** A local drop only swings the main hand: the server creates the item entity. */
    open fun drop(stack: ItemStack) {
        session.player.startSwing(Hands.MAIN)
    }

    companion object {
        private const val OLD_STACK = 64
        const val PICKUP = 0
        const val QUICK_MOVE = 1
        const val SWAP = 2
        const val CLONE = 3
        const val THROW = 4
        const val QUICK_CRAFT = 5
        const val PICKUP_ALL = 6
        const val OUTSIDE = -999
        const val OFFHAND_BUTTON = 40

        /** The fixed leftovers of crafting ingredients. */
        private val CRAFTING_LEFTOVERS = mapOf(
            "water_bucket" to "bucket", "lava_bucket" to "bucket", "milk_bucket" to "bucket",
            "dragon_breath" to "glass_bottle", "honey_bottle" to "glass_bottle",
        ).entries.associate { minecraft(it.key) to minecraft(it.value) }

        internal fun sameKinds(a: List<ItemStack?>, b: List<ItemStack?>) = a.size == b.size && a.zip(b).all { (x, y) -> if (x == null || y == null) x == y else ItemRules.same(x, y) }

        fun canQuickReplace(slot: MenuSlot?, stack: ItemStack?, sizeMatters: Boolean): Boolean {
            val existing = slot?.stack ?: return true
            if (stack == null || !ItemRules.same(stack, existing)) return false
            return existing.count + (if (sizeMatters) 0 else stack.count) <= ItemRules.maxStackSize(stack)
        }

        fun placeCount(type: Int, carried: ItemStack, slots: Int) = when (type) {
            0 -> carried.count / slots
            1 -> 1
            2 -> ItemRules.maxStackSize(carried)
            else -> carried.count
        }
    }
}
