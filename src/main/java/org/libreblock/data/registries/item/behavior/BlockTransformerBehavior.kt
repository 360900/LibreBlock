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

package org.libreblock.data.registries.item.behavior

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import java.util.Random

/** `minecraft:block_transformer` block use: item/client-behavior statement 29.7 with data/synced-registries 5.17 and item/use-gaps statements 8 to 10. */
object BlockTransformerBehavior {
    val COMPONENT = minecraft("block_transformer")
    private val REGISTRY = minecraft("block_transformer")
    private val PROVIDERS = minecraft("worldgen/block_state_provider")
    private val PARTICLES = mapOf("wax_on" to 3003, "wax_off" to 3004, "scrape" to 3005)
    private const val MAX_DEPTH = 64

    /** A matching transform record: its sound holder, particle level event, whether it is a copper chest transform and whether it consumes. */
    data class Transform(val sound: Any?, val levelEvent: Int?, val copperChest: Boolean, val consume: Boolean)

    /** The transform records the stack's `minecraft:block_transformer` names, or null without the component. */
    fun records(stack: ItemStack, registries: Registries): List<Map<*, *>>? {
        val holder = InteractionComponents[stack, COMPONENT, registries] ?: return null
        val name = when (holder) {
            is Number -> registries.synced[REGISTRY]?.getOrNull(holder.toInt())?.first
            else -> ResourceLocation.of(holder.toString().removePrefix("#"))
        }
        return (registries.syncedData[REGISTRY]?.get(name) as? List<*>)?.filterIsInstance<Map<*, *>>() ?: emptyList()
    }

    /**
     * The first record that allows [face] and whose block state provider yields a state at the clicked block, or null.
     * [predicate] tests a block predicate at the clicked block ([BlockPredicates.test]) and answers null for one it cannot evaluate, which stops the search.
     */
    fun match(records: List<Map<*, *>>, face: Directions, registries: Registries, tags: TagManager? = null, random: Random? = null, predicate: (Map<*, *>) -> Boolean?): Transform? {
        for (record in records) {
            val disallowed = (record["disallowed_faces"] as? List<*>)?.map { it.toString().lowercase() } ?: emptyList()
            if (face.name.lowercase() in disallowed) continue
            if (yields(record["block_state_provider"], registries, tags, random, predicate, 0) ?: return null) return record.transform()
        }
        return null
    }

    private fun Map<*, *>.transform() = Transform(
        sound = this["sound"],
        levelEvent = PARTICLES[this["particle"]?.toString()?.removePrefix("minecraft:")],
        copperChest = this["transform_type"]?.toString()?.removePrefix("minecraft:") == "copper_chest",
        consume = this["consume_on_use"].flag() ?: true,
    )

    private fun Any?.flag() = when (this) {
        is Boolean -> this
        is Number -> toInt() != 0
        else -> null
    }

    /** Whether the provider yields a non-null state; null when it is unsupported. */
    private fun yields(holder: Any?, registries: Registries, tags: TagManager?, random: Random?, predicate: (Map<*, *>) -> Boolean?, depth: Int): Boolean? {
        if (depth > MAX_DEPTH) return null
        val provider = when (holder) {
            is Map<*, *> -> holder
            is Codecs.IdOr<*> -> holder.value as? Map<*, *> ?: registries.synced[PROVIDERS]?.getOrNull(holder.id)?.let { registries.syncedData[PROVIDERS]?.get(it.first) as? Map<*, *> }
            null -> return null
            else -> registries.syncedData[PROVIDERS]?.get(ResourceLocation.of(holder.toString())) as? Map<*, *>
        } ?: return null
        val type = provider["type"]?.toString() ?: return provider["id"] != null
        fun nested(key: String) = yields(provider[key], registries, tags, random, predicate, depth + 1)
        return when (type.removePrefix("minecraft:")) {
            "simple", "noise", "noise_threshold", "dual_noise" -> true
            "weighted" -> {
                val entries = provider["entries"] as? List<*> ?: return null
                var total = 0
                for (entry in entries) total += ((entry as? Map<*, *>)?.get("weight") as? Number)?.toInt() ?: return null
                if (entries.isEmpty() || total <= 0) return false
                random?.nextInt(total)
                true
            }

            "copy_properties" -> nested("source")
            "randomized_int" -> {
                val source = nested("source") ?: return null
                if (!source) return false
                sampleInt(provider["values"], random)
                true
            }

            "rotated" -> {
                val source = nested("state") ?: return null
                if (source && provider["direction"] == null) random?.nextInt(4)
                source
            }

            "random_block" -> {
                val blocks = provider["blocks"]
                val count = when (blocks) {
                    is List<*> -> blocks.size
                    is String -> if (blocks.startsWith("#")) tags?.get(MinecraftTagTypes.BLOCK)?.get(ResourceLocation.of(blocks.substring(1)))?.values?.size ?: 0 else 1
                    else -> return null
                }
                if (count == 0) return false
                random?.nextInt(count)
                true
            }

            "rule_based" -> {
                for (rule in provider["rules"] as? List<*> ?: return null) {
                    rule as? Map<*, *> ?: return null
                    val condition = rule["if_true"] as? Map<*, *> ?: return null
                    if (!(predicate(condition) ?: return null)) continue
                    if (yields(rule["then"], registries, tags, random, predicate, depth + 1) ?: return null) return true
                }
                if (provider["fallback"] == null) false else nested("fallback")
            }

            else -> null
        }
    }

