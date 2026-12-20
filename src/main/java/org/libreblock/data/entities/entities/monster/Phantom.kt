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
import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.EntityEffects.followingSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.FlyingMob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession

class Phantom(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : FlyingMob(session, entityType, data, position, rotation) {
    override fun turnBody(target: Float) {
        setHeadRotation(bodyYaw)
        bodyYaw = physics.rotation.yaw
    }


    @get:SynchronizedEntityData
    val size: Int
        get() = data.get(SIZE_DATA, 0)

    private val sizeFactor: Float get() = 1.0f + 0.15f * size

    override val dimensions: Vec2f
        get() = if (pose == Poses.SLEEPING) super.dimensions else Vec2f(type.width, type.height) * sizeFactor * sizeScale

    override val eyeHeight: Float
        get() = if (pose == Poses.SLEEPING) super.eyeHeight else type.eyeHeight * sizeFactor * sizeScale

    override fun passengerPoint(index: Int) = super.passengerPoint(index) * sizeFactor.toDouble()

    override fun vehicleAttachment(vehicle: Entity) = super.vehicleAttachment(vehicle) * sizeFactor.toDouble()


    private var appliedSize = 0

    init {
        data.observe<Any>(SIZE_DATA) {
            refreshDimensions()
            if (size == appliedSize) return@observe
            appliedSize = size
            attributes.getOrCreate(MinecraftAttributes.ATTACK_DAMAGE).base = 6.0 + size
        }
    }

    override fun rendersAt(distance2: Double, viewScale: Double) = true

    fun flapTime(age: Int = this.age) = (id ?: 0) * 3 + age

    /** Wing animation at tick [age]. */
    fun flap(age: Int) = VanillaMath.cos(flapTime(age) * 7.448451f * VanillaMath.DEGREES_TO_RADIANS + VanillaMath.PI)

    /** Phantom client tick (entity/mob-client-ticks 21). */
    override fun tick() {
        super.tick()
        val animation = flap(age)
        if (animation > 0.0f && flap(age + 1) <= 0.0f) followingSound(FLAP, 0.95f + random.nextFloat() * 0.05f, 0.95f + random.nextFloat() * 0.05f, SoundCategories.HOSTILE, checkSilent = false)
        val size = dimensions
        val width = size.x * 1.48f
        val yaw = physics.rotation.yaw * VanillaMath.DEGREES_TO_RADIANS
        val cos = VanillaMath.cos(yaw) * width
        val sin = VanillaMath.sin(yaw) * width
        val height = (0.3f + animation * 0.45f) * size.y * 2.5f
        val position = physics.position
        particle(MYCELIUM, Vec3d(position.x + cos, position.y + height, position.z + sin))
        particle(MYCELIUM, Vec3d(position.x - cos, position.y + height, position.z - sin))
    }

    companion object : EntityFactory<Phantom> {
        private val FLAP = minecraft("entity.phantom.flap")
        private val MYCELIUM = minecraft("mycelium")
        override val identifier = minecraft("phantom")
        private val SIZE_DATA = EntityDataField("PHANTOM_SIZE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Phantom {
            return Phantom(session, entityType, data, position, rotation)
        }
    }
}
