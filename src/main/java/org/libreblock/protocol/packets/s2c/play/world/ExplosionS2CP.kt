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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.particle.ExplosionParticles
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.modding.event.events.ExplosionEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.packets.s2c.play.sound.PlayedSound
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*

class ExplosionS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val position = buffer.readVec3d()
    val power = buffer.readFloat()
    val blockCount = buffer.readInt()
    val particle = buffer.readOptional { buffer.readParticleData() }
    val sound = buffer.readOptional { buffer.readSound() }
    val blockParticles = buffer.readArray {
        val particle = buffer.readParticleData()
        val scaling = buffer.readFloat()
        val speed = buffer.readFloat()
        val weight = buffer.readVarInt()
        check(weight >= 0) { "Negative explosion block particle weight: $weight" }
        BlockParticle(particle, scaling, speed, weight)
    }.toList().also { check(it.sumOf { particle -> particle.weight.toLong() } <= Int.MAX_VALUE) { "Explosion block particle weights above ${Int.MAX_VALUE}" } }

    override fun check(session: PlaySession) {
        require(power <= 100.0f) {
            // maybe somebody tries to make bullshit?
            // Sorry, Maximilian Rosenmüller
            "Explosion to big $power > 100.0F"
        }
    }

    /** Spec other/gaps-8 statement 16: sound, centre particle, then block particle tracking; the player's motion is never changed. */
    override fun handle(session: PlaySession) {
        val world = session.world
        sound(sound, world.random) { sound, pitch, seed -> world.audio?.playLevel(sound.sound, position, SoundCategories.BLOCK, VOLUME, pitch, SoundAttenuation.LINEAR, 0, seed) }
        particle?.let { world.particle?.insert(session, it.type, position, MVec3d(1.0, 0.0, 0.0), it) }
        world.explosions.add(ExplosionParticles.Explosion(position, power, blockCount, blockParticles.map { ExplosionParticles.BlockParticle(it.particle, it.scaling, it.speed, it.weight) }))
        session.events.fire(ExplosionEvent(session, position, power))
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Explosion (position=$position, power=$power, blockCount=$blockCount, particle=$particle, sound=$sound)" }
    }

    class BlockParticle(val particle: ParticleData, val scaling: Float, val speed: Float, val weight: Int)

    companion object {
        const val VOLUME = 4.0f

        /** Statement 16.1: only a present sound draws its pitch, then its seed. */
        fun sound(sound: PlayedSound?, random: Random, play: (PlayedSound, Float, Long) -> Unit) {
            if (sound == null) return
            val pitch = ExplosionParticles.pitch(random.nextFloat(), random.nextFloat())
            play(sound, pitch, random.nextLong())
        }
    }
}
