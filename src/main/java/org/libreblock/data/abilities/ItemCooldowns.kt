/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.abilities

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.input.interaction.InteractionComponents

/** Item cooldown groups on the player's tick clock (combat/interaction statement 65). */
class ItemCooldowns {
    private val groups: MutableMap<ResourceLocation, Pair<Int, Int>> = HashMap()
    var now = 0
        private set

    fun group(stack: ItemStack): ResourceLocation {
        val group = InteractionComponents.map(stack, InteractionComponents.USE_COOLDOWN)?.get("cooldown_group")
        return group?.let { ResourceLocation.of(it.toString()) } ?: stack.item.identifier
    }

    fun fraction(stack: ItemStack?, partial: Float = 0.0f): Float = synchronized(this) {
        if (stack == null) return 0.0f
        val (start, end) = groups[group(stack)] ?: return 0.0f
        return ((end - (now + partial)) / (end - start).toFloat()).coerceIn(0.0f, 1.0f)
    }

    operator fun contains(stack: ItemStack?) = fraction(stack) > 0.0f

    operator fun set(group: ResourceLocation, ticks: Int) = synchronized(this) {
        if (ticks == 0) groups -= group else groups[group] = Pair(now, now + ticks)
    }

    /** Adds the stack's `minecraft:use_cooldown`, if any. */
    fun apply(stack: ItemStack) {
        val cooldown = InteractionComponents.map(stack, InteractionComponents.USE_COOLDOWN) ?: return
        val ticks = ((cooldown["seconds"] as Float) * 20.0f).toInt()
        if (ticks > 0) this[group(stack)] = ticks
    }

    fun tick() = synchronized(this) {
        now++
        groups.entries.removeIf { it.value.second <= now }
    }

    fun clear() = synchronized(this) {
        groups.clear()
    }
}
