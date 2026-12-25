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

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.data.Trade
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.ResultSlot
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.TradeC2SP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.via.ViaTranslation
import kotlin.math.floor

/** loom: banner, dye, pattern, result and the selected pattern data slot (Animated widgets, Loom). */
class LoomMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 1) {
    /** Banner pattern registry ids of the selectable patterns. */
    var selectable: List<Int> = emptyList()
        private set

    init {
        own(0, 13, 26, SlotSection.INPUT) { ItemRules.banner(it) }
        own(1, 33, 26, SlotSection.INPUT) { dye(it) }
        own(2, 23, 45, SlotSection.INPUT) { pattern(it) }
        result(3, 143, 57) {
            for (index in 0..1) slots[index].stack?.let { slots[index].stack = it.with(count = it.count - 1) }
            if (slots[0].stack == null || slots[1].stack == null) data[0] = -1 else if (selected >= 0) setupResult()
        }
        playerBlock(8, 84)
        data[0] = -1
    }

    val selected get() = data[0]

    private val dyeColor: DyeColors?
        get() = when (val dye = slots[1].stack?.let { ItemRules.component(session, it, ItemRules.DYE) }) {
            is Number -> DyeColors.VALUES.getOrNull(dye.toInt())
            is String -> DyeColors.NAME_MAP[dye]
            else -> null
        }

    /** The dye slot item's colour, white without a dye component. */
    val color get() = dyeColor ?: DyeColors.WHITE

    /** The result is one banner with the selected pattern in the dye's colour as its last layer, or nothing at the layer limit; [recompute] clears an unselected result too. */
    private fun setupResult(recompute: Boolean = true) {
        val banner = slots[0].stack
        val pattern = selectable.getOrNull(selected)
        val layers = (banner?.let { ItemRules.component(session, it, BANNER_PATTERNS) } as? List<*>) ?: emptyList<Any>()
        if (layers.size >= MAX_LAYERS) {
            data[0] = -1
            slots[3].stack = null
            return
        }
        val color = dyeColor
        if (banner == null || pattern == null || color == null) {
            if (banner == null || color == null || recompute) slots[3].stack = null
            return
        }
        val layer = mapOf("pattern" to Codecs.IdOr<Any?>(pattern, null), "color" to color.ordinal)
        val components = banner.components
        slots[3].stack = banner.copy(count = 1, components = components.copy(added = components.added + (BANNER_PATTERNS to layers + layer), removed = components.removed - BANNER_PATTERNS))
    }

    private fun dye(stack: ItemStack) = ItemRules.inTag(session, LOOM_DYES, stack) && ItemRules.has(session, stack, ItemRules.DYE)
    private fun pattern(stack: ItemStack) = ItemRules.inTag(session, LOOM_PATTERNS, stack) && ItemRules.has(session, stack, ItemRules.PROVIDES_BANNER_PATTERNS)

    /** The patterns the pattern item provides, or the minecraft:no_item_required tag without one. */
    fun patterns(pattern: ItemStack? = slots[2].stack): List<Int> {
        val set = pattern?.let { ItemRules.component(session, it, ItemRules.PROVIDES_BANNER_PATTERNS) }
        return when {
            pattern == null -> tag(NO_ITEM_REQUIRED.toString())
            set is Codecs.IdSet -> set.tag?.let { tag(it) } ?: set.ids!!.toList()
            set is String -> if (set.startsWith("#")) tag(set.removePrefix("#")) else listOfNotNull(registry()?.getId(ResourceLocation.of(set)))
            else -> emptyList()
        }
    }

    private fun registry() = session.registries[BANNER_PATTERN] as? org.libreblock.data.registries.registries.registry.AbstractRegistry<Any?>

    private fun tag(name: String): List<Int> = session.tags.ids[BANNER_PATTERN]?.get(ResourceLocation.of(name))?.toList() ?: emptyList()

