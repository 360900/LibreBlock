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
package org.libreblock.protocol.packets.s2c.play.world

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.enums.ValuesEnum
import de.bixilon.kutil.enums.ValuesEnum.Companion.names
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ParticleS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val type = buffer.readRegistryItem(buffer.session.registries.particleType)
    val data: ParticleData = buffer.readParticleData(type)
    val overrideLimiter = buffer.readBoolean()
    val alwaysVisible = buffer.readBoolean()
    val position: Vec3d = buffer.readVec3d()
    val distance: Vec3f = buffer.readVec3f()
    val maxSpeed: Vec3f = buffer.readVec3f()
    val count = buffer.readVarInt()
    val randomizationType = buffer.readEnum(RandomizationTypes)


    override fun handle(session: PlaySession) {
        if (!session.profiles.particle.types.packet) {
            return
        }
        val renderer = session.world.particle ?: return

        fun spawn(position: Vec3d, velocity: Vec3d) {
            val factory = data.type.factory ?: return
            renderer += factory.build(session, position, velocity.mutable(), data) ?: return
        }

        if (count <= 1) {
            return spawn(position, Vec3d(distance.x * maxSpeed.x, distance.y * maxSpeed.y, distance.z * maxSpeed.z))
        }
        for (i in 0 until count) {
            val offset = Vec3d(distance.x * renderer.random.nextGaussian(), distance.y * renderer.random.nextGaussian(), distance.z * renderer.random.nextGaussian())
            val velocity = Vec3d(maxSpeed.x * renderer.random.nextGaussian(), maxSpeed.y * renderer.random.nextGaussian(), maxSpeed.z * renderer.random.nextGaussian())

            spawn(position + offset, velocity)
        }
    }

    enum class RandomizationTypes {
        DEFAULT,
        ALTERNATIVE,
        ALTERNATIVE_WITH_SPEED,
        ;

        companion object : ValuesEnum<RandomizationTypes> {
            override val VALUES = values()
            override val NAME_MAP = names()
        }
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Particle (type=$type, position=$position, distance=$distance, maxSpeed=$maxSpeed, count=$count, randomization=$randomizationType, data=$data)" }
    }
}
