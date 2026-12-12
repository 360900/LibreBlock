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

package org.libreblock.input.interaction

import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.MinecraftTagTypes

/** Item components of combat/interaction: the stack's patch over its item's defaults (spec `data/item-defaults`). */
object InteractionComponents {
    val TOOL = minecraft("tool")
    val ATTACK_RANGE = minecraft("attack_range")
    val MINIMUM_ATTACK_CHARGE = minecraft("minimum_attack_charge")
    val PIERCING_WEAPON = minecraft("piercing_weapon")
    val KINETIC_WEAPON = minecraft("kinetic_weapon")
    val ATTACK_ANIMATION = minecraft("attack_animation")
    val INTERACT_ANIMATION = minecraft("interact_animation")
    val CONSUMABLE = minecraft("consumable")
    val USE_COOLDOWN = minecraft("use_cooldown")
    val USE_REMAINDER = minecraft("use_remainder")
    val BLOCK_STATE = minecraft("block_state")
    val BLOCKS_ATTACKS = minecraft("blocks_attacks")
    val CAN_BREAK = minecraft("can_break")
    val CAN_PLACE_ON = minecraft("can_place_on")

    /** What an item without registry defaults takes from the table by its id. */
    private val TABLE = setOf(TOOL, ATTACK_RANGE, MINIMUM_ATTACK_CHARGE, PIERCING_WEAPON, KINETIC_WEAPON, ATTACK_ANIMATION, CONSUMABLE)

    /** [type] of [stack], its default bound against [registries], or the built-in tables without. */
    operator fun get(stack: ItemStack?, type: ResourceLocation, registries: Registries? = null): Any? {
        if (stack == null) return null
        stack.components.added[type]?.let { return it }
        if (type in stack.components.removed || type in stack.components.added) return null
        val item = stack.item
        if (item.defaults.isNotEmpty()) return ItemDefaults.of(item, registries)[type]
        return if (type in TABLE) ItemDefaults.table(item.identifier, registries)[type] else null
    }

    @Suppress("UNCHECKED_CAST")
    fun map(stack: ItemStack?, type: ResourceLocation, registries: Registries? = null) = this[stack, type, registries] as Map<String, Any?>?

    fun has(stack: ItemStack?, type: ResourceLocation) = this[stack, type] != null

    /** Animation type (0 none, 1 whack, 2 stab) and duration; whack 6 by default. */
    fun animation(stack: ItemStack?, type: ResourceLocation): Pair<Int, Int> {
        val map = map(stack, type) ?: return Pair(1, 6)
        return Pair(map["type"] as Int, map["duration"] as Int)
    }

    fun matches(session: PlaySession, set: Any, state: BlockState): Boolean {
        if (set is ResourceLocation) return state.block.identifier == set
        set as Codecs.IdSet
        set.tag?.let { return session.tags.isIn(MinecraftTagTypes.BLOCK, ResourceLocation.of(it.removePrefix("#")), state.block) }
        val id = session.registries.block.getId(state.block)
        return set.ids?.contains(id) == true
    }

    /** The tool speed of [stack] for [state] (statement 38.2) and whether it is correct for drops (38.9). */
    @Suppress("UNCHECKED_CAST")
    fun tool(session: PlaySession, stack: ItemStack?, state: BlockState): Pair<Float, Boolean> {
        val tool = map(stack, TOOL, session.registries) ?: return Pair(1.0f, false)
        val rules = tool["rules"] as List<Map<String, Any?>>
        var speed: Float? = null
        var correct: Boolean? = null
        for (rule in rules) {
            if (speed != null && correct != null) break
            val ruleSpeed = rule["speed"] as Float?
            val ruleCorrect = rule["correct_for_drops"] as Boolean?
            if ((ruleSpeed == null || speed != null) && (ruleCorrect == null || correct != null)) continue
            if (!matches(session, rule["blocks"]!!, state)) continue
            if (speed == null && ruleSpeed != null) speed = ruleSpeed
            if (correct == null && ruleCorrect != null) correct = ruleCorrect
        }
        return Pair(speed ?: tool["default_mining_speed"] as Float, correct ?: false)
    }

    /** A `minecraft:can_break` or `minecraft:can_place_on` predicate list: blocks and exact state properties are tested. */
    @Suppress("UNCHECKED_CAST")
    fun predicate(session: PlaySession, stack: ItemStack?, type: ResourceLocation, state: BlockState?): Boolean {
        if (state == null) return false
        val predicates = this[stack, type, session.registries] as List<Map<String, Any?>>? ?: return false
        return predicates.any { predicate ->
            val blocks = predicate["blocks"] as Codecs.IdSet?
            if (blocks != null && !matches(session, blocks, state)) return@any false
            val properties = predicate["state"] as List<Map<String, Any?>>? ?: return@any true
            properties.all { property ->
                val value = state.properties.entries.firstOrNull { it.key.name == property["name"] }?.value ?: return@all false
                property["exact"] != true || value.toString().lowercase() == property["value"].toString().lowercase()
            }
        }
    }

    fun canDestroyInCreative(stack: ItemStack?) = map(stack, TOOL)?.get("can_destroy_blocks_in_creative") as Boolean? ?: true
}
