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

package org.libreblock.data.container.stack

import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemBarCalculator
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.items.Item
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** The strict checks of a stack built from a template: dialog items and advancement icons. */
object StackValidation {
    private val MAX_STACK_SIZE = minecraft("max_stack_size")

    /** The stack, or null with one warning when a check fails. */
    fun build(item: Item, count: Int, components: ItemComponents, session: PlaySession): ItemStack? {
        val error = try {
            val stack = ItemStackUtil.of(item, count, session, components) ?: return null
            error(stack, session) ?: return stack
        } catch (error: Exception) {
            error.toString()
        }
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Invalid item stack ${item.identifier}: $error" }
        return null
    }

    fun build(template: ItemStackTemplate, session: PlaySession): ItemStack? =
        session.registries.item.getOrNull(template.item)?.let { build(it, template.count, template.components, session) }

    /** The first failed check of [stack], null when it is valid; contents are checked one level deep. */
    fun error(stack: ItemStack, session: PlaySession): String? {
        val maxDamage = ItemData.maxDamage(stack)
        val maxStackSize = maxStackSize(stack)
        if (maxDamage != null && maxStackSize > 1) return "both damageable and stackable"
        if (overstacked(stack, "minecraft:container", session)) return "container item above its maximum stack size"
        if (overstacked(stack, "minecraft:bundle_contents", session)) return "bundle item above its maximum stack size"
        if (ItemBarCalculator.bundleWeightOrNull(stack) { id -> (id as? Int)?.let { session.registries.item.getOrNull(it) } } == null) return "bundle weight overflow"
        if (overstacked(stack, "minecraft:charged_projectiles", session)) return "charged projectile above its maximum stack size"
        if (stack.count > maxStackSize) return "count ${stack.count} above the maximum stack size $maxStackSize"
        if (maxDamage != null && ItemData.isDamageable(stack) && (ItemData.damage(stack) ?: 0) >= maxDamage) return "broken item"
        return null
    }

    private fun maxStackSize(stack: ItemStack) = if (MAX_STACK_SIZE in stack.components.removed) 1 else ItemData.maxStackSize(stack)

    private fun overstacked(stack: ItemStack, type: String, session: PlaySession) = ItemData.templates(stack, type).any {
        val entry = when (it) {
            is ItemStack -> it
            is ItemStackTemplate -> session.registries.item.getOrNull(it.item)?.let { item -> ItemStack(item, it.count, components = it.components) }
            else -> null
        }
        entry != null && entry.count > maxStackSize(entry)
    }
}
