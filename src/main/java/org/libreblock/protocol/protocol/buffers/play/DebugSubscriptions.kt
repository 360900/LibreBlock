/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
package org.libreblock.protocol.protocol.buffers.play

import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderId
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readValueId

data class DebugSubscriptionUpdate(
    val type: Int,
    val data: DebugSubscriptionData?,
)

data class DebugSubscriptionEvent(
    val type: Int,
    val data: DebugSubscriptionData,
)

sealed interface DebugSubscriptionData {
    data object Empty : DebugSubscriptionData

    data class Bee(
        val hivePosition: BlockPosition?,
        val flowerPosition: BlockPosition?,
        val travelTicks: Int,
        val blacklistedHives: List<BlockPosition>,
    ) : DebugSubscriptionData

    data class VillagerBrain(
        val name: String,
        val profession: String,
        val xp: Int,
        val health: Float,
        val maxHealth: Float,
        val inventory: String,
        val wantsGolem: Boolean,
        val angerLevel: Int,
        val activities: List<String>,
        val behaviors: List<String>,
        val memories: List<String>,
        val gossips: List<String>,
        val pois: Set<BlockPosition>,
        val potentialPois: Set<BlockPosition>,
    ) : DebugSubscriptionData

    data class Breeze(
        val attackTarget: Int?,
        val jumpTarget: BlockPosition?,
    ) : DebugSubscriptionData

    data class GoalSelector(
        val priority: Int,
        val running: Boolean,
        val name: String,
    ) : DebugSubscriptionData

    data class GoalSelectors(val goals: List<GoalSelector>) : DebugSubscriptionData

    data class EntityPath(
        val reached: Boolean,
        val nextBlockIndex: Int,
        val blockPosition: BlockPosition,
        val nodes: List<DebugPathNode>,
        val openSet: List<DebugPathNode>,
        val closedSet: List<DebugPathNode>,
        val targetNodes: List<DebugPathNode>,
        val maxNodeDistance: Float,
        val stuckCountdown: Int,
    ) : DebugSubscriptionData

    data class EntityBlockIntersection(val id: Int) : DebugSubscriptionData

    data class BeeHive(
        val type: Int,
        val occupantCount: Int,
        val honeyLevel: Int,
        val sedated: Boolean,
    ) : DebugSubscriptionData

    data class Poi(
        val position: BlockPosition,
        val type: Int,
        val freeTicketCount: Int,
    ) : DebugSubscriptionData

    data class RedstoneWireOrientation(val id: Int) : DebugSubscriptionData

    data class Raid(val positions: List<BlockPosition>) : DebugSubscriptionData

    data class Structure(val structures: List<DebugStructureInfo>) : DebugSubscriptionData

    data class GameEventListener(val listenerRadius: Int) : DebugSubscriptionData

    data class NeighborUpdate(val position: BlockPosition) : DebugSubscriptionData

    data class GameEvent(
        val event: Int,
        val x: Double,
        val y: Double,
        val z: Double,
    ) : DebugSubscriptionData
}

data class DebugPathNode(
    val x: Int,
    val y: Int,
    val z: Int,
    val walkedDistance: Float,
    val costMalus: Float,
    val closed: Boolean,
    val type: Int,
    val f: Float,
)

data class DebugStructureInfo(
    val min: BlockPosition,
    val max: BlockPosition,
    val pieces: List<Piece>,
) {
    data class Piece(
        val min: BlockPosition,
        val max: BlockPosition,
        val isStart: Boolean,
    )
}

fun PlayInByteBuffer.readDebugSubscriptionUpdate(): DebugSubscriptionUpdate {
    val type = readVarInt()
    check(type in 1..MAX_DEBUG_SUBSCRIPTION) { "Debug subscription $type outside 1..$MAX_DEBUG_SUBSCRIPTION" }
    return DebugSubscriptionUpdate(type, readOptional { readDebugSubscriptionData(type) })
}

fun PlayInByteBuffer.readDebugSubscriptionEvent(): DebugSubscriptionEvent {
    val type = readVarInt()
    check(type in 1..MAX_DEBUG_SUBSCRIPTION) { "Debug subscription $type outside 1..$MAX_DEBUG_SUBSCRIPTION" }
    return DebugSubscriptionEvent(type, readDebugSubscriptionData(type))
}

