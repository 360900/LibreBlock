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

package org.libreblock.physics.parts.elytra

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.Trigonometry
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.projectile.FireworkRocketEntity
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.physics.parts.climbing.ClimbingPhysics.isClimbing
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import kotlin.math.pow

object ElytraPhysics {
    val FRICTION = Vec3d(0.99f, 0.98f, 0.99f)

    private fun LocalPlayerPhysics.startElytraFalling() {
        val wasFlying = entity.isFlyingWithElytra
        entity.isFlyingWithElytra = true
        entity.sounds.flagsChanged(wasFlying)
        entity.session.connection.send(EntityActionC2SP(entity.id, EntityActionC2SP.EntityActions.START_ELYTRA_FLYING))
    }

    fun LocalPlayerPhysics.canGlide(ignoreGround: Boolean = false): Boolean {
        if (entity.abilities.flying) return false
        if (!ignoreGround && onGround) return false
        if (entity.attachment.vehicle != null) return false
        if (entity.effects[MovementEffect.Levitation] != null) return false
        return EquipmentSlots.VALUES.any { slot -> entity.equipment[slot]?.let { isGlider(it, slot) } == true }
    }

    /** physics/movement statement 80: a `minecraft:glider` worn in its equippable slot that the next damage does not break. */
    fun isGlider(stack: ItemStack, slot: EquipmentSlots) = ItemData.has(stack, "minecraft:glider") && ItemData.equippable(stack)?.slot == slot && !PerItemPredictions.nextDamageBreaks(stack)

    fun LocalPlayerPhysics.tickElytra(previous: PlayerMovementInput, toggled: Boolean, vehicle: Entity?) {
        if (!keys.jump || previous.jump || toggled || vehicle != null) return
        if (entity.isFlyingWithElytra || isClimbing() || submersion.heights.values.any { it > 0.0 }) return
        if (!canGlide()) return

        startElytraFalling()
    }

    private fun EntityRotation.elytra(): Vec3d {
        val yaw = -yaw.rad
        val pitch = pitch.rad
        val pitchCos = Trigonometry.cos(pitch)

        return Vec3d(
            Trigonometry.sin(yaw) * pitchCos,
            Trigonometry.sin(pitch),
            Trigonometry.cos(yaw) * pitchCos,
        )
    }

    fun EntityPhysics<*>.applyFireworkBoost() {
        val look = rotation.front
        velocity.x += look.x * 0.1 + (look.x * 1.5 - velocity.x) * 0.5
        velocity.y += look.y * 0.1 + (look.y * 1.5 - velocity.y) * 0.5
        velocity.z += look.z * 0.1 + (look.z * 1.5 - velocity.z) * 0.5
    }

    fun LocalPlayerPhysics.boostByFireworks() {
        if (!entity.isFlyingWithElytra) return
        val id = entity.id ?: return
        for (other in entity.session.world.entities) {
            if (other is FireworkRocketEntity && other._attachedEntity == id) applyFireworkBoost()
        }
    }

    private fun LivingEntityPhysics<*>.limitFallDistance() {
        if (velocity.y <= -0.5 || this.fallDistance <= 1.0) {
            return
        }
        fallDistance = 1.0f
    }

    fun LivingEntityPhysics<*>.travelElytra(gravity: Double) {
        limitFallDistance()

        val horizontal = velocity.xz
        val rotation = rotation
        val front = rotation.elytra()
        val pitch = rotation.pitch.rad


        val y = kotlin.math.cos(pitch.toDouble()).pow(2) * minOf(1.0, front.length() / 0.4)

        velocity.y += gravity * (-1.0 + y * 0.75)

        val length = front.xz.length()
        if (length > 0.0) {
            // horizontal movement

            if (velocity.y < 0.0) {
                // flying down
                val rot = velocity.y * -0.1 * y
                velocity += Vec3d(front.x * rot / length, rot, front.z * rot / length)
            }

            val horizontalLength = horizontal.length()
            if (pitch < 0.0f) {
                // steering down
                val rot = horizontalLength * -Trigonometry.sin(pitch) * 0.04
                velocity += Vec3d(-front.x * rot / length, rot * 3.2, -front.z * rot / length)
            }

            val (x, z) = (front.xz / length * horizontalLength - velocity.xz) * 0.1
            velocity.x += x
            velocity.z += z
        }


        this.velocity *= FRICTION

        move()
    }
}
