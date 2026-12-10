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
package org.libreblock.protocol.packets.s2c.play.world

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.DefaultWorldEventHandlers
import org.libreblock.data.registries.misc.event.world.handler.BlockDestroyedHandler
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class WorldEventS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val eventId: Int = buffer.readInt()
    val event = buffer.session.registries.worldEvent.getOrNull(eventId)
    val position = buffer.readBlockPosition()
    val data: Int = buffer.readInt()
    val isGlobal: Boolean = buffer.readBoolean()

    override fun handle(session: PlaySession) {
        if (isGlobal) {
            if (eventId in GLOBAL_EVENTS) playGlobal(session)
            return
        }
        if (eventId in GLOBAL_EVENTS) return

        when (eventId) {
            BLOCK_DESTROYED -> BlockDestroyedHandler.handle(session, position, data, false)
            DESTROY_PARTICLES -> BlockDestroyedHandler.handleParticles(session, position, data)
            else -> event?.let { DefaultWorldEventHandlers[it] }?.handle(session, position, data, false)
        }
    }

    private fun playGlobal(session: PlaySession) {
        val camera = session.camera.entity.nullCast<Entity>() ?: return
        val soundPosition = globalSoundPosition(position, camera.physics.position) ?: return
        session.world.audio?.play(WITHER_SPAWN, soundPosition, 1.0f, 1.0f)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "World event packet (position=$position, event=${event ?: eventId}, data=$data, isGlobal=$isGlobal)" }
    }

    companion object {
        const val BLOCK_DESTROYED = 2001
        const val DESTROY_PARTICLES = 2014
        private val GLOBAL_EVENTS = setOf(1023, 1028, 1038)
        private val WITHER_SPAWN = minecraft("entity.wither.spawn")

        /** Two blocks from [camera] towards the event position, or null when both are equal. */
        fun globalSoundPosition(event: BlockPosition, camera: Vec3d): Vec3d? {
            val delta = Vec3d(event.x + 0.5, event.y + 0.5, event.z + 0.5) - camera
            val length = delta.length()
            if (length == 0.0) return null
            return camera + delta * (2.0 / length)
        }

        /** Destination of level events 2015 to 2018, packing an offset into data, or null for other ids. */
        fun destination(eventId: Int, position: BlockPosition, data: Int): BlockPosition? {
            val radii = when (eventId) {
                2015 -> intArrayOf(16, 8, 16)
                2016 -> intArrayOf(8, 8, 8)
                2017, 2018 -> intArrayOf(127, 127, 127)
                else -> return null
            }
            val x = (data shr 16 and 0xFF) - radii[0]
            val y = (data shr 8 and 0xFF) - radii[1]
            val z = (data and 0xFF) - radii[2]
            return BlockPosition(position.x + x, position.y + y, position.z + z)
        }
    }
}
