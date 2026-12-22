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
package org.libreblock.protocol.packets.s2c.play

import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.GlobalPosition
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.data.registries.statistics.StatisticsCounter
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readSpawnInfo
import org.libreblock.recipes.book.ClientRecipeBook
import org.libreblock.util.MonotonicClock
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class InitializeS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int
    val isHardcore: Boolean
    val dimensionNames: Set<ResourceLocation>
    val gamemode: Gamemodes
    val world: ResourceLocation
    val dimension: DimensionProperties
    val viewDistance: Int
    val reducedDebugScreen: Boolean
    val respawnScreen: Boolean
    val limitedCrafting: Boolean
    val simulationDistance: Int
    val previousGamemode: Gamemodes?
    val isFlat: Boolean
    val lastDeathPosition: GlobalPosition?
    val portalCooldown: Int
    val seaLevel: Int
    val onlineMode: Boolean
    val enforcesSecureChat: Boolean

    init {
        entityId = buffer.readInt()
        isHardcore = buffer.readBoolean()
        dimensionNames = buffer.readSet { buffer.readResourceLocation() }
        buffer.readVarInt() // max players
        viewDistance = buffer.readVarInt()
        simulationDistance = buffer.readVarInt()
        reducedDebugScreen = buffer.readBoolean()
        respawnScreen = buffer.readBoolean()
        limitedCrafting = buffer.readBoolean()
        val spawnInfo = buffer.readSpawnInfo()
        dimension = spawnInfo.dimension
        world = spawnInfo.dimensionName
        gamemode = spawnInfo.gamemode
        previousGamemode = spawnInfo.previousGamemode
        isFlat = spawnInfo.flat
        lastDeathPosition = spawnInfo.lastDeathPosition
        portalCooldown = spawnInfo.portalCooldown
        seaLevel = spawnInfo.seaLevel
        onlineMode = buffer.readBoolean()
        enforcesSecureChat = buffer.readBoolean()
    }

    override fun handle(session: PlaySession) {
        if (session.connection is NetworkConnection && session.version >= ProtocolVersions.V_26_4) SyncedRegistryCollector.checkLogin(session.registries)
        session.load.start(WorldLoadReasons.OTHER)
        val uuid = session.world.entities.getUUID(session.player)
        session.player.login()
        session.knownDimensions = dimensionNames.toList()
        session.util.chunkReceiver.reset()
        session.util.resetWorld()
        session.world.maps.clearRecords()
        session.player.totemActivation.reset()
        session.advancements.reset()
        session.scoreboard.clear()
        session.tabList.clear()
        session.player.forgetListEntry()
        session.player.statistics = StatisticsCounter()
        session.world.view.serverViewDistance = viewDistance
        session.world.view.serverSimulationDistance = simulationDistance
        session.world.chunks.setRadius(viewDistance)
        session.util.prepareSpawn()
        val playerEntity = session.player
        playerEntity.forceRotate(EntityRotation(-180.0f, 0.0f))
        playerEntity.healthReceived = false
        playerEntity.reducedDebugInfo = reducedDebugScreen
        playerEntity.showDeathScreen = respawnScreen
        playerEntity.distortion.reset()
        playerEntity.limitedCrafting = limitedCrafting
        playerEntity.lastDeathLocation = lastDeathPosition
        playerEntity.portalCooldown = portalCooldown
        playerEntity.recipeBook = ClientRecipeBook()
        playerEntity.localGamemode = Gamemodes.SURVIVAL
        playerEntity.abilities = Gamemodes.SURVIVAL.rewrite(Abilities())
        playerEntity.localGamemode = gamemode
        playerEntity.previousGamemode = previousGamemode
        playerEntity.abilities = gamemode.rewrite(playerEntity.abilities)

        session.world.hardcore = isHardcore
        session.world.difficulty = null
        QuickPlayLog.login({ session.player.localGamemode })

        session.world.dimension = dimension
        session.world.name = world
        session.world.flat = isFlat
        session.world.seaLevel = seaLevel
        session.world.create()

        session.world.entities.clear(session, local = true)
        session.world.entities.add(entityId, uuid, playerEntity)
        playerEntity.id = entityId
        playerEntity.permissionLevel = 0
        session.camera.interactions.breaking.reset()
        session.camera.interactions.hotbar.reset()
        session.world.border.reset()
        playerEntity.physics().moveToFreeStandingY()

        session.onlineMode = onlineMode
        session.secureChat.login(onlineMode, enforcesSecureChat)
        session.telemetry.onPlayerInfo(gamemode, isHardcore, MonotonicClock.millis)

        session.state = PlaySessionStates.SPAWNING
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Initialize (entityId=$entityId, gamemode=$gamemode, dimension=$dimension, hardcore=$isHardcore, viewDistance=$viewDistance, onlineMode=$onlineMode, enforcesSecureChat=$enforcesSecureChat)" }
    }
}
