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
package org.libreblock.data.entities.entities.monster

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.entitySound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession

open class Slime(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Mob(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val size: Int
        get() = data.get(SIZE_DATA, 1)

    override val dimensions: Vec2f
        get() = if (pose == Poses.SLEEPING) super.dimensions else Vec2f(type.width, type.height) * size * sizeScale

    override val eyeHeight: Float
        get() = if (pose == Poses.SLEEPING) super.eyeHeight else type.eyeHeight * size * sizeScale

    /** entity/interpolation-tracking 38f. */
    override fun passengerPoint(index: Int) = Vec3d(0.0, (dimensions.y - 0.015625f * size * attachmentScale).toDouble(), 0.0)

    init {
        data.observe<Int>(SIZE_DATA) {
            physics.setRotation(physics.headYaw, physics.rotation.pitch)
            bodyYaw = physics.headYaw
        }
    }


    var squish = 0.0f
        private set
    var oldSquish = 0.0f
        private set
    var targetSquish = 0.0f
    private var wasOnGround = false
    protected open val squishDecay: Float get() = 0.6f
    protected open val landParticle: ResourceLocation get() = ITEM_SLIME
    private val squishSound: ResourceLocation get() = minecraft("entity.${type.identifier.path}.squish")

    init {
        data.observe<Any>(SIZE_DATA) {
            applySize(size)
            if (physics == null) return@observe
            refreshDimensions()
            physics.setRotation(physics.headYaw, physics.rotation.pitch)
            bodyYaw = physics.headYaw
            val surface = physics.submersion.splashSurface
            if (surface != null && random.nextInt(20) == 0) waterSplash(physics.velocity.let { Vec3d(it.x, it.y, it.z) }, surface)
        }
    }

    protected open fun applySize(size: Int) {
        attributes.getOrCreate(MinecraftAttributes.MAX_HEALTH).base = (size * size).toDouble()
        attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = (0.2f + 0.1f * size).toDouble()
        attributes.getOrCreate(MinecraftAttributes.ATTACK_DAMAGE).base = size.toDouble()
    }

    /** Cube mob client tick (entity/mob-client-ticks 38). */
    override fun tick() {
        oldSquish = squish
        squish += (targetSquish - squish) * 0.5f
        super.tick()
        val ground = physics.onGround
        if (ground && !wasOnGround) {
            val width = dimensions.x
            val position = physics.position
            var i = 0
            while (i < width * 2.0f * 16.0f) {
                val direction = random.nextFloat() * (VanillaMath.PI * 2.0f)
                val distance = random.nextFloat() * 0.5f + 0.5f
                particle(landParticle, Vec3d(position.x + VanillaMath.sin(direction) * width * distance, position.y, position.z + VanillaMath.cos(direction) * width * distance))
                i++
            }
            entitySound(squishSound, 1.0f, (random.nextFloat() - random.nextFloat()) * 0.2f + 1.0f)
            targetSquish = -0.5f
        } else if (!ground && wasOnGround) {
            targetSquish = 1.0f
        }
        wasOnGround = ground
        targetSquish *= squishDecay
    }

    companion object : EntityFactory<Slime> {
        private val ITEM_SLIME = minecraft("item_slime")
        override val identifier = minecraft("slime")
        private val SIZE_DATA = EntityDataField("SLIME_SIZE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Slime {
            return Slime(session, entityType, data, position, rotation)
        }
    }
}
