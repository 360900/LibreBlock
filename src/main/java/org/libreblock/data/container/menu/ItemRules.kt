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

import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.creative.CreativeTabOutput
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.registries.item.items.Item
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.protocol.via.OlderContent
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.tags.MinecraftTagTypes

/** Item tests used by slot restrictions, quick moves and the bundle override (spec inventory/containers). */
object ItemRules {
    private val EQUIPMENT_SLOTS = listOf("mainhand", "feet", "legs", "chest", "head", "offhand", "body", "saddle")
    val EQUIPPABLE = minecraft("equippable")
    val COOKING_FUEL = minecraft("cooking_fuel")
    val BREWING_FUEL = minecraft("brewing_fuel")
    val MAP_ID = minecraft("map_id")
    val DYE = minecraft("dye")
    val PROVIDES_BANNER_PATTERNS = minecraft("provides_banner_patterns")
    val BUNDLE_CONTENTS = minecraft("bundle_contents")
    val BEES = minecraft("bees")
    val JUKEBOX_PLAYABLE = minecraft("jukebox_playable")
    val CREATIVE_SLOT_LOCK = minecraft("creative_slot_lock")
    val ENCHANTMENTS = minecraft("enchantments")
    val STORED_ENCHANTMENTS = minecraft("stored_enchantments")
    val MAX_DAMAGE = minecraft("max_damage")
    val DAMAGE = minecraft("damage")
    val UNBREAKABLE = minecraft("unbreakable")
    val REPAIR_COST = minecraft("repair_cost")
    val BREWING_POTION_INPUTS = minecraft("brewing_potion_inputs")
    private val OLD_POTION_INPUTS = setOf(minecraft("potion"), minecraft("splash_potion"), minecraft("lingering_potion"), minecraft("glass_bottle"))
    val BUCKET = minecraft("bucket")
    val PAPER = minecraft("paper")
    val MAP = minecraft("map")
    val FILLED_MAP = minecraft("filled_map")
    val GLASS_PANE = minecraft("glass_pane")
    val LAPIS = minecraft("lapis_lazuli")
    val BOOK = minecraft("book")
    val ENCHANTED_BOOK = minecraft("enchanted_book")

    /** Same item and same components; the count is ignored. */
    fun same(a: ItemStack?, b: ItemStack?): Boolean {
        if (a == null || b == null) return a === b
        return a.item == b.item && a.components == b.components && a.display == b.display && a.durability == b.durability && a.enchanting == b.enchanting && a.hide == b.hide && a.nbt == b.nbt
    }

    fun sameItem(a: ItemStack?, b: ItemStack?) = a != null && b != null && a.item == b.item

    /** The stack's `minecraft:max_stack_size` over its item's default. */
    fun maxStackSize(stack: ItemStack): Int = ItemData.maxStackSize(stack)

    /** The value of a component on [stack]: the added value, nothing when removed, else the item's default. */
    fun component(session: PlaySession, stack: ItemStack, type: ResourceLocation): Any? {
        if (type in stack.components.added) return stack.components.added[type]
        if (type in stack.components.removed) return null
        session.registries.misc.getComponents(stack.item)[type.toString()]?.let { return it }
        return ItemDefaults.of(stack.item, session.registries)[type]
    }

    fun has(session: PlaySession, stack: ItemStack, type: ResourceLocation): Boolean {
        if (type in stack.components.added) return true
        if (type in stack.components.removed) return false
        if (type.toString() in session.registries.misc.getComponents(stack.item)) return true
        return type in ItemDefaults.of(stack.item, session.registries)
    }

    /** [components] of [item] with [type] set to [value], normalized against the item's defaults. */
    fun with(session: PlaySession, item: Item, components: ItemComponents, type: ResourceLocation, value: Any?): ItemComponents {
        val defaults = ItemDefaults.of(item, session.registries)
        if (type in defaults && ItemDefaults.equals(value, defaults[type])) return components.copy(added = components.added - type, removed = components.removed - type)
        return components.copy(added = components.added + (type to value), removed = components.removed - type)
    }

