/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.GlobalPosition
import org.libreblock.data.entities.data.types.GlobalPositionEntityDataType
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class InitializeS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int
    val isHardcore: Boolean
    var gamemode: Gamemodes = unsafeNull()
        private set
    var world: ResourceLocation? = null
        private set
    var dimension: DimensionProperties? = null
        private set
    var dimensionName: ResourceLocation? = null
        private set
    var difficulty: Difficulties = Difficulties.NORMAL
        private set
    var viewDistance = 0
        private set
    var reducedDebugScreen = false
        private set
    var respawnScreen = true
        private set
    var hashedSeed: Long = 0L
        private set
    var simulationDistance: Int = -1
        private set
    var registries: JsonObject? = null
        private set
    var lastDeathPosition: GlobalPosition? = null
        private set
    var portalCooldown = 0
        private set

    init {
        entityId = buffer.readInt()

        isHardcore = buffer.readBoolean()

        buffer.readArray { buffer.readResourceLocation() } // list of worlds
        buffer.readVarInt() // max players
        viewDistance = buffer.readVarInt()
        simulationDistance = buffer.readVarInt()
        reducedDebugScreen = buffer.readBoolean()
        respawnScreen = buffer.readBoolean()
        buffer.readBoolean() // limited crafting
        dimensionName = buffer.readResourceLocation()
        world = buffer.readResourceLocation()
        hashedSeed = buffer.readLong()
        gamemode = Gamemodes[buffer.readUnsignedByte()]
        buffer.readByte() // previous gamemode
        buffer.readBoolean() // isDebug
        buffer.readBoolean() // isFlat
        lastDeathPosition = buffer.readOptional { GlobalPositionEntityDataType.read(buffer) }
        portalCooldown = buffer.readVarInt()
    }

    override fun handle(session: PlaySession) {
        session.util.resetWorld()
        session.util.prepareSpawn()
        val playerEntity = session.player
        val previousGamemode = playerEntity.additional.gamemode

        if (previousGamemode != gamemode) {
            playerEntity.additional.gamemode = gamemode
            playerEntity.abilities = gamemode.abilities
        }

        session.world.hardcore = isHardcore

        registries?.let { session.registries.updateNbt(session.version, it) }
        session.world.dimension = dimension ?: session.registries.dimension[dimensionName]?.properties ?: throw NullPointerException("Can not find dimension: $dimensionName")
        session.world.name = world


        session.world.entities.clear(session, local = true)
        session.world.entities.add(entityId, null, playerEntity)
        playerEntity.id = entityId
        session.world.biomes.updateNoise(hashedSeed)
        session.world.border.reset()

        session.util.signer.reset()
        session.player.keyManagement.sendSession()

        session.state = PlaySessionStates.SPAWNING
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Initialize (entityId=$entityId, gamemode=$gamemode, dimension=$dimension, difficulty=$difficulty, hardcore=$isHardcore, viewDistance=$viewDistance)" }
    }
}