private fun PlayInByteBuffer.readDebugSubscriptionData(type: Int): DebugSubscriptionData {
    return when (type) {
        1 -> DebugSubscriptionData.Bee(
            hivePosition = readOptional { readBlockPosition() },
            flowerPosition = readOptional { readBlockPosition() },
            travelTicks = readVarInt(),
            blacklistedHives = readArray { readBlockPosition() }.toList(),
        )

        2 -> DebugSubscriptionData.VillagerBrain(
            name = readString(),
            profession = readString(),
            xp = readInt(),
            health = readFloat(),
            maxHealth = readFloat(),
            inventory = readString(),
            wantsGolem = readBoolean(),
            angerLevel = readInt(),
            activities = readArray { readString() }.toList(),
            behaviors = readArray { readString() }.toList(),
            memories = readArray { readString() }.toList(),
            gossips = readArray { readString() }.toList(),
            pois = readSet { readBlockPosition() },
            potentialPois = readSet { readBlockPosition() },
        )

        3 -> DebugSubscriptionData.Breeze(
            attackTarget = readOptional { readVarInt() },
            jumpTarget = readOptional { readBlockPosition() },
        )

        4 -> DebugSubscriptionData.GoalSelectors(readArray {
            DebugSubscriptionData.GoalSelector(
                priority = readVarInt(),
                running = readBoolean(),
                name = readStringMax(MAX_GOAL_NAME),
            )
        }.toList())

        5 -> DebugSubscriptionData.EntityPath(
            reached = readBoolean(),
            nextBlockIndex = readInt(),
            blockPosition = readBlockPosition(),
            nodes = readArray { readDebugPathNode() }.toList(),
            openSet = readArray { readDebugPathNode() }.toList(),
            closedSet = readArray { readDebugPathNode() }.toList(),
            targetNodes = readArray { readDebugPathNode() }.toList().distinctBy { Triple(it.x, it.y, it.z) },
            maxNodeDistance = readFloat(),
            stuckCountdown = readVarInt(),
        )

        6 -> DebugSubscriptionData.EntityBlockIntersection(readVarInt().also { check(it in 0..MAX_ENTITY_BLOCK_INTERSECTION) { "Entity block intersection $it outside 0..$MAX_ENTITY_BLOCK_INTERSECTION" } })
        7 -> DebugSubscriptionData.BeeHive(
            type = session.registries.block.let { readValueId(it, it[BuiltinRegistries["block"].default!!]?.let(it::getId)) },
            occupantCount = readVarInt(),
            honeyLevel = readVarInt(),
            sedated = readBoolean(),
        )

        8 -> DebugSubscriptionData.Poi(
            position = readBlockPosition(),
            type = readHolderId(BuiltinRegistries["point_of_interest_type"].registry!!),
            freeTicketCount = readVarInt(),
        )

        9 -> DebugSubscriptionData.RedstoneWireOrientation(readVarInt().also { check(it in 0..MAX_REDSTONE_ORIENTATION) { "Redstone wire orientation $it outside 0..$MAX_REDSTONE_ORIENTATION" } })
        10 -> DebugSubscriptionData.Empty
        11 -> DebugSubscriptionData.Raid(readArray { readBlockPosition() }.toList())
        12 -> DebugSubscriptionData.Structure(readArray { readDebugStructureInfo() }.toList())
        13 -> DebugSubscriptionData.GameEventListener(readVarInt())
        14 -> DebugSubscriptionData.NeighborUpdate(readBlockPosition())
        15 -> DebugSubscriptionData.GameEvent(
            event = readHolderId(BuiltinRegistries["game_event"].registry!!),
            x = readDouble(),
            y = readDouble(),
            z = readDouble(),
        )

        else -> throw IllegalArgumentException("Unknown debug subscription type $type")
    }
}

private fun PlayInByteBuffer.readDebugPathNode(): DebugPathNode {
    val x = readInt()
    val y = readInt()
    val z = readInt()
    return DebugPathNode(
        x = x,
        y = y,
        z = z,
        walkedDistance = readFloat(),
        costMalus = readFloat(),
        closed = readBoolean(),
        type = readVarInt().also { check(it in 0..MAX_PATH_NODE_TYPE) { "Path node type $it outside 0..$MAX_PATH_NODE_TYPE" } },
        f = readFloat(),
    )
}

private fun PlayInByteBuffer.readDebugStructureInfo(): DebugStructureInfo {
    return DebugStructureInfo(
        min = readBlockPosition(),
        max = readBlockPosition(),
        pieces = readArray { DebugStructureInfo.Piece(readBlockPosition(), readBlockPosition(), readBoolean()) }.toList(),
    )
}

private const val MAX_DEBUG_SUBSCRIPTION = 15
private const val MAX_GOAL_NAME = 255
private const val MAX_REDSTONE_ORIENTATION = 47
private const val MAX_ENTITY_BLOCK_INTERSECTION = 2
private const val MAX_PATH_NODE_TYPE = 26
