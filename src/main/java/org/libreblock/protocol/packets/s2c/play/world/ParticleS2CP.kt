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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.enums.ValuesEnum
import de.bixilon.kutil.enums.ValuesEnum.Companion.names
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.gui.rendering.particle.ParticleRandom
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

class ParticleS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val type = buffer.readRegistryItem(buffer.session.registries.particleType)
    val data: ParticleData = buffer.readParticleData(type)
    val overrideLimiter = buffer.readBoolean()
    val alwaysVisible = buffer.readBoolean()
    val position: Vec3d = buffer.readVec3d()
    val distance: Vec3f = buffer.readVec3f()
    val maxSpeed: Vec3f = buffer.readVec3f()
    val count = buffer.readVarInt()
    val randomizationType = RandomizationTypes.getOrNull(buffer.readVarInt()) ?: RandomizationTypes.DEFAULT


    override fun handle(session: PlaySession) {
        if (!session.profiles.particle.types.packet) {
            return
        }
        val renderer = session.world.particle ?: return

        fun insert(x: Double, y: Double, z: Double, velocityX: Double, velocityY: Double, velocityZ: Double) {
            renderer.insert(session, type, Vec3d(x, y, z), MVec3d(velocityX, velocityY, velocityZ), data, alwaysVisible, overrideLimiter)
        }

        try {
            if (count == 0) return insert(position.x, position.y, position.z, (maxSpeed.x * distance.x).toDouble(), (maxSpeed.y * distance.y).toDouble(), (maxSpeed.z * distance.z).toDouble())
            for (i in 0 until count) {
                if (randomizationType == RandomizationTypes.DEFAULT) {
                    val x = position.x + RANDOM.nextGaussian() * distance.x
                    val y = position.y + RANDOM.nextGaussian() * distance.y
                    val z = position.z + RANDOM.nextGaussian() * distance.z
                    insert(x, y, z, RANDOM.nextGaussian() * maxSpeed.x, RANDOM.nextGaussian() * maxSpeed.y, RANDOM.nextGaussian() * maxSpeed.z)
                    continue
                }
                val x = position.x + RANDOM.nextDouble() * distance.x
                val y = position.y + RANDOM.nextDouble() * distance.y
                val z = position.z + RANDOM.nextDouble() * distance.z
                if (randomizationType == RandomizationTypes.ALTERNATIVE) {
                    insert(x, y, z, maxSpeed.x.toDouble(), maxSpeed.y.toDouble(), maxSpeed.z.toDouble())
                } else {
                    insert(x, y, z, maxSpeed.x * RANDOM.nextDouble(), maxSpeed.y * RANDOM.nextDouble(), maxSpeed.z * RANDOM.nextDouble())
                }
            }
        } catch (error: Throwable) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Could not spawn particle effect $data: $error" }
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

    companion object {
        /** The packet handler's own scatter source, spec `rendering/particles` rule 2. */
        val RANDOM: Random = ParticleRandom()
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Particle (type=$type, position=$position, distance=$distance, maxSpeed=$maxSpeed, count=$count, randomization=$randomizationType, data=$data)" }
    }
}
