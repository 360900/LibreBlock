/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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
package org.libreblock.data.registries.misc.event.world

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.properties.VerticalDirections
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.world.World
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.test.IT
import java.util.*

object LevelEventTestUtil {
    val PARTICLE_IDS = listOf(
        "smoke", "large_smoke", "white_smoke", "flame", "small_flame", "soul_fire_flame", "composter", "happy_villager",
        "cloud", "portal", "item", "effect", "instant_effect", "dragon_breath", "explosion", "explosion_emitter",
        "dust_pillar", "electric_spark", "wax_on", "wax_off", "scrape", "sculk_charge", "sculk_charge_pop", "shriek",
        "trial_spawner_detection", "trial_spawner_detection_ominous", "vault_connection", "egg_crack", "trial_omen",
        "poof", "block",
    ).map { minecraft(it) }

    data class Spawn(val type: ResourceLocation, val position: Vec3d, val velocity: Vec3d, val data: ParticleData, val configure: ((Particle) -> Unit)? = null)

    class Recorder : AbstractParticleRenderer {
        override val random = Random(0)
        val spawns = mutableListOf<Spawn>()
        val counts = mutableMapOf<ResourceLocation, Int>()
        var recordLimit = Int.MAX_VALUE

        override fun add(particle: Particle) = Unit

        override fun spawn(session: PlaySession, type: ParticleType, position: Vec3d, velocity: MVec3d, data: ParticleData, configure: ((Particle) -> Unit)?): Particle? {
            counts[type.identifier] = (counts[type.identifier] ?: 0) + 1
            if (spawns.size < recordLimit) spawns += Spawn(type.identifier, position, Vec3d(velocity.x, velocity.y, velocity.z), data, configure)
            return null
        }

        override fun removeAll() = Unit
    }

    data class Played(
        val sound: ResourceLocation,
        val position: Vec3d?,
        val category: SoundCategories,
        val volume: Float,
        val pitch: Float,
        val attenuation: SoundAttenuation,
        val delay: Int,
        val seed: Long?,
    )

    class Audio : AbstractAudioPlayer {
        val played = mutableListOf<Played>()
        val started = mutableListOf<SoundInstance>()
        val stopped = mutableSetOf<SoundInstance>()
        override fun play(sound: SoundInstance) {
            started += sound
        }
        override fun stop(sound: SoundInstance) {
            stopped += sound
        }
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = Unit
        override fun playLevel(sound: ResourceLocation, position: Vec3d?, category: SoundCategories, volume: Float, pitch: Float, attenuation: SoundAttenuation, delay: Int, seed: Long?) {
            played += Played(sound, position, category, volume, pitch, attenuation, delay, seed)
        }
        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    fun setup(session: PlaySession): Pair<Recorder, Audio> {
        for (id in PARTICLE_IDS) session.registries.particleType.add(null, ParticleType(id))
        val particles = Recorder()
        val audio = Audio()
        session.world.particle = particles
        session.world.audio = audio
        session.profiles.particle.status = ParticleStatuses.ALL
        return particles to audio
    }

    fun setRandom(session: PlaySession, random: Random) {
        World::class.java.getDeclaredField("random").apply { isAccessible = true }.set(session.world, random)
    }

    fun state(session: PlaySession, id: String, vararg properties: Pair<BlockProperty<*>, Any>): BlockState {
        val state = session.registries.block[minecraft(id)]?.states?.default ?: IT.REGISTRIES.block[minecraft(id)]?.states?.default
        ?: org.libreblock.data.registries.blocks.TestBlocks.TestBlock(minecraft(id)).states.default
        return if (properties.isEmpty()) state else state.withProperties(*properties)
    }

    fun stateId(session: PlaySession, state: BlockState): Int {
        val id = 60000 + session.registries.blockState.size
        session.registries.blockState[id] = state
        return id
    }

    fun customState(id: String, vararg properties: Pair<BlockProperty<*>, Any>): BlockState {
        val block = org.libreblock.data.registries.blocks.TestBlocks.TestBlock(minecraft(id))
        return BlockState(block, properties.toMap(), org.libreblock.data.registries.blocks.state.BlockStateFlags.of(block))
    }

    fun dripState(id: String): BlockState {
        val block = object : org.libreblock.data.registries.blocks.TestBlocks.TestBlock(minecraft(id)), org.libreblock.data.registries.blocks.types.properties.offset.RandomOffsetBlock {
            override val randomOffset get() = org.libreblock.data.registries.blocks.base.BlockBases[identifier]?.offset
        }
        return BlockState(block, mapOf(BlockProperties.VERTICAL_DIRECTION to VerticalDirections.DOWN), org.libreblock.data.registries.blocks.state.BlockStateFlags.of(block))
    }

    /** Entries of the synchronized `minecraft:block_sound_set` registry (data/synced-registries 5.16). */
    fun soundSets(session: PlaySession, vararg sets: Pair<String, Map<String, Any>>) {
        session.registries.syncedData[minecraft("block_sound_set")] = sets.associate { (id, data) -> minecraft(id) to data }
    }

    fun session(dimension: org.libreblock.data.registries.dimension.DimensionProperties? = null): PlaySession =
        org.libreblock.protocol.network.session.play.SessionTestUtil.createSession(1, dimension = dimension)

    fun parrot(session: PlaySession, position: Vec3d): Parrot {
        val type = session.registries.entityType[minecraft("parrot")] ?: error("No parrot type")
        val parrot = Parrot(session, type, EntityData(session), position, org.libreblock.data.entities.EntityRotation.EMPTY)
        parrot.init()
        session.world.entities.add(null, UUID.randomUUID(), parrot)
        return parrot
    }

    fun handle(session: PlaySession, id: Int, position: BlockPosition, data: Int = 0, global: Boolean = false) =
        LevelEventHandler.handle(session, id, position, data, global)

    fun assertNear(expected: Double, actual: Double, delta: Double = 1.0e-9) {
        org.testng.Assert.assertEquals(actual, expected, delta)
    }
}
