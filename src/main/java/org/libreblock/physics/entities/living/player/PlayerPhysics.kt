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

package org.libreblock.physics.entities.living.player

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.clamp
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.physics.entities.living.LivingEntityPhysics

open class PlayerPhysics<E : PlayerEntity>(entity: E) : LivingEntityPhysics<E>(entity) {
    /** Whether the player moves as a spectator; the local player uses its local game mode. */
    open val movesAsSpectator: Boolean get() = entity.isSpectator

    override var onGround: Boolean
        get() = if (movesAsSpectator) false else super.onGround
        set(value) {
            super.onGround = value
        }

    override val canMove: Boolean get() = super.canMove && !entity.isSleeping

    override fun getActiveEyeHeight(pose: Poses) = when (pose) {
        Poses.DYING -> 1.62f
        Poses.SWIMMING, Poses.ELYTRA_FLYING, Poses.SPIN_ATTACK -> 0.4f * entity.sizeScale
        Poses.SNEAKING -> 1.27f * entity.sizeScale
        else -> 1.62f * entity.sizeScale
    }

    /** Ends the player's tick, after the body turned: the border clamp, then the swing of a remote player. */
    open fun finishTick() {
        val x = this.position.x.clamp(-2.9999999E7, 2.9999999E7)
        val z = this.position.z.clamp(-2.9999999E7, 2.9999999E7)
        forceTeleport(Vec3d(x, this.position.y, z))
        if (entity is RemotePlayerEntity) entity.updateWalkAnimation()
    }

    override var movementSpeed: Float
        get() = entity.attributes[MinecraftAttributes.MOVEMENT_SPEED].toFloat()
        set(_) = Unit

    var bob = 0.0f
        private set
    var bob0 = 0.0f
        private set

    private fun tickBob() {
        bob0 = bob
        bob = nextBob(bob, onGround && !entity.isDeadOrDying && !entity.isSwimming, velocity.xz.length())
    }

    override fun tickMovement() {
        val entity = entity
        if (entity is RemotePlayerEntity) {
            entity.tickHeadLerp()
            entity.tickVelocityLerp()
            tickBob()
            push()
            return
        }
        this.airSpeed = if (entity.isSprinting) 0.025999999f else 0.02f
        tickBob()
        super.tickMovement()
    }


    override fun tickRiding() {
        super.tickRiding()
        bob0 = bob
        bob = 0.0f
    }

    override fun pushedSpeedFactor() = if (entity.isFlyingWithElytra) 1.0f else super.pushedSpeedFactor()

    override fun move(movement: Vec3d, pushed: Boolean) {
        if (movesAsSpectator) {
            horizontalCollision = false
            verticalCollision = false
            minorHorizontalCollision = false
            return forceTeleport(position + movement)
        }
        super.move(movement, pushed)
    }

    companion object {

        fun nextBob(bob: Float, grounded: Boolean, speed: Double): Float {
            val target = if (grounded) minOf(0.1f, speed.toFloat()) else 0.0f
            return bob + (target - bob) * 0.4f
        }
    }
}
