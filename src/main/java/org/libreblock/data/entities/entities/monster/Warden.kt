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
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.blockData
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.floor

class Warden(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Mob(session, entityType, data, position, rotation) {

    override fun setObjectData(data: Int) {
        if (data == 1) this.data[POSE_DATA] = Poses.EMERGING
    }
    var tendrilAnimation = 0
        private set
    var oldTendrilAnimation = 0
        private set
    var heartAnimation = 0
        private set
    var oldHeartAnimation = 0
        private set

    val emerge = AnimationState()
    val digging = AnimationState()
    val roar = AnimationState()
    val sniff = AnimationState()
    val attack = AnimationState()
    val sonicBoom = AnimationState()

    init {
        data.observe<Poses>(POSE_DATA) {
            when (it) {
                Poses.EMERGING -> emerge.start(age)
                Poses.DIGGING -> digging.start(age)
                Poses.ROARING -> roar.start(age)
                Poses.SNIFFING -> sniff.start(age)
                else -> Unit
            }
        }
    }

    /** Heartbeat delay in ticks. */
    val heartbeatDelay: Int get() = 40 - floor((anger / 80.0f).coerceIn(0.0f, 1.0f) * 30.0f).toInt()

    fun tendril(partial: Float) = EntityAngles.lerp(partial, oldTendrilAnimation.toFloat(), tendrilAnimation.toFloat()) / 10.0f
    fun heart(partial: Float) = EntityAngles.lerp(partial, oldHeartAnimation.toFloat(), heartAnimation.toFloat()) / 10.0f

    /** Warden client tick (entity/mob-client-ticks 26). */
    override fun tick() {
        super.tick()
        if (age % heartbeatDelay == 0) {
            heartAnimation = 10
            if (!isSilent) localSound(HEARTBEAT, physics.position, 5.0f, (random.nextFloat() - random.nextFloat()) * 0.2f + 1.0f, SoundCategories.HOSTILE)
        }
        oldTendrilAnimation = tendrilAnimation
        if (tendrilAnimation > 0) tendrilAnimation--
        oldHeartAnimation = heartAnimation
        if (heartAnimation > 0) heartAnimation--
        val state = when (pose) {
            Poses.EMERGING -> emerge
            Poses.DIGGING -> digging
            else -> return
        }
        if (state.elapsed(age.toFloat()) >= 4500L) return
        val ground = physics.getOnState(EntityPhysics.SUPPORT_OFFSET) ?: return
        if (ground.isAir() || ground.block.identifier in LevelEventHandler.INVISIBLE_RENDER) return
        val data = blockData(ground)
        val position = physics.position
        repeat(30) {
            val x = position.x + EntityAngles.lerp(random.nextFloat(), -0.7f, 0.7f)
            particle(EntityEffects.BLOCK, Vec3d(x, position.y, position.z + EntityAngles.lerp(random.nextFloat(), -0.7f, 0.7f)), data = data)
        }
    }

    /** Events 4, 61 and 62 (entity/combat-visuals 30). */
    override fun handleEvent(id: Int): Boolean {
        when (id) {
            4 -> {
                roar.stop()
                attack.start(age)
            }

            61 -> tendrilAnimation = 10
            62 -> sonicBoom.start(age)
            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    val anger: Int
        get() = data.get(ANGER_DATA, 0)

    override val dimensions: Vec2f
        get() = if (pose == Poses.DIGGING || pose == Poses.EMERGING) Vec2f(type.width, 1.0f) else super.dimensions

    override val eyeHeight: Float
        get() = if (pose == Poses.DIGGING || pose == Poses.EMERGING) 0.85f else super.eyeHeight


    companion object : EntityFactory<Warden> {
        private val HEARTBEAT = minecraft("entity.warden.heartbeat")
        override val identifier = minecraft("warden")
        private val ANGER_DATA = EntityDataField("WARDEN_ANGER")
        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Warden {
            return Warden(session, entityType, data, position, rotation)
        }
    }
}
