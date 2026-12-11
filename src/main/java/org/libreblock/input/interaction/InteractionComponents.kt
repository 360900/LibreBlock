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

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.food.FoodItem
import org.libreblock.data.registries.item.items.potion.DrinkingPotionItem
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.MinecraftTagTypes

/** Item components of combat/interaction, with the vanilla defaults the client does not receive (Constants and formulas). */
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

    private val EAT = Codecs.IdOr(-1, mapOf("sound_name" to "minecraft:entity.generic.eat", "fixed_range" to null))
    private val DRINK = Codecs.IdOr(-1, mapOf("sound_name" to "minecraft:entity.generic.drink", "fixed_range" to null))
    private val TIERS = mapOf("wooden" to 2.0f, "stone" to 4.0f, "copper" to 5.0f, "iron" to 6.0f, "diamond" to 8.0f, "golden" to 12.0f, "netherite" to 9.0f)
    private val SPEARS = mapOf("wooden" to 0.65f, "stone" to 0.75f, "copper" to 0.85f, "iron" to 0.95f, "golden" to 0.95f, "diamond" to 1.05f, "netherite" to 1.15f)
    private val KINDS = mapOf("pickaxe" to "pickaxe", "axe" to "axe", "shovel" to "shovel", "hoe" to "hoe")

    private fun rule(tag: String, speed: Float?, correct: Boolean?) = linkedMapOf("blocks" to Codecs.IdSet(tag, null), "speed" to speed, "correct_for_drops" to correct)
    private fun rule(block: ResourceLocation, speed: Float?, correct: Boolean?) = linkedMapOf("blocks" to block, "speed" to speed, "correct_for_drops" to correct)
    private fun tool(rules: List<Map<String, Any?>>, creative: Boolean = true) = linkedMapOf("rules" to rules, "default_mining_speed" to 1.0f, "damage_per_block" to 1, "can_destroy_blocks_in_creative" to creative)

    private val DEFAULTS: Map<ResourceLocation, Map<ResourceLocation, Any?>> = buildMap {
        for ((tier, speed) in TIERS) {
            val incorrect = "minecraft:incorrect_for_${if (tier == "golden") "gold" else tier}_tool"
            for ((kind, tag) in KINDS) {
                put(minecraft("${tier}_$kind"), mapOf(TOOL to tool(listOf(rule(incorrect, null, false), rule("minecraft:mineable/$tag", speed, true)))))
            }
            put(minecraft("${tier}_sword"), mapOf(TOOL to tool(listOf(rule(minecraft("cobweb"), 15.0f, true), rule("minecraft:sword_instantly_mines", Float.MAX_VALUE, null), rule("minecraft:sword_efficient", 1.5f, null)), false)))
        }
        for ((tier, duration) in SPEARS) {
            put(minecraft("${tier}_spear"), mapOf(
                ATTACK_RANGE to linkedMapOf("min_reach" to 2.0f, "max_reach" to 4.5f, "min_creative_reach" to 2.0f, "max_creative_reach" to 6.5f, "hitbox_margin" to 0.125f, "mob_factor" to 0.5f),
                MINIMUM_ATTACK_CHARGE to 1.0f,
                ATTACK_ANIMATION to linkedMapOf("type" to 2, "duration" to (duration * 20.0f).toInt()),
                PIERCING_WEAPON to linkedMapOf("deals_knockback" to true, "dismounts" to false, "sound" to null, "hit_sound" to null),
                KINETIC_WEAPON to linkedMapOf("sound" to null, "hit_sound" to null),
            ))
        }
        put(minecraft("shears"), mapOf(TOOL to tool(listOf(rule(minecraft("cobweb"), 15.0f, true), rule("minecraft:shears_extreme_breaking_speed", 15.0f, null), rule("minecraft:shears_major_breaking_speed", 5.0f, null), rule("minecraft:shears_minor_breaking_speed", 2.0f, null)))))
        put(minecraft("trident"), mapOf(TOOL to tool(emptyList(), false)))
        put(minecraft("mace"), mapOf(TOOL to tool(emptyList(), false)))
    }

    operator fun get(stack: ItemStack?, type: ResourceLocation): Any? {
        if (stack == null) return null
        stack.components.added[type]?.let { return it }
        if (type in stack.components.removed || type in stack.components.added) return null
        DEFAULTS[stack.item.identifier]?.let { if (type in it) return it[type] }
        if (type == CONSUMABLE) return consumable(stack)
        return null
    }

    private fun consumable(stack: ItemStack): Map<String, Any?>? = when (stack.item) {
        is FoodItem -> linkedMapOf("consume_seconds" to 1.6f, "animation" to 1, "sound" to EAT, "has_consume_particles" to true)
        is DrinkingPotionItem -> linkedMapOf("consume_seconds" to 1.6f, "animation" to 2, "sound" to DRINK, "has_consume_particles" to false)
        else -> null
    }

    @Suppress("UNCHECKED_CAST")
    fun map(stack: ItemStack?, type: ResourceLocation) = this[stack, type] as Map<String, Any?>?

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
        val tool = map(stack, TOOL) ?: return Pair(1.0f, false)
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
        val predicates = this[stack, type] as List<Map<String, Any?>>? ?: return false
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
