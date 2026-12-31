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

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import de.bixilon.kutil.bit.BitByte.isBitMask
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.GlobalPosition
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.audio.MusicManager
import org.libreblock.data.world.difficulty.WorldDifficulty
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readSpawnInfo
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class RespawnS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val dimension: DimensionProperties
    val world: ResourceLocation
    val gamemode: Gamemodes
    val previousGamemode: Gamemodes?
    val isFlat: Boolean
    val lastDeathPosition: GlobalPosition?
    val portalCooldown: Int
    val seaLevel: Int
    val keepFlags: Int

    init {
        val spawnInfo = buffer.readSpawnInfo()
        dimension = spawnInfo.dimension
        world = spawnInfo.dimensionName
        gamemode = spawnInfo.gamemode
        previousGamemode = spawnInfo.previousGamemode
        isFlat = spawnInfo.flat
        lastDeathPosition = spawnInfo.lastDeathPosition
        portalCooldown = spawnInfo.portalCooldown
        seaLevel = spawnInfo.seaLevel
        keepFlags = buffer.readByte().toInt()
    }

    val keepAttributes: Boolean get() = keepFlags.isBitMask(0x01)
    val keepEntityData: Boolean get() = keepFlags.isBitMask(0x02)

    override fun handle(session: PlaySession) {
        session.connection.teleports.leave(confirms = !ViaTranslation.older(session.connection, ProtocolVersion.v1_9))
        val previousLocal = session.player.localGamemode
        session.load.start(WorldLoadReasons.respawn(session.state == PlaySessionStates.DEAD || session.player.health <= 0.0, session.world.name, world))
        // servers before 1.16 do not tell a death from a dimension change, the translation always keeps everything
        val fresh = session.player.isDeadOrDying && ViaTranslation.older(session.connection, ProtocolVersion.v1_16)
        val keepAttributes = keepAttributes && !fresh
        val keepEntityData = keepEntityData && !fresh
        val changed = this.dimension != session.world.dimension || this.world != session.world.name
        if (changed) session.world.audio?.stopAll() // before the new player, whose kept glide starts its wind
        session.player.respawn(keepAttributes, keepEntityData)
        session.player.lastDeathLocation = lastDeathPosition
        session.player.portalCooldown = portalCooldown
        session.player.healthReceived = false
        session.player.permissionLevel = 0
        session.player.abilities = previousLocal.rewrite(Abilities())

        val renamed = this.world != session.world.name
        if (changed) session.util.resetWorld(sounds = false)
        if (renamed) session.world.difficulty?.let { session.world.difficulty = WorldDifficulty(it.difficulty, false) }

        session.world.dimension = dimension
        session.world.name = world
        session.world.flat = isFlat
        session.world.seaLevel = seaLevel
        if (changed) session.world.create()
        if (renamed) stopMusic(session)
        if (session.player !in session.world.entities) session.world.entities.add(session.player.id, session.player.uuid, session.player)
        session.player.localGamemode = gamemode
        session.player.previousGamemode = previousGamemode
        session.player.abilities = gamemode.rewrite(session.player.abilities)
        if (!keepEntityData) {
            session.player.physics().moveToFreeStandingY()
        }

        session.state = PlaySessionStates.SPAWNING
    }

    /** A new dimension id stops the music in the new level, but with the camera probe's cached music of the previous one and the old abilities. */
    private fun stopMusic(session: PlaySession) {
        val environment = session.world.environment
        val background = environment.sampler.cached(EnvironmentAttributes.BACKGROUND_MUSIC) ?: environment[EnvironmentAttributes.BACKGROUND_MUSIC, 1.0f]
        session.world.music.stopTrack(MusicManager.situational(session, background))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Respawn (dimension=$dimension, gamemode=$gamemode)" }
    }
}