    /** The equipment slot name of the equippable component (feet, legs, chest, head, offhand, body, saddle, mainhand), or null. */
    fun equipmentSlot(session: PlaySession, stack: ItemStack): String? = when (val slot = (component(session, stack, EQUIPPABLE) as? Map<*, *>)?.get("slot")) {
        is Int -> EQUIPMENT_SLOTS.getOrNull(slot)
        is String -> slot
        else -> null
    }

    fun isItem(stack: ItemStack, id: ResourceLocation) = stack.item.identifier == id

    fun inTag(session: PlaySession, tag: ResourceLocation, stack: ItemStack) = session.tags.isIn(MinecraftTagTypes.ITEM, tag, stack.item)

    fun inIdSet(session: PlaySession, set: Codecs.IdSet, stack: ItemStack): Boolean {
        set.tag?.let { return inTag(session, ResourceLocation.of(it), stack) }
        return session.registries.item.getId(stack.item) in (set.ids ?: return false)
    }

    fun inPropertySet(session: PlaySession, set: ResourceLocation, stack: ItemStack): Boolean {
        val ids = session.player.items.recipes.propertySets[set] ?: return false
        return session.registries.item.getId(stack.item) in ids
    }

    fun cookingFuel(session: PlaySession, stack: ItemStack) = has(session, stack, COOKING_FUEL)
    fun brewingFuel(session: PlaySession, stack: ItemStack) = has(session, stack, BREWING_FUEL)

    /** The brewing bottle filter: items in the minecraft:brewing_potion_inputs item tag, which older servers do not have. */
    fun potionInput(session: PlaySession, stack: ItemStack): Boolean {
        if (inTag(session, BREWING_POTION_INPUTS, stack)) return true
        return stack.item.identifier in OLD_POTION_INPUTS && !session.tags.bound(MinecraftTagTypes.ITEM, BREWING_POTION_INPUTS) && ViaTranslation.older(session.connection, ViaTranslation.CLIENT)
    }

    /** Whether the server has [stack] with all that is in it. */
    fun enabled(session: PlaySession, stack: ItemStack) = CreativeTabOutput.VANILLA in session.features && OlderContent.has(session.connection.serverProtocol, stack, session.registries, session.features)

    /** Damageable: has max_damage and damage and lacks unbreakable (inventory/anvil Terms, item/client-behavior). */
    fun damageable(session: PlaySession, stack: ItemStack) = has(session, stack, MAX_DAMAGE) && has(session, stack, DAMAGE) && !has(session, stack, UNBREAKABLE)

    /** The smithing template kind path segment (netherite_upgrade or armor_trim), or null when [stack] is not a smithing template. */
    fun smithingTemplateKind(stack: ItemStack?): String? {
        val path = stack?.item?.identifier?.path ?: return null
        return when {
            path == "netherite_upgrade_smithing_template" -> "netherite_upgrade"
            path.endsWith("_armor_trim_smithing_template") -> "armor_trim"
            else -> null
        }
    }

    fun enchanted(session: PlaySession, stack: ItemStack) = stack.enchanting.enchantments.isNotEmpty() || (component(session, stack, ENCHANTMENTS) as? Map<*, *>)?.isNotEmpty() == true || (component(session, stack, STORED_ENCHANTMENTS) as? Map<*, *>)?.isNotEmpty() == true

    fun banner(stack: ItemStack) = stack.item.identifier.path.endsWith("_banner")

    /** Every item except shulker boxes; the spec names the test, not the items. */
    fun fitsInsideContainer(stack: ItemStack) = !stack.item.identifier.path.endsWith("shulker_box")

    /** The same armour lock item use applies: any `prevent_armor_change` enchantment effect, Curse of Binding without synced enchantment data. */
    fun preventsArmorChange(session: PlaySession, stack: ItemStack) = PerItemPredictions.preventsArmorChange(stack, session.registries)

