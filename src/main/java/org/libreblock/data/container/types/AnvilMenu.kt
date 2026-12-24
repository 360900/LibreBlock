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
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.ResultSlot
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.local.ExperienceCondition
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.ChatComponentUtil
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.block.AnvilItemNameC2SP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.tags.MinecraftTagTypes

/** anvil: input, addition, result and the cost data slot; the client evaluates result and cost itself (spec inventory/anvil). */
class AnvilMenu(session: PlaySession, type: ContainerType, title: ChatComponent?, id: Int) : Container(session, type, title, id, 1) {
    /** The two-slot smithing table of a server older than 1.20, which the translation opens as an anvil: no name, no cost, and only the server knows the result. */
    val smithing = isSmithing(session, title)

    /** The stored name S, null while unset. */
    var name: String? = null
        private set

    /** Receives the new slot 0 stack whenever it changes during an evaluation; without one the menu runs the field's reset itself. */
    var inputListener: ((ItemStack?) -> Unit)? = null

    /** The units of the addition the last evaluation used and whether it was a pure rename. */
    var units = 0
        private set
    var renameOnly = false
        private set

    private var input: ItemStack? = null
    private var evaluating = false
    private var clicking = false

    init {
        add(Input(0, 27, SlotSection.INPUT))
        add(Input(1, 76, SlotSection.SECOND_INPUT))
        add(object : ResultSlot(items, 2, 134, 47) {
            override fun mayPickup() = takeable
            override var stack: ItemStack?
                get() = super.stack
                set(value) {
                    val old = super.stack
                    super.stack = value
                    if (clicking && !evaluating && old != null && (value?.count ?: 0) < old.count) take()
                }
        })
        playerBlock(8, 84)
    }

    private inner class Input(index: Int, x: Int, section: SlotSection) : MenuSlot(items, index, x, 47, section) {
        override var stack: ItemStack?
            get() = super.stack
            set(value) {
                super.stack = value
                evaluate()
            }
    }

    val cost get() = data[0]
    val takeable get() = smithing || cost > 0 && (infiniteMaterials || session.player.experienceCondition.level >= cost)

    /** A rename attempt with the field text [text]; returns true when a rename packet was sent. */
    fun rename(text: String): Boolean {
        if (smithing) return false
        val stack = slots[0].stack ?: return false
        val normalized = if (!has(stack, CUSTOM_NAME) && text == hoverText(stack)) "" else text
        val filtered = filter(normalized) ?: return false
        if (filtered == name) return false
        name = filtered
        evaluate()
        session.connection.send(AnvilItemNameC2SP(normalized))
        return true
    }

    override fun click(slotIndex: Int, button: Int, mode: Int) {
        clicking = true
        try {
            super.click(slotIndex, button, mode)
        } finally {
            clicking = false
        }
    }

    private class State(val experience: ExperienceCondition, val input: ItemStack?, val units: Int, val renameOnly: Boolean)

    override fun saveState(): Any = State(session.player.experienceCondition, input, units, renameOnly)

    override fun restoreState(state: Any?) {
        state as State
        session.player.experienceCondition = state.experience
        input = state.input
        units = state.units
        renameOnly = state.renameOnly
    }

    override fun quickMove(index: Int): ItemStack? = when (index) {
        2 -> move(index, 3, 39, true)
        0, 1 -> move(index, 3, 39, false)
        else -> move(index, 0, 2, false)
    }

    /** The hover-name text of [stack] in the client's language (Terms). */
    fun hoverText(stack: ItemStack): String {
        if (has(stack, CUSTOM_NAME)) return plain(value(stack, CUSTOM_NAME))
        return ItemTooltipGenerator.hoverName(stack, ItemTooltipGenerator.TooltipContext(session.language, session.registries, session.tags)).message
    }

    /** The plain string of a text in data form: literal text is kept as it is, legacy formatting codes included. */
    private fun plain(text: Any?): String = when (text) {
        is String -> text
        is List<*> -> text.joinToString("") { plain(it) }
        is Map<*, *> -> (text["text"] as? String ?: ChatComponent.ofTree(text.filterKeys { it != "extra" }, session.language, null, false).message) + (text["extra"] as? List<*>).orEmpty().joinToString("") { plain(it) }
        else -> ChatComponent.ofTree(text, session.language, null, false).message
    }