    private fun nextIntInclusive(random: Random?, min: Int, max: Int): Int {
        if (min >= max) return min
        val draw = random?.nextInt(max - min + 1) ?: 0
        return min + draw
    }

    private fun sampleInt(value: Any?, random: Random?): Int {
        if (value is Number) return value.toInt()
        val map = value as? Map<*, *> ?: return 0
        fun int(key: String, fallback: Int) = (map[key] as? Number)?.toInt() ?: fallback
        return when (map["type"]?.toString()?.removePrefix("minecraft:")) {
            null -> int("value", 0)
            "constant" -> int("value", 0)
            "uniform" -> {
                val min = int("min_inclusive", 0)
                val max = int("max_inclusive", min)
                nextIntInclusive(random, min, max)
            }

            "biased_to_bottom" -> {
                val min = int("min_inclusive", 0)
                val max = int("max_inclusive", min)
                val inner = nextIntInclusive(random, min, max)
                nextIntInclusive(random, min, inner)
            }

            "biased_to_top" -> {
                val min = int("min_inclusive", 0)
                val max = int("max_inclusive", min)
                val inner = nextIntInclusive(random, min, max)
                nextIntInclusive(random, inner, max)
            }

            "clamped" -> {
                val min = int("min_inclusive", Int.MIN_VALUE)
                val max = int("max_inclusive", Int.MAX_VALUE)
                sampleInt(map["source"], random).coerceIn(min, max)
            }

            "weighted_list" -> {
                val entries = ((map["distribution"] ?: map["entries"]) as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: return 0
                var total = 0
                for (entry in entries) total += (entry["weight"] as? Number)?.toInt() ?: 0
                if (entries.isEmpty() || total <= 0) return 0
                var draw = random?.nextInt(total) ?: 0
                for (entry in entries) {
                    val weight = (entry["weight"] as? Number)?.toInt() ?: 0
                    if (draw < weight) return sampleInt(entry["data"], random)
                    draw -= weight
                }
                return 0
            }

            else -> 0
        }
    }

    /** The other half of a double copper chest (block/shapes: the double shape reaches toward clockwise of `facing` for left, counter-clockwise for right). */
    fun connectedChest(position: BlockPosition, state: BlockState): BlockPosition? {
        val facing = state.properties.entries.firstOrNull { it.key.name == "facing" }?.value as? Directions ?: return null
        return when (state.properties.values.firstOrNull { it is ChestTypes }) {
            ChestTypes.LEFT -> position + clockwise(facing)
            ChestTypes.RIGHT -> position + clockwise(facing).inverted
            else -> null
        }
    }

    private fun clockwise(direction: Directions) = when (direction) {
        Directions.NORTH -> Directions.EAST
        Directions.EAST -> Directions.SOUTH
        Directions.SOUTH -> Directions.WEST
        Directions.WEST -> Directions.NORTH
        else -> direction
    }
}
