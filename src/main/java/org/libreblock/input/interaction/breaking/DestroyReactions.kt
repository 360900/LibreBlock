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

package org.libreblock.input.interaction.breaking

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival.facing
import org.libreblock.data.registries.blocks.survival.BlockSurvival.value
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes

/** The pre-destroy and post-destroy reactions of a client-predicted break, see spec `block/destroy-overrides`. */
object DestroyReactions {
    const val BREAK_EVENT = 2001
    private val WATER = minecraft("water")
    private val LAVA = minecraft("lava")
    private val ENCHANTMENT = minecraft("enchantment")
    private val BREAKS_POTS = minecraft("breaks_decorated_pots")
    private val PREVENTS_SHATTERING = minecraft("prevents_decorated_pot_shattering")
    private val PISTONS = setOf(minecraft("piston"), minecraft("sticky_piston"))

    /** Statement 2: [state] at [position] replaced by the fluid there, with both reactions; whether the replacement changed the block. */
    fun destroy(session: PlaySession, position: BlockPosition, state: BlockState, stack: ItemStack?): Boolean {
        before(session, position, state, stack)
        if (!session.world.setBlock(position, fluid(session, session.world[position]))) return false
        after(session, position, state)
        return true
    }

    /** Statements 4 to 14. */
    fun before(session: PlaySession, position: BlockPosition, state: BlockState, stack: ItemStack?) {
        val path = state.block.identifier.takeIf { it.namespace == "minecraft" }?.path
        var broken = state
        when {
            path == "decorated_pot" && cracks(session, stack) -> broken = state.with("cracked", true) ?: state
            path == "creaking_heart" || path != null && path.endsWith("shulker_box") -> session.world.getBlockEntity(position)
        }
        if (broken != state) session.world.setBlock(position, broken)
        LevelEventHandler.handle(session, BREAK_EVENT, position, session.registries.blockState.getId(broken), false)
    }

    /** Statement 15, given the state before the break. */
    fun after(session: PlaySession, position: BlockPosition, state: BlockState) {
        if (state.block.identifier != minecraft("moving_piston")) return
        val behind = position + state.facing().inverted
        val base = session.world[behind] ?: return
        if (base.block.identifier !in PISTONS || base.value("extended") != "true") return
        session.world.setBlock(behind, fluid(session, base))
    }

    /** Statement 11 and Constants: the item breaks pots and no enchantment of its `minecraft:enchantments` prevents shattering. */
    fun cracks(session: PlaySession, stack: ItemStack?): Boolean {
        if (stack == null || !session.tags.isIn(MinecraftTagTypes.ITEM, BREAKS_POTS, stack.item)) return false
        val enchantments = ItemData[stack, "minecraft:enchantments"] as? Map<*, *> ?: return true
        return enchantments.keys.none { session.tags.isIn(ENCHANTMENT, PREVENTS_SHATTERING, session.registries.enchantment[it]) }
    }

    /** The legacy block state of the fluid in [state]: null (air) when dry, else a water or lava block with its level. */
    fun fluid(session: PlaySession, state: BlockState?): BlockState? {
        val fluid = state?.stateFlags?.fluid ?: return null
        val block = when (fluid.kind) {
            FluidKind.WATER -> WATER
            FluidKind.LAVA -> LAVA
            FluidKind.NONE, FluidKind.OTHER -> return null
        }
        val level = if (fluid.source) 0 else 8 - fluid.level + if (fluid.falling) 8 else 0
        return session.registries.block[block]?.states?.default?.withProperties(BlockProperties.FLUID_LEVEL to level)
    }
}