    /** The number of pattern layers of the banner in slot 0. */
    fun layers(stack: ItemStack? = slots[0].stack) = (stack?.let { ItemRules.component(session, it, BANNER_PATTERNS) } as? List<*>)?.size ?: 0

    override fun onSlotChanged(slot: Int) {
        if (slot in 0..2) update()
    }

    override fun click(slotIndex: Int, button: Int, mode: Int) {
        super.click(slotIndex, button, mode)
        update()
    }

    /** Recomputes the selectable list and the selection when the inputs change (spec Loom). */
    fun update() {
        val banner = slots[0].stack
        val dye = slots[1].stack
        val index = data[0]
        if (banner == null || dye == null) {
            selectable = emptyList()
            data[0] = -1
            if (index >= 0) slots[3].stack = null
            return
        }
        val old = selectable
        selectable = patterns()
        data[0] = when {
            selectable.size == 1 -> 0
            index !in old.indices -> -1
            else -> selectable.indexOf(old[index])
        }
        setupResult(recompute = index >= 0 || selected >= 0)
    }

    override fun clickButton(button: Int): Boolean {
        if (button !in selectable.indices) return false
        data[0] = button
        setupResult()
        changed()
        return true
    }

    override fun quickMove(index: Int): ItemStack? {
        val stack = slots[index].stack ?: return null
        return when {
            index == 3 -> move(index, 4, 40, true)?.also { slots[index].onTake(it) }
            index < 3 -> move(index, 4, 40, false)
            ItemRules.banner(stack) -> move(index, 0, 1, false)
            dye(stack) -> move(index, 1, 2, false)
            pattern(stack) -> move(index, 2, 3, false)
            index in 4 until 31 -> move(index, 31, 40, false)
            else -> move(index, 4, 31, false)
        }
    }

    companion object {
        const val MAX_LAYERS = 6
        val LOOM_DYES = minecraft("loom_dyes")
        val LOOM_PATTERNS = minecraft("loom_patterns")
        val NO_ITEM_REQUIRED = minecraft("no_item_required")
        val BANNER_PATTERN = minecraft("banner_pattern")
        val BANNER_PATTERNS = minecraft("banner_patterns")
    }
}

/** merchant: two payments, the result and the offers from the merchant-offers packet (Animated widgets, Merchant). */
class MerchantMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id) {
    var offers: List<Trade> = emptyList()
    var level = 0
    var experience = 0
    var showProgress = false
    var canRestock = false
    var selected = 0

    /** The selection hint of the result derivation (gaps-10 statement 13). */
    var hint = 0

    /** The offer the shown result comes from, and its xp for the experience bar (gaps-10 statement 13). */
    var active: Trade? = null
        private set
    var futureXp = 0
        private set

    /** The offer the last result set or removed came from, which a take trades even after a packet replaced the offers. */
    private var taken: Trade? = null

    init {
        add(Payment(0, 136))
        add(Payment(1, 162))
        add(object : ResultSlot(items, 2, 220, 37) {
            override var stack: ItemStack?
                get() = super.stack
                set(value) {
                    taken = this@MerchantMenu.active
                    super.stack = value
                    derive()
                }

            override fun mayPickup() = this@MerchantMenu.active?.let { satisfies(it, items[0], items[1]) || satisfies(it, items[1], items[0]) } == true

            override fun onTake(stack: ItemStack) = stack.also { trade() }
        })
        playerBlock(108, 84)
    }

    private inner class Payment(index: Int, x: Int) : MenuSlot(items, index, x, 37, SlotSection.INPUT) {
        override var stack: ItemStack?
            get() = super.stack
            set(value) {
                super.stack = value
                derive()
            }
    }

    /** Statement 13: the active offer, the result slot and the future xp from the payments. */
    fun derive() {
        active = null
        val a = items[0] ?: items[1]
        val b = if (items[0] == null) null else items[1]
        if (a == null) return setResult(null, 0)
        if (offers.isEmpty()) return
        val first = find(a, b)
        val offer = if (first != null && !outOfStock(first)) first else {
            active = first
            find(b, a)?.takeIf { !outOfStock(it) }
        }
        if (offer == null) return setResult(null, 0)
        active = offer
        setResult(offer.output, offer.xp)
    }

