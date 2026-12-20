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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.blockData
import org.libreblock.data.entities.EntityEffects.followingSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.entities.entities.monster.Monster
import org.libreblock.data.entities.entities.projectile.Projectile
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.gui.rendering.particle.ParticleWorld
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession

class Breeze(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Monster(session, entityType, data, position, rotation) {
    override val maxHeadTurn: Float get() = 30.0f

    val shoot = AnimationState()
    val idle = AnimationState()
    val inhale = AnimationState()
    val longJump = AnimationState()
    val slide = AnimationState()
    val slideBack = AnimationState()
    private var jumpTrailTicks = 0
    private var soundTick = 0

    init {
        data.observe<Poses>(POSE_DATA) {
            shoot.stop()
            idle.stop()
            inhale.stop()
            longJump.stop()
            when (it) {
                Poses.SHOOTING -> shoot
                Poses.INHALING -> inhale
                Poses.SLIDING -> slide
                else -> null
            }?.startIfStopped(age)
        }
    }

    private fun ground(): BlockState? {
        val inside = physics.positionInfo.state
        if (inside != null && !ParticleWorld.isAir(inside)) return inside
        return physics.getOnState(EntityPhysics.SUPPORT_OFFSET)
    }

    private fun groundParticles(amount: Int) {
        if (attachment.vehicle != null) return
        val ground = ground() ?: return
        if (ground.isAir() || ground.block.identifier in LevelEventHandler.INVISIBLE_RENDER) return
        val aabb = physics.aabb ?: return
        val position = Vec3d((aabb.min.x + aabb.max.x) / 2.0, physics.position.y, (aabb.min.z + aabb.max.z) / 2.0)
        val data = blockData(ground)
        repeat(amount) { particle(EntityEffects.BLOCK, position, data = data) }
    }

    /** Breeze client tick (entity/mob-client-ticks 30). */
    override fun tick() {
        when (pose) {
            Poses.SHOOTING, Poses.INHALING, Poses.STANDING -> {
                jumpTrailTicks = 0
                random.nextInt(1)
                groundParticles(1)
            }
            Poses.SLIDING -> groundParticles(20)
            Poses.LONG_JUMPING -> {
                longJump.startIfStopped(age)
                if (++jumpTrailTicks <= 5) {
                    val position = physics.position + physics.velocity.unsafe + Vec3d(0.0, 0.1f.toDouble(), 0.0)
                    val data = blockData(ground())
                    repeat(3) { particle(EntityEffects.BLOCK, position, data = data) }
                }
            }
            else -> Unit
        }
        idle.startIfStopped(age)
        if (pose != Poses.SLIDING && slide.started) {
            slideBack.start(age)
            slide.stop()
        }
        if (soundTick == 0) soundTick = random.nextInt(80) + 1 else soundTick--
        if (soundTick == 0) {
            val pitch = 0.7f + 0.4f * random.nextFloat()
            followingSound(WHIRL, 0.8f + 0.2f * random.nextFloat(), pitch)
        }
        super.tick()
    }

    override fun playAmbientSound() = followingSound(if (physics.onGround) IDLE_GROUND else IDLE_AIR, 1.0f, 1.0f)

    override fun deflects(projectile: Projectile) = projectile !is WindCharge && super.deflects(projectile)

    companion object : EntityFactory<Breeze> {
        private val WHIRL = minecraft("entity.breeze.whirl")
        private val IDLE_GROUND = minecraft("entity.breeze.idle_ground")
        private val IDLE_AIR = minecraft("entity.breeze.idle_air")
        override val identifier = minecraft("breeze")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Breeze {
            return Breeze(session, entityType, data, position, rotation)
        }
    }
}
