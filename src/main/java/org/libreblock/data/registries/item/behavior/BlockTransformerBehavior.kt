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
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.protocol.protocol.buffers.codec.Codecs

/** `minecraft:block_transformer` block use: item/client-behavior statement 29.7 with data/synced-registries 5.17. */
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
     * [predicate] tests a worldgen block predicate at the clicked block and answers null for one it cannot evaluate, which stops the search.
     */
    fun match(records: List<Map<*, *>>, face: Directions, registries: Registries, predicate: (Map<*, *>) -> Boolean? = ::predicate): Transform? {
        for (record in records) {
            val disallowed = (record["disallowed_faces"] as? List<*>)?.map { it.toString().lowercase() } ?: emptyList()
            if (face.name.lowercase() in disallowed) continue
            if (yields(record["block_state_provider"], registries, predicate, 0) ?: return null) return record.transform()
        }
        return null
    }

    /** Worldgen block predicates: data/synced-registries 5.17 names their types but defines only `minecraft:true` by its name; every other type is unknown. */
    fun predicate(condition: Map<*, *>): Boolean? = if (condition["type"]?.toString()?.removePrefix("minecraft:") == "true") true else null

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

    /** Whether the provider yields a non-null state (data/synced-registries 5.17); null when that depends on something unspecified. */
    private fun yields(holder: Any?, registries: Registries, predicate: (Map<*, *>) -> Boolean?, depth: Int): Boolean? {
        if (depth > MAX_DEPTH) return null
        val provider = when (holder) {
            is Map<*, *> -> holder
            is Codecs.IdOr<*> -> holder.value as? Map<*, *> ?: registries.synced[PROVIDERS]?.getOrNull(holder.id)?.let { registries.syncedData[PROVIDERS]?.get(it.first) as? Map<*, *> }
            null -> return null
            else -> registries.syncedData[PROVIDERS]?.get(ResourceLocation.of(holder.toString())) as? Map<*, *>
        } ?: return null
        val type = provider["type"]?.toString() ?: return provider["Name"] != null
        fun nested(key: String) = yields(provider[key], registries, predicate, depth + 1)
        return when (type.removePrefix("minecraft:")) {
            "simple", "weighted", "noise", "noise_threshold", "dual_noise" -> true
            "copy_properties", "randomized_int" -> nested("source")
            "rotated" -> nested("state")
            "random_block" -> when (val blocks = provider["blocks"]) {
                is List<*> -> blocks.isNotEmpty()
                is String -> if (blocks.startsWith("#")) null else true
                else -> null
            }

            "rule_based" -> {
                for (rule in provider["rules"] as? List<*> ?: return null) {
                    rule as? Map<*, *> ?: return null
                    val condition = rule["if_true"] as? Map<*, *> ?: return null
                    if (!(predicate(condition) ?: return null)) continue
                    if (yields(rule["then"], registries, predicate, depth + 1) ?: return null) return true
                }
                if (provider["fallback"] == null) false else nested("fallback")
            }

            else -> null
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