    fun bundle(session: PlaySession, stack: ItemStack?) = stack != null && has(session, stack, BUNDLE_CONTENTS)

    @Suppress("UNCHECKED_CAST")
    fun bundleContents(session: PlaySession, stack: ItemStack): List<ItemStack> = when (val value = component(session, stack, BUNDLE_CONTENTS)) {
        is List<*> -> value.mapNotNull { entry ->
            when (entry) {
                is ItemStackTemplate -> session.registries.item.getOrNull(entry.item)?.let { ItemStackUtil.of(it, entry.count, session, entry.components) }
                is ItemStack -> entry
                else -> null
            }
        }

        else -> emptyList()
    }

    /** The bundle with [contents] in the component's wire form, item stack templates, so the changed slot hashes. */
    fun withBundleContents(session: PlaySession, stack: ItemStack, contents: List<ItemStack>): ItemStack {
        val templates = contents.map { ItemStackTemplate(session.registries.item.getId(it.item), it.count, it.components) }
        return stack.copy(components = with(session, stack.item, stack.components, BUNDLE_CONTENTS, templates))
    }

    /** Bundle weight as an exact fraction; null when the arithmetic overflows. */
    fun bundleWeight(session: PlaySession, contents: List<ItemStack>): Fraction? {
        var weight = Fraction.ZERO
        for (stack in contents) {
            val unit = unitWeight(session, stack) ?: return null
            weight = weight.plus(unit.times(stack.count) ?: return null) ?: return null
        }
        return weight
    }

    fun unitWeight(session: PlaySession, stack: ItemStack): Fraction? {
        if (bundle(session, stack)) return bundleWeight(session, bundleContents(session, stack))?.plus(Fraction(1, 16))
        if (!(component(session, stack, BEES) as? List<*>).isNullOrEmpty()) return Fraction.ONE
        return Fraction(1, maxStackSize(stack).toLong())
    }

    /** How many items of [stack] fit into a bundle holding [contents]. */
    fun bundleSpace(session: PlaySession, contents: List<ItemStack>, stack: ItemStack): Int {
        if (!fitsInsideContainer(stack)) return 0
        val weight = bundleWeight(session, contents) ?: return 0
        val unit = unitWeight(session, stack) ?: return 0
        val free = Fraction.ONE.minus(weight) ?: return 0
        if (free.numerator <= 0) return 0
        return minOf(stack.count.toLong(), (free.numerator * unit.denominator) / (free.denominator * unit.numerator)).toInt()
    }

    fun inserted(session: PlaySession, contents: List<ItemStack>, stack: ItemStack): List<ItemStack> {
        val existing = contents.indexOfFirst { same(it, stack) }
        if (existing < 0) return listOf(stack) + contents
        val merged = contents[existing].with(count = contents[existing].count + stack.count)!!
        return listOf(merged) + contents.filterIndexed { index, _ -> index != existing }
    }

    data class Fraction(val numerator: Long, val denominator: Long) : Comparable<Fraction> {
        init {
            require(denominator > 0)
        }

        fun plus(other: Fraction): Fraction? = runCatching { of(Math.addExact(Math.multiplyExact(numerator, other.denominator), Math.multiplyExact(other.numerator, denominator)), Math.multiplyExact(denominator, other.denominator)) }.getOrNull()
        fun minus(other: Fraction): Fraction? = plus(Fraction(-other.numerator, other.denominator))
        fun times(count: Int): Fraction? = runCatching { of(Math.multiplyExact(numerator, count.toLong()), denominator) }.getOrNull()
        override fun compareTo(other: Fraction) = (numerator * other.denominator).compareTo(other.numerator * denominator)
        fun toFloat() = numerator.toFloat() / denominator

        companion object {
            val ZERO = Fraction(0, 1)
            val ONE = Fraction(1, 1)

            fun of(numerator: Long, denominator: Long): Fraction {
                val gcd = gcd(Math.abs(numerator), denominator).coerceAtLeast(1)
                return Fraction(numerator / gcd, denominator / gcd)
            }

            private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
        }
    }
}
