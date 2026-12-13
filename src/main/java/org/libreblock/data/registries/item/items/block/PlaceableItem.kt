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

package org.libreblock.data.registries.item.items.block

import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BeehiveBlockEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.shapes.collision.context.PlacementCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.handler.ItemInteractBlockHandler
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.sound.BlockSoundSet
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.protocol.network.session.play.PlaySession

/** Block item placement (combat/interaction, Placing blocks). */
interface PlaceableItem : ItemInteractBlockHandler {

    fun canPlace(session: PlaySession, target: BlockTarget, stack: ItemStack): Boolean = true
    fun getPlacementState(session: PlaySession, target: BlockTarget, stack: ItemStack): BlockState?

    /** The placement context of [target] (block/placement-state 1). */
    fun context(player: LocalPlayerEntity, target: BlockTarget, stack: ItemStack): BlockPlacement.Context? {
        val default = getPlacementState(player.session, target, stack) ?: return null
        val rotation = player.physics.rotation
        val operator = player.abilities.infiniteMaterials && player.permissionLevel >= GAMEMASTER
        return BlockPlacement.context(BlockPlacement.WorldLevel(player.session.world), target.blockPosition, target.direction, target.position, target.inside, default.block, stack, rotation.yaw, rotation.pitch, player.isSneaking, operator)
    }

    /** Block item placement in the order of block/placement-state 12. */
    fun place(player: LocalPlayerEntity, target: BlockTarget, hand: Hands, stack: ItemStack): InteractionResults {
        val session = player.session
        val world = session.world
        val level = BlockPlacement.WorldLevel(world)
        var context = context(player, target, stack) ?: return InteractionResults.FAILED
        if (!BlockPlacement.featureEnabled(context.item, session.features)) return InteractionResults.FAILED
        if (!BlockPlacement.canPlace(level, context)) return InteractionResults.FAILED
        if (!canPlace(session, target, stack)) return InteractionResults.FAILED
        if (stack.item.identifier == SCAFFOLDING) context = BlockPlacement.scaffold(level, context) ?: return InteractionResults.FAILED
        val default = getPlacementState(session, target, stack) ?: return InteractionResults.FAILED
        val state = BlockPlacement.state(level, context, default) ?: return InteractionResults.FAILED
        if (!BlockPlacement.survives(level, context, state)) return InteractionResults.FAILED
        val position = context.position
        if (obstructed(player, state, position, stack)) return InteractionResults.FAILED
        BlockPlacement.preWrite(level, context, state)?.let { (above, written) -> world.setBlock(above, written, updateNeighbors = false) }
        if (!session.predictions.set(position, state)) return InteractionResults.FAILED

        var placed = world[position]
        if (placed != null && placed.block == state.block) {
            val properties = blockState(placed, stack)
            if (properties != placed && session.predictions.set(position, properties)) placed = properties
            for ((at, written) in BlockPlacement.reactions(level, context, placed)) world.setBlock(at, written)
            (ItemData[stack, "minecraft:bees"] as? List<*>)?.let { bees -> (world.getBlockEntity(position) as? BeehiveBlockEntity)?.occupy(bees) }
        }
        placed?.let { BlockSoundSet.of(session.registries, it).place() }?.let { world.audio?.play(it.sound, position, it.volume, it.pitch) }
        if (!player.abilities.instantBreak) {
            player.items.inventory[hand] = stack.with(count = stack.count - 1)
        }
        return InteractionResults.SUCCESS
    }

    private fun obstructed(player: LocalPlayerEntity, state: BlockState, position: BlockPosition, stack: ItemStack): Boolean {
        val block = state.block as? CollidableBlock ?: return false
        val aabb = player.physics.aabb ?: return false
        val shape = block.getCollisionShape(player.session, PlacementCollisionContext(aabb, player.isSneaking, stack.item.identifier), position, state) ?: return false
        val boxes = when (shape) {
            is AABB -> listOf(shape)
            is AABBList -> shape.toList()
            else -> return false
        }.map { it + position }
        val entities = player.session.world.entities
        entities.lock.acquire()
        try {
            for (entity in entities) {
                if (!blocksBuilding(entity)) continue
                val box = entity.physics.aabb ?: continue
                if (boxes.any { it.intersects(box) }) return true
            }
        } finally {
            entities.lock.release()
        }
        return false
    }

    /** The stack's `minecraft:block_state` properties applied to [state] (block/client-prediction 22.3). */
    @Suppress("UNCHECKED_CAST")
    private fun blockState(state: BlockState, stack: ItemStack): BlockState {
        val entries = InteractionComponents[stack, InteractionComponents.BLOCK_STATE] as List<Map<String, Any?>>? ?: return state
        val properties: Map<BlockProperty<*>, Any> = entries.mapNotNull { entry ->
            val property = state.properties.keys.firstOrNull { it.name == entry["name"] } ?: return@mapNotNull null
            runCatching { property to property.parse(entry["value"]!!)!! }.getOrNull()
        }.toMap()
        return runCatching { state.withProperties(properties) }.getOrDefault(state)
    }

    override fun interactBlock(player: LocalPlayerEntity, target: BlockTarget, hand: Hands, stack: ItemStack): InteractionResults {
        return place(player, target, hand, stack)
    }

    companion object {
        private const val GAMEMASTER = 2
        private val SCAFFOLDING = minecraft("scaffolding")
        private val BLOCKING = setOf("falling_block", "tnt", "end_crystal").map { minecraft(it) }.toSet()

        fun blocksBuilding(entity: Entity): Boolean {
            if (entity is ArmorStand) return !entity.isMarker
            if (entity is PlayerEntity) return entity.gamemode != Gamemodes.SPECTATOR
            if (entity is LivingEntity) return true
            val identifier = entity.type.identifier
            return identifier in BLOCKING || identifier.path.endsWith("boat") || identifier.path.endsWith("raft") || identifier.path.endsWith("minecart")
        }
    }
}