    private fun setResult(stack: ItemStack?, xp: Int) {
        items[2] = stack?.copyStack()
        futureXp = xp
    }

    private fun find(x: ItemStack?, y: ItemStack?): Trade? {
        if (hint > 0 && hint < offers.size) return offers[hint].takeIf { satisfies(it, x, y) }
        return offers.firstOrNull { satisfies(it, x, y) }
    }

    /** Statement 13.4: X pays cost A at its current count, Y pays cost B or is empty without one. */
    fun satisfies(offer: Trade, x: ItemStack?, y: ItemStack?): Boolean {
        val costA = offer.input1 ?: return false
        if (x == null || !pays(costA, x) || x.count < discountedCount(offer)) return false
        val costB = offer.input2 ?: return y == null
        return y != null && pays(costB, y) && y.count >= costB.count
    }

    private fun pays(cost: ItemStack, stack: ItemStack): Boolean {
        if (cost.item != stack.item) return false
        val noted = ViaTranslation.older(session.connection, ProtocolVersion.v1_21_4) // the notes of the translation differ between a cost and the stack that pays it
        val own = if (noted) stack.copy(components = ViaTranslation.original(stack.components)) else stack
        val required = if (noted) ViaTranslation.original(cost.components) else cost.components
        return required.added.all { (type, value) -> ItemDefaults.equals(ItemRules.component(session, own, type), value) }
    }

    /** Statement 14, steps 2 and 3, after the whole result was removed and derived again. */
    private fun trade() {
        val offer = taken ?: return
        val (first, second) = when {
            satisfies(offer, items[0], items[1]) -> 0 to 1
            satisfies(offer, items[1], items[0]) -> 1 to 0
            else -> null to null
        }
        if (first != null && second != null) {
            items[first] = items[first]!!.let { it.with(count = it.count - discountedCount(offer)) }
            offer.input2?.let { cost -> items[second] = items[second]!!.let { it.with(count = it.count - cost.count) } }
            offer.uses++
            derive()
        }
        experience += offer.xp
    }

    /** Statement 16: each step moves the result and trades once; the repeat continues while the new result is the same item. */
    override fun quickMove(index: Int): ItemStack? = when (index) {
        2 -> {
            val stack = slots[2].stack
            if (stack == null) null else {
                val left = moveTo(stack, 3, 39, true)
                if (left?.count == stack.count) null else {
                    slots[2].stack = null
                    trade()
                    stack
                }
            }
        }
        0, 1 -> move(index, 3, 39, false)
        in 3 until 30 -> move(index, 30, 39, false)
        else -> move(index, 3, 30, false)
    }

    override fun canTakeForPickAll(slot: MenuSlot) = false

    private class State(val uses: IntArray, val experience: Int, val active: Trade?, val futureXp: Int)

    override fun saveState(): Any = State(IntArray(offers.size) { offers[it].uses }, experience, active, futureXp)

    override fun restoreState(state: Any?) {
        state as State
        for ((index, uses) in state.uses.withIndex()) offers.getOrNull(index)?.uses = uses
        experience = state.experience
        active = state.active
        futureXp = state.futureXp
    }

    /** Replaces the offers (merchant-offers packet): the selection becomes 0 when it is past the new list; the active offer stays until the next derivation (statement 17). */
    fun update(offers: List<Trade>, level: Int, experience: Int, showProgress: Boolean, canRestock: Boolean) {
        this.offers = offers
        this.level = level
        this.experience = experience
        this.showProgress = showProgress
        this.canRestock = canRestock
        if (selected >= offers.size) selected = 0
        changed()
    }

