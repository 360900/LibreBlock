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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.registries.resolveVariant
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.variants.FrogVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.min

class Frog(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    override fun walkTarget(distance: Float) = if (pose == Poses.LONG_JUMPING) 0.0f else min(distance * 25.0f, 1.0f)

    override val isBaby: Boolean get() = false

    override val maxHeadTurn: Float get() = 5.0f

    @get:SynchronizedEntityData
    val variant: FrogVariant?
        get() = session.registries.frogVariants.resolveVariant(data.get<Any?>(VARIANT_DATA, null), DEFAULT_VARIANT)

    val target: Int?
        get() = data.get(TARGET_DATA, null)

    val jump = AnimationState()
    val croak = AnimationState()
    val tongue = AnimationState()
    val swimIdle = AnimationState()

    init {
        data.observe<Poses>(POSE_DATA) {
            if (it == Poses.LONG_JUMPING) jump.start(age) else jump.stop()
            if (it == Poses.CROAKING) croak.start(age) else croak.stop()
            if (it == Poses.USING_TONGUE) tongue.start(age) else tongue.stop()
        }
    }

    /** Frog client tick (entity/mob-client-ticks 25). */
    override fun tick() {
        swimIdle.animateWhen(inWater && !walk.isMoving, age)
        super.tick()
    }

    companion object : EntityFactory<Frog> {
        override val identifier = minecraft("frog")
        private val VARIANT_DATA = EntityDataField("FROG_VARIANT", "FROG_TYPE")
        private val DEFAULT_VARIANT = minecraft("temperate")
        private val TARGET_DATA = EntityDataField("FROG_TARGET")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Frog {
            return Frog(session, entityType, data, position, rotation)
        }
    }
}
