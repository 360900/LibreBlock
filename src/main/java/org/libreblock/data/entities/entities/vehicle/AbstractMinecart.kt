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
package org.libreblock.data.entities.entities.vehicle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.entities.interpolation.LinearInterpolator
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.math.SineTable

abstract class AbstractMinecart(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    var lastMotion = Vec3d.EMPTY
        private set

    override fun setVelocityFromPacket(velocity: Vec3d) {
        lastMotion = velocity
        super.setVelocityFromPacket(velocity)
    }

    /** Minecart client tick (entity/client-entities 48). */
    override fun tick() {
        if (shakingPower > 0) data[SHAKING_POWER_DATA] = shakingPower - 1
        if (shakingMultiplier > 0.0f) data[SHAKING_MULTIPLIER_DATA] = shakingMultiplier - 1.0f
        if (interpolator?.interpolating != true) physics.setRotation(physics.rotation.yaw, physics.rotation.pitch)
        super.tick()
    }

    override fun createInterpolator(): EntityInterpolator = object : LinearInterpolator(this@AbstractMinecart) {
        override fun onStart() = physics.velocity.put(lastMotion)
    }

    override val isLocallyAuthoritative: Boolean get() = false

    override val canRaycast: Boolean get() = true

    @get:SynchronizedEntityData
    var shakingPower: Int
        get() = data.get(SHAKING_POWER_DATA, 0)
        set(value) { data[SHAKING_POWER_DATA] = value }

    @get:SynchronizedEntityData
    var shakingDirection: Int
        get() = data.get(SHAKING_DIRECTION_DATA, 1)
        set(value) { data[SHAKING_DIRECTION_DATA] = value }

    @get:SynchronizedEntityData
    var shakingMultiplier: Float
        get() = data.get(SHAKING_MULTIPLIER_DATA, 0.0f)
        set(value) { data[SHAKING_MULTIPLIER_DATA] = value }

    override fun animateHurt(yaw: Float) {
        shakingDirection = -shakingDirection
        shakingPower = 10
        shakingMultiplier += shakingMultiplier * 10.0f
    }

    fun wobbleRotation(partial: Float): Float {
        val t = shakingPower - partial
        if (t <= 0.0f) return 0.0f
        val d = maxOf(shakingMultiplier - partial, 0.0f)
        return SineTable.sin(t.toDouble()) * t * d / 10.0f * shakingDirection
    }

    @get:SynchronizedEntityData
    val blockId: BlockState?
        get() = data.get<BlockState?>(BLOCK_DATA, null) ?: defaultBlock

    @get:SynchronizedEntityData
    open val blockYOffset: Int
        get() = data.get(BLOCK_Y_OFFSET_DATA, 6)

    @get:SynchronizedEntityData
    val isShowingBlock: Boolean
        get() = data.getBoolean(IS_SHOWING_BLOCK_DATA, false)

    protected open val defaultBlock: BlockState? get() = null

    companion object {
        private val SHAKING_POWER_DATA = EntityDataField("MINECART_HURT")
        private val SHAKING_DIRECTION_DATA = EntityDataField("MINECART_HURT_DIRECTION")
        private val SHAKING_MULTIPLIER_DATA = EntityDataField("MINECART_DAMAGE_TAKEN")
        private val BLOCK_DATA = EntityDataField("MINECART_BLOCK_ID")
        val BLOCK_Y_OFFSET_DATA = EntityDataField("MINECART_BLOCK_Y_OFFSET")
        private val IS_SHOWING_BLOCK_DATA = EntityDataField("MINECART_SHOW_BLOCK")
    }
}