    /** Selects a trade (spec Merchant): clears payments backward to 3..38, refills from 3..38 when empty, sends select-trade. */
    fun selectTrade(index: Int) {
        selected = index
        hint = index
        if (ViaTranslation.fillsTradesOnClient(session.connection.serverProtocol)) {
            // before the packet: the translation answers it with the server's whole menu
            clickTrade(offers.getOrNull(index))
            derive()
            session.connection.send(TradeC2SP(index))
            return changed()
        }
        var cleared = true
        for (slot in 0..1) {
            if (slots[slot].stack != null && move(slot, 3, 39, true) == null) {
                cleared = false
                break
            }
        }
        val offer = offers.getOrNull(index)
        if (cleared && offer != null && slots[0].stack == null && slots[1].stack == null) {
            fillPayment(0, discountedStack(offer))
            fillPayment(1, offer.input2)
        }
        derive()
        session.connection.send(TradeC2SP(index))
        changed()
    }

    /** The same moves as clicks, for a server that does not make them itself. */
    private fun clickTrade(offer: Trade?) {
        if (floating != null) return
        for (slot in 0..1) {
            if (slots[slot].stack != null && !clickBack(slot)) return
        }
        if (offer == null) return
        clickPayment(0, discountedStack(offer))
        clickPayment(1, offer.input2)
    }

    /** Puts the payment in [slot] back. A 1.8 server refuses the quick move of a payment and ignores every click until that is confirmed. */
    private fun clickBack(slot: Int): Boolean {
        ContainerClicks.click(this, slot, 0, PICKUP)
        val stack = floating ?: return false
        val merging = (38 downTo 3).filter { index -> slots[index].stack?.let { ItemRules.same(it, stack) && it.count < ItemRules.maxStackSize(it) } == true }
        for (index in merging + (38 downTo 3).filter { slots[it].stack == null }) {
            ContainerClicks.click(this, index, 0, PICKUP)
            if (floating == null) return true
        }
        ContainerClicks.click(this, slot, 0, PICKUP)
        return false
    }

    private fun clickPayment(target: Int, cost: ItemStack?) {
        if (cost == null) return
        for (index in 3 until 39) {
            val stack = slots[index].stack ?: continue
            if (!pays(cost, stack)) continue
            val existing = slots[target].stack
            if (existing != null && !ItemRules.same(existing, stack)) continue
            if (existing != null && existing.count >= ItemRules.maxStackSize(cost)) break
            ContainerClicks.click(this, index, 0, PICKUP)
            if (floating == null) return // not sent
            ContainerClicks.click(this, target, 0, PICKUP)
            if (floating != null) ContainerClicks.click(this, index, 0, PICKUP)
        }
    }

    private fun fillPayment(target: Int, cost: ItemStack?) {
        if (cost == null) return
        val max = ItemRules.maxStackSize(cost)
        for (index in 3 until 39) {
            val stack = slots[index].stack ?: continue
            if (!pays(cost, stack)) continue
            val existing = slots[target].stack
            if (existing != null && !ItemRules.same(existing, stack)) continue
            val current = existing?.count ?: 0
            if (current >= max) break
            val take = minOf(stack.count, max - current)
            slots[target].stack = stack.with(count = current + take)
            slots[index].stack = stack.with(count = stack.count - take)
        }
    }

    companion object {
        /** Out of stock: the client's use count at or above max uses (gaps-10 statement 15). */
        fun outOfStock(trade: Trade) = trade.uses >= trade.maxUsages

        /** Current cost A count: clamp(base + max(0, floor(base × demand × multiplier)) + special, 1, max stack), base × demand a wrapping int product (gaps-10 statement 13.5). */
        fun discountedCount(trade: Trade): Int {
            val input = trade.input1 ?: return 0
            val base = input.count
            val demand = maxOf(0, floor((base * trade.demand) * trade.priceMultiplier).toInt())
            return (base + demand + trade.specialPrice).coerceIn(1, ItemRules.maxStackSize(input))
        }

        fun discountedStack(trade: Trade): ItemStack? = trade.input1?.with(count = discountedCount(trade))
    }
}
