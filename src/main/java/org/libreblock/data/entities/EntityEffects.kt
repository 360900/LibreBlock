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

package org.libreblock.data.entities

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.monster.SulfurCube
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.sound.SoundEvents
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ItemParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.world.audio.EntityFollowingSound
import org.libreblock.data.world.environment.Precipitation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import java.util.*

/** Particles and sounds entities make on the client (entity/client-entities). */
object EntityEffects {
    val ITEM = minecraft("item")
    val ENTITY_EFFECT = minecraft("entity_effect")

    fun Entity.particle(id: ResourceLocation, position: Vec3d, velocity: Vec3d = Vec3d.EMPTY, data: ParticleData? = null, alwaysVisible: Boolean = false) {
        val type = session.registries.particleType[id] ?: return
        LevelEventHandler.insert(session, type, position, MVec3d(velocity), data ?: type.default(), alwaysVisible)
    }

    fun Entity.colorData(id: ResourceLocation, color: Int): ParticleData? = session.registries.particleType[id]?.let { CodecParticleData(it, mapOf("color" to color)) }

    fun Entity.itemData(stack: ItemStack): ParticleData? {
        val type = session.registries.particleType[ITEM] ?: return null
        return ItemParticleData(ItemStackTemplate(session.registries.item.getId(stack.item), 1, ItemComponents.EMPTY), stack, type)
    }

    /** A sound played locally at [position] regardless of the entity (entity/client-entities 50); its seed comes from the level source (entity/combat-visuals). */
    fun Entity.localSound(id: ResourceLocation, position: Vec3d, volume: Float, pitch: Float, category: SoundCategories = soundSource) {
        val seed = session.world.random.nextLong()
        session.world.audio?.playLevel(id, position, category, volume, pitch, seed = seed)
    }

    /** A sound event of an item component: a registry id or an inline event. */
    fun soundId(session: PlaySession, value: Any?): ResourceLocation? = when (value) {
        is ResourceLocation -> value
        is String -> runCatching { ResourceLocation.of(SoundEvents.identifier(value)) }.getOrNull()
        is Codecs.IdOr<*> -> if (value.id >= 0) session.registries.soundEvent.getOrNull(value.id) else soundId(session, value.value)
        is Map<*, *> -> (value["sound_name"] as? String ?: value["sound_id"] as? String)?.let { name -> runCatching { ResourceLocation.of(SoundEvents.identifier(name)) }.getOrNull() }
        else -> null
    }

    /** An ordinary entity sound: only the local player hears its own (entity/client-entities 50). */
    fun Entity.entitySound(id: ResourceLocation?, volume: Float, pitch: Float) {
        if (id == null || this !is LocalPlayerEntity) return
        localSound(id, physics.position, volume, pitch)
    }

    /** A muted ordinary entity sound: unless silent it only draws its seed. */
    fun Entity.mutedSound() {
        if (!isSilent) session.world.soundSeeds.nextLong()
    }

    /** Voice pitch draws of an ordinary entity sound, from the entity random. */
    fun Entity.voicePitch(): Float = (random.nextFloat() - random.nextFloat()) * 0.2f + if (this is LivingEntity && isBabyForSize || this is SulfurCube && isBaby) 1.5f else 1.0f

    /** [count] particles with velocity g × [speed] at (random x(1), random y + [y], random z(1)) (entity/client-entities 52). */
    fun Entity.spread(id: ResourceLocation, count: Int, y: Double, speed: Double = 0.02) {
        repeat(count) {
            val velocity = Vec3d(random.nextGaussian() * speed, random.nextGaussian() * speed, random.nextGaussian() * speed)
            particle(id, Vec3d(randomX(1.0), randomY() + y, randomZ(1.0)), velocity)
        }
    }

    /** 20 poof particles (events 20 and 60). */
    fun Entity.poof() = repeat(20) {
        val velocity = Vec3d(random.nextGaussian() * 0.02, random.nextGaussian() * 0.02, random.nextGaussian() * 0.02)
        particle(POOF, Vec3d(randomX(1.0), randomY(), randomZ(1.0)) - velocity * 10.0, velocity)
    }

    fun Entity.blockData(state: BlockState?): ParticleData? = session.registries.particleType[BLOCK]?.let { BlockParticleData(state, it) }

    /** A sound following the entity. */
    fun Entity.followingSound(id: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories = soundSource, checkSilent: Boolean = true) {
        val seed = session.world.random.nextLong()
        session.world.audio?.play(EntityFollowingSound(id, category, volume, pitch, this, Random(seed), checkSilent))
    }

    /** Unit view vector for a pitch and yaw in degrees (physics/vehicles 8a). */
    fun viewVector(pitch: Float, yaw: Float): Vec3d {
        val p = pitch * VanillaMath.DEGREES_TO_RADIANS
        val y = -yaw * VanillaMath.DEGREES_TO_RADIANS
        val cos = VanillaMath.cos(p)
        return Vec3d((VanillaMath.sin(y) * cos).toDouble(), (-VanillaMath.sin(p)).toDouble(), (VanillaMath.cos(y) * cos).toDouble())
    }

    /** The rain test at the block position or at (x, top of the box, z) (protocol/chunk-format heightmap type 4). */
    val Entity.inRain: Boolean
        get() {
            if (!session.world.raining) return false
            val position = physics.positionInfo.position
            if (rainsAt(position.x, position.y, position.z)) return true
            val top = physics.aabb?.max?.y ?: return false
            return rainsAt(position.x, top.floor, position.z)
        }

    private fun Entity.rainsAt(x: Int, y: Int, z: Int): Boolean {
        val world = session.world
        if (y !in BlockPosition.MIN_Y..BlockPosition.MAX_Y) return false
        if (world.getLight(BlockPosition(x, y, z)).sky < 15) return false
        if (Precipitation.height(world, x, z) > y) return false
        return Precipitation.at(world, x, y, z) == BiomePrecipitation.RAIN
    }

    val BLOCK = minecraft("block")
    val POOF = minecraft("poof")
    val HEART = minecraft("heart")
    val SMOKE = minecraft("smoke")
    val HAPPY_VILLAGER = minecraft("happy_villager")

    /** Random x(s) = x + width × (2d − 1) × s; random y = y + height × d (Notation). */
    fun Entity.randomX(scale: Double) = physics.position.x + dimensions.x * (2.0 * random.nextDouble() - 1.0) * scale

    fun Entity.randomY() = physics.position.y + dimensions.y * random.nextDouble()

    fun Entity.randomZ(scale: Double) = physics.position.z + dimensions.x * (2.0 * random.nextDouble() - 1.0) * scale
}