    /** Evaluates the slots and the stored name and writes the result slot and the cost data slot. */
    fun evaluate() {
        if (smithing) return
        val stack = slots[0].stack
        if (stack != input) {
            input = stack
            val listener = inputListener
            if (listener != null) listener(stack) else if (stack != null) rename(hoverText(stack))
        }
        val outcome = compute()
        units = outcome.units
        renameOnly = outcome.renameOnly
        evaluating = true
        try {
            slots[2].stack = outcome.result
        } finally {
            evaluating = false
        }
        data[0] = outcome.cost
        changed()
    }

    private fun take() {
        if (smithing) {
            for (index in 0 until 2) slots[index].let { slot -> slot.stack = slot.stack?.let { it.with(count = it.count - 1) } }
            return
        }
        val cost = data[0]
        val units = units
        val renameOnly = renameOnly
        if (!infiniteMaterials) session.player.experienceCondition.let { session.player.experienceCondition = it.copy(level = it.level - cost) }
        val addition = slots[1].stack
        if (units > 0) slots[1].stack = addition?.with(count = addition.count - units) else if (!renameOnly) slots[1].stack = null
        data[0] = 0
        slots[0].stack = null
    }

    private class Outcome(val result: ItemStack?, val cost: Int, val units: Int = 0, val renameOnly: Boolean = false)

    private fun compute(): Outcome {
        val input = slots[0].stack ?: return NONE
        val list = listType(input)
        if (!has(input, list)) return NONE
        val addition = slots[1].stack
        var components = input.components
        val enchantments = LinkedHashMap(enchantments(input))
        val penalty = repairCost(input).toLong() + repairCost(addition)
        var price = 0
        var rename = 0
        var units = 0
        if (addition != null) {
            val book = has(addition, STORED_ENCHANTMENTS)
            if (damageable(input) && repairs(input, addition)) {
                val max = maxDamage(input)
                var damage = damage(input)
                var step = minOf(damage, max / 4)
                if (step <= 0) return NONE
                while (step > 0 && units < addition.count) {
                    damage -= step
                    price++
                    units++
                    step = minOf(damage, max / 4)
                }
                components = with(input, components, DAMAGE, damage.coerceIn(0, max))
            } else {
                if (!book && (input.item != addition.item || !damageable(input))) return NONE
                if (damageable(input) && !book) {
                    val max = maxDamage(input)
                    val damage = maxOf(0, max - ((max - damage(input)) + (maxDamage(addition) - damage(addition)) + max * 12 / 100))
                    if (damage < damage(input)) {
                        components = with(input, components, DAMAGE, damage.coerceIn(0, max))
                        price += 2
                    }
                }
                var compatible = false
                var incompatible = false
                for ((id, level) in enchantments(addition)) {
                    val entry = entry(id) ?: continue
                    val current = enchantments[id] ?: 0
                    var next = if (current == level) level + 1 else maxOf(level, current)
                    var fits = infiniteMaterials || input.item.identifier == ENCHANTED_BOOK || inSet(entry["supported_items"], MinecraftTagTypes.ITEM, input.item)
                    for (other in enchantments.keys) {
                        if (other == id || !(excludes(entry, other) || excludes(entry(other), id))) continue
                        fits = false
                        price++
                    }
                    if (!fits) {
                        incompatible = true
                        continue
                    }
                    compatible = true
                    next = minOf(next, (entry["max_level"] as Number).toInt())
                    enchantments[id] = next.coerceAtMost(255)
                    val fee = (entry["anvil_cost"] as Number).toInt().let { if (book) maxOf(1, it / 2) else it }
                    price += fee * next
                    if (input.count > 1) price = COUNT_PRICE
                }
                if (incompatible && !compatible) return NONE
            }
        }
        val name = name
        if (name != null && !ChatComponentUtil.isBlank(name)) {
            if (name != hoverText(input)) {
                rename = 1
                price++
                components = with(input, components, CUSTOM_NAME, name)
            }
        } else if (has(input, CUSTOM_NAME)) {
            rename = 1
            price++
            components = without(input, components, CUSTOM_NAME)
        }
        var cost = if (price <= 0) 0 else (penalty + price).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        val renameOnly = rename == price && rename > 0
        if (renameOnly && cost >= TOO_EXPENSIVE) cost = TOO_EXPENSIVE - 1
        if (price <= 0 || (cost >= TOO_EXPENSIVE && !infiniteMaterials)) return Outcome(null, cost, units, renameOnly)
        val repair = maxOf(repairCost(input), repairCost(addition)).let { if (renameOnly) it else minOf(2L * it + 1, Int.MAX_VALUE.toLong()).toInt() }
        components = with(input, components, REPAIR_COST, repair)
        components = with(input, components, list, enchantments)
        return Outcome(ItemStackUtil.of(input.item, input.count, session, components), cost, units, renameOnly)
    }

