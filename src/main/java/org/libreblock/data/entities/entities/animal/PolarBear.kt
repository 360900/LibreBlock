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
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.max
import kotlin.math.min

class PolarBear(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val isStanding: Boolean
        get() = data.getBoolean(IS_STANDING_DATA, false)

    var stand = 0
        private set
    var oldStand = 0
        private set
    var warningSoundTicks = 0
    private var sizeAmount = 0

    val heightFactor get() = 1.0f + sizeAmount / 6.0f

    override val dimensions: Vec2f
        get() = if (pose == Poses.SLEEPING) super.dimensions else unscaledSize.let { Vec2f(it.x, it.y * heightFactor) } * sizeScale

    override val eyeHeight: Float
        get() = if (pose == Poses.SLEEPING) super.eyeHeight else unscaledEyeHeight * heightFactor * sizeScale

    override fun passengerPoint(index: Int) = super.passengerPoint(index).let { if (isBabyForSize) it.plus(y = it.y * (sizeAmount / 6.0f).toDouble()) else it }

    fun stand(partial: Float) = EntityAngles.lerp(partial, oldStand.toFloat(), stand.toFloat()) / 6.0f

    /** Polar bear client tick (entity/mob-client-ticks 41). */
    override fun tick() {
        super.tick()
        if (stand != oldStand) {
            sizeAmount = stand
            refreshDimensions()
        }
        oldStand = stand
        stand = if (isStanding) min(stand + 1, 6) else max(stand - 1, 0)
        if (warningSoundTicks > 0) warningSoundTicks--
    }

    companion object : EntityFactory<PolarBear> {
        override val identifier = minecraft("polar_bear")
        private val IS_STANDING_DATA = EntityDataField("POLAR_BEAR_STANDING")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): PolarBear {
            return PolarBear(session, entityType, data, position, rotation)
        }
    }
}
