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

package org.libreblock.gui.rendering.models.item

import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.DurableItem
import org.libreblock.data.registries.item.stack.StackableItem
import org.libreblock.data.registries.registries.Registries

object ItemStackComponents {
    val AIR = minecraft("air")
    val ITEM_MODEL = minecraft("item_model")
    val DAMAGE = minecraft("damage")
    val MAX_DAMAGE = minecraft("max_damage")
    val MAX_STACK_SIZE = minecraft("max_stack_size")
    val UNBREAKABLE = minecraft("unbreakable")
    val CUSTOM_MODEL_DATA = minecraft("custom_model_data")
    val CHARGED_PROJECTILES = minecraft("charged_projectiles")
    val BUNDLE_CONTENTS = minecraft("bundle_contents")
    val TRIM = minecraft("trim")
    val BLOCK_STATE = minecraft("block_state")
    val USE_COOLDOWN = minecraft("use_cooldown")
    val LODESTONE_TRACKER = minecraft("lodestone_tracker")
    val DYED_COLOR = minecraft("dyed_color")
    val FIREWORK_EXPLOSION = minecraft("firework_explosion")
    val POTION_CONTENTS = minecraft("potion_contents")
    val ENCHANTMENT_GLINT_OVERRIDE = minecraft("enchantment_glint_override")
    val ENCHANTMENTS = minecraft("enchantments")
    val BEES = minecraft("bees")

    /** Items whose prototype sets `enchantment_glint_override` to true (rendering/item-glint-dye rule 1). */
    private val GLINT_DEFAULTS = setOf("enchanted_golden_apple", "experience_bottle", "written_book", "nether_star", "enchanted_book", "debug_stick", "end_crystal").map { minecraft(it) }.toSet()

    fun isEmpty(stack: ItemStack?): Boolean = stack == null || stack.count <= 0 || stack.item.identifier == AIR

    fun itemModel(stack: ItemStack): ResourceLocation? {
        if (isEmpty(stack)) return null
        if (ITEM_MODEL in stack.components.removed) return null
        stack.components.itemModel?.let { return ResourceLocation.of(it) }
        return stack.item.identifier
    }

    fun get(stack: ItemStack, type: ResourceLocation, registries: Registries? = null): Any? {
        if (type in stack.components.removed) return null
        if (type in stack.components.added) return stack.components.added[type]
        return defaultOf(stack, type, registries)
    }

    fun has(stack: ItemStack, type: ResourceLocation, ignoreDefault: Boolean = false, registries: Registries? = null): Boolean {
        if (ignoreDefault) return type in stack.components.added || type in stack.components.removed
        if (type in stack.components.removed) return false
        if (type in stack.components.added) return true
        return defaultOf(stack, type, registries) != null
    }

    private fun defaultOf(stack: ItemStack, type: ResourceLocation, registries: Registries?): Any? {
        val item = stack.item
        if (item.identifier == AIR) return null
        if (type == ITEM_MODEL) return item.identifier.toString()
        if (type == MAX_DAMAGE) return (item as? DurableItem)?.maxDurability
        if (type == DAMAGE) return legacyDamage(stack)
        if (type == MAX_STACK_SIZE) return (item as? StackableItem)?.maxStackSize ?: 64
        if (type == UNBREAKABLE) return if (stack.durability?.unbreakable == true) Unit else null
        if (type == ENCHANTMENT_GLINT_OVERRIDE) return if (item.identifier in GLINT_DEFAULTS) true else null
        if (type == ENCHANTMENTS) {
            if (stack.enchanting.enchantments.isNotEmpty()) return stack.enchanting.enchantments
            return emptyMap<Int, Int>()
        }
        if (registries != null) {
            val defaults = ItemDefaults.of(item, registries)
            if (type in defaults) return defaults[type]
        }
        return null
    }

    fun damage(stack: ItemStack): Int? {
        if (DAMAGE in stack.components.removed) return null
        return stack.components.damage ?: legacyDamage(stack)
    }

    private fun legacyDamage(stack: ItemStack): Int? {
        val item = stack.item as? DurableItem ?: return null
        return stack.durability?.let { item.maxDurability - it.durability } ?: 0
    }

    fun maxDamage(stack: ItemStack): Int? {
        if (MAX_DAMAGE in stack.components.removed) return null
        return stack.components.maxDamage ?: (stack.item as? DurableItem)?.maxDurability
    }

    fun unbreakable(stack: ItemStack): Boolean {
        if (UNBREAKABLE in stack.components.removed) return false
        return stack.components.unbreakable || stack.durability?.unbreakable == true
    }

    fun isDamageable(stack: ItemStack): Boolean = maxDamage(stack) != null && damage(stack) != null && !unbreakable(stack)

    fun maxStackSize(stack: ItemStack): Int {
        if (MAX_STACK_SIZE in stack.components.removed) return 1
        return stack.components.maxStackSize ?: (stack.item as? StackableItem)?.maxStackSize ?: 64
    }
}