    private fun defaults(stack: ItemStack) = ItemDefaults.of(stack.item, session.registries)

    private fun value(stack: ItemStack, type: ResourceLocation): Any? {
        if (type in stack.components.removed) return null
        if (type in stack.components.added) return stack.components.added[type]
        return defaults(stack)[type]
    }

    private fun has(stack: ItemStack, type: ResourceLocation) = type !in stack.components.removed && (type in stack.components.added || type in defaults(stack))

    private fun int(stack: ItemStack, type: ResourceLocation) = (value(stack, type) as? Number)?.toInt() ?: 0

    private fun maxDamage(stack: ItemStack) = maxOf(0, int(stack, MAX_DAMAGE))
    private fun damage(stack: ItemStack) = int(stack, DAMAGE).coerceIn(0, maxDamage(stack))
    private fun damageable(stack: ItemStack) = has(stack, MAX_DAMAGE) && has(stack, DAMAGE) && !has(stack, UNBREAKABLE)
    private fun repairCost(stack: ItemStack?) = stack?.let { int(it, REPAIR_COST) } ?: 0
    private fun listType(stack: ItemStack) = if (stack.item.identifier == ENCHANTED_BOOK) STORED_ENCHANTMENTS else ENCHANTMENTS

    @Suppress("UNCHECKED_CAST")
    private fun enchantments(stack: ItemStack) = value(stack, listType(stack)) as? Map<Int, Int> ?: emptyMap()

    private fun repairs(input: ItemStack, addition: ItemStack): Boolean {
        val items = (value(input, REPAIRABLE) as? Map<*, *>)?.get("items") as? Codecs.IdSet ?: return false
        return ItemRules.inIdSet(session, items, addition)
    }

    private fun entry(id: Int) = SyncedData.entry(session.registries, ENCHANTMENT, id)

    private fun excludes(entry: Map<*, *>?, other: Int) = entry != null && inSet(entry["exclusive_set"], ENCHANTMENT, session.registries.enchantment.getOrNull(other))

    /** Whether a holder set in data form (a tag, an id or a list of ids) holds [value]. */
    private fun inSet(set: Any?, registry: ResourceLocation, value: RegistryItem?): Boolean = value != null && when (set) {
        is String -> if (set.startsWith("#")) session.tags.isIn(registry, ResourceLocation.of(set.substring(1)), value) else ResourceLocation.of(set) == value.identifier
        is List<*> -> set.any { ResourceLocation.of(it.toString()) == value.identifier }
        else -> false
    }

    private fun with(stack: ItemStack, components: ItemComponents, type: ResourceLocation, value: Any?) = ItemRules.with(session, stack.item, components, type, value)

    private fun without(stack: ItemStack, components: ItemComponents, type: ResourceLocation): ItemComponents {
        val removed = if (type in defaults(stack)) components.removed + type else components.removed - type
        return components.copy(added = components.added - type, removed = removed)
    }

    companion object {
        const val MAX_NAME = 50
        const val TOO_EXPENSIVE = 40
        private const val COUNT_PRICE = 40
        private val NONE = Outcome(null, 0)
        private val CUSTOM_NAME = minecraft("custom_name")
        private val DAMAGE = minecraft("damage")
        private val MAX_DAMAGE = minecraft("max_damage")
        private val UNBREAKABLE = minecraft("unbreakable")
        private val REPAIR_COST = minecraft("repair_cost")
        private val REPAIRABLE = minecraft("repairable")
        private val ENCHANTMENTS = minecraft("enchantments")
        private val STORED_ENCHANTMENTS = minecraft("stored_enchantments")
        private val ENCHANTED_BOOK = minecraft("enchanted_book")
        private val ENCHANTMENT = minecraft("enchantment")
        private const val SMITHING_TITLE = "container.upgrade"

        /** The translation keeps the title the server sent; a smithing table under another title stays an anvil. */
        private fun isSmithing(session: PlaySession, title: ChatComponent?) =
            ViaTranslation.opensSmithingAsAnvil(session.connection.serverProtocol) && (title as? BaseComponent)?.translationKey == SMITHING_TITLE

        /** Drops U+00A7, controls below U+0020 and U+007F; null when more than [MAX_NAME] units remain. */
        fun filter(text: String): String? {
            val cleaned = buildString(text.length) {
                for (c in text) if (c >= ' ' && c != '\u007f' && c != '§') append(c)
            }
            return if (cleaned.length <= MAX_NAME) cleaned else null
        }
    }
}
