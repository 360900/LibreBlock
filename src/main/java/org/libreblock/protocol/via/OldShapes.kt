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

package org.libreblock.protocol.via

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.data.Axes
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.shapes.FixedCollision
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape

/**
 * The collision of blocks older servers have another shape for; with the one of today they push the player back.
 * Measured on these servers, with armor stands falling on the blocks and items sliding against them.
 */
object OldShapes {
    private val V1_9 = ProtocolVersion.v1_9.version
    private val V1_10 = ProtocolVersion.v1_10.version
    private val V1_13 = ProtocolVersion.v1_13.version

    private val FULL = FixedCollision(Shape.FULL)
    private val ANVIL_X = FixedCollision(box(0, 0, 2, 16, 16, 14))
    private val ANVIL_Z = FixedCollision(box(2, 0, 0, 14, 16, 16))
    private val CAULDRON = bowl(5)
    private val HOPPER = bowl(10)
    private val BREWING_STAND = FixedCollision(AABBList(arrayOf(box(0, 0, 0, 16, 2, 16), box(7, 0, 7, 9, 14, 9))))
    private val FRAME_WITH_EYE = FixedCollision(AABBList(arrayOf(box(0, 0, 0, 16, 13, 16), box(5, 13, 5, 11, 16, 11))))
    private val LILY_PAD = FixedCollision(AABB(0.0, 0.0, 0.0, 1.0, 1.0 / 64.0, 1.0))

    private val SHAPES: Map<ResourceLocation, (Int, BlockState) -> FixedCollision?> = buildMap {
        for (name in arrayOf("anvil", "chipped_anvil", "damaged_anvil")) put(minecraft(name)) { protocol, state -> anvil(protocol, state) }
        put(minecraft("cauldron")) { _, _ -> CAULDRON }
        put(minecraft("water_cauldron")) { _, _ -> CAULDRON }
        put(minecraft("hopper")) { _, _ -> HOPPER }
        put(minecraft("brewing_stand")) { _, _ -> BREWING_STAND }
        put(minecraft("end_portal_frame")) { _, state -> if (state[BlockProperties.PORTAL_FRAME_EYE] == true) FRAME_WITH_EYE else null }
        put(minecraft("farmland")) { protocol, _ -> if (protocol < V1_10) FULL else null }
        put(minecraft("lily_pad")) { protocol, _ -> if (protocol < V1_9) LILY_PAD else null }
    }

    private fun anvil(protocol: Int, state: BlockState): FixedCollision = when {
        protocol < V1_9 -> FULL
        state[BlockProperties.FACING_HORIZONTAL].axis == Axes.X -> ANVIL_X
        else -> ANVIL_Z
    }

    private fun box(x1: Int, y1: Int, z1: Int, x2: Int, y2: Int, z2: Int) = AABB(x1 / 16.0, y1 / 16.0, z1 / 16.0, x2 / 16.0, y2 / 16.0, z2 / 16.0)

    /** Solid up to the [floor], with a high rim. */
    private fun bowl(floor: Int) = FixedCollision(AABBList(arrayOf(box(0, 0, 0, 16, floor, 16), box(0, 0, 0, 2, 16, 16), box(14, 0, 0, 16, 16, 16), box(0, 0, 0, 16, 16, 2), box(0, 0, 14, 16, 16, 16))))

    /** The collision of [state] that depends on nothing else, as a server speaking [protocol] has it. */
    fun fixed(protocol: Int, state: BlockState): FixedCollision {
        if (protocol >= V1_13) return state.fixedCollision
        return SHAPES[state.block.identifier]?.invoke(protocol, state) ?: state.fixedCollision
    }
}
