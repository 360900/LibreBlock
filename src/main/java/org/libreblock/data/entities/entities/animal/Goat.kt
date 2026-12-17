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
package org.libreblock.data.entities.entities.animal

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession

class Goat(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    /** entity/interpolation-tracking 29a. */
    override fun setHeadYaw(headYaw: Float) = setHeadRotation(bodyYaw + EntityAngles.wrap(headYaw - bodyYaw).coerceIn(-MAX_HEAD_TURN, MAX_HEAD_TURN))

    override fun passengerPoint(index: Int) = super.passengerPoint(index).let { if (pose == Poses.LONG_JUMPING) it * 0.7f.toDouble() else it }

    override fun onBabyChange(baby: Boolean) {
        attributes.getOrCreate(MinecraftAttributes.ATTACK_DAMAGE).base = if (baby) 1.0 else 2.0
    }

    var loweringHead = false
        private set

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            58 -> loweringHead = true
            59 -> loweringHead = false
            else -> return super.handleEvent(id)
        }
        return true
    }

    override val maxHeadTurn: Float get() = MAX_HEAD_TURN

    @get:SynchronizedEntityData
    val isScreaming: Boolean
        get() = data.getBoolean(SCREAMING_DATA, false)

    @get:SynchronizedEntityData
    val hasLeftHorn: Boolean
        get() = data.getBoolean(LEFT_HORN_DATA, true)

    @get:SynchronizedEntityData
    val hasRightHorn: Boolean
        get() = data.getBoolean(RIGHT_HORN_DATA, true)

    override val dimensions: Vec2f
        get() = if (pose == Poses.LONG_JUMPING) super.dimensions * 0.7f else super.dimensions

    override val eyeHeight: Float
        get() {
            val base = if (isBabyForSize) type.babySize?.eyeHeight ?: type.eyeHeight * 0.5f else type.eyeHeight
            return base * (if (pose == Poses.LONG_JUMPING) 0.7f else 1.0f) * sizeScale
        }

    var lowerTick = 0
        private set

    val rammingHeadPitch: Float get() = lowerTick / 20.0f * (if (isBaby) 52.5f else 30.0f) * VanillaMath.DEGREES_TO_RADIANS

    /** Goat movement step (entity/mob-client-ticks 42). */
    override fun movementStep() {
        lowerTick = (lowerTick + if (loweringHead) 1 else -2).coerceIn(0, 20)
        super.movementStep()
    }

    companion object : EntityFactory<Goat> {
        const val MAX_HEAD_TURN = 15.0f
        override val identifier = minecraft("goat")
        private val SCREAMING_DATA = EntityDataField("GOAT_IS_SCREAMING")
        private val LEFT_HORN_DATA = EntityDataField("LEFT_HORN")
        private val RIGHT_HORN_DATA = EntityDataField("RIGHT_HORN")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Goat {
            return Goat(session, entityType, data, position, rotation)
        }
    }
}
