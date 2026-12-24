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
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.blockData
import org.libreblock.data.entities.EntityEffects.followingSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.entities.leash.QuadLeash
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.sound.BlockSoundSet
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.protocol.network.session.play.PlaySession

class Sniffer(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    override val quadLeash: QuadLeash get() = QuadLeash.SNIFFER

    override val maxHeadTurn: Float get() = 50.0f

    override fun die() {
        data[STATE] = States.IDLE
        super.die()
    }

    @get:SynchronizedEntityData
    val state: States
        get() = data.get(STATE, States.IDLE)

    @get:SynchronizedEntityData
    val finishDigTime: Int
        get() = data.get(FINISH_DIG_TIME, 0)

    override val dimensions: Vec2f
        get() {
            if (state != States.DIGGING || pose == Poses.SLEEPING) return super.dimensions
            val age = if (isBabyForSize) 0.5f else 1.0f
            return Vec2f(type.width, type.height - 0.4f) * age * sizeScale
        }

    override val eyeHeight: Float
        get() = if (state == States.DIGGING && pose != Poses.SLEEPING) (if (isBabyForSize) 0.405f else 0.81f) * sizeScale else super.eyeHeight

    enum class States {
        IDLE,
        HAPPY,
        SCENTING,
        SNIFFING,
        SEARCHING,
        DIGGING,
        RISING,
        ;

        companion object : ValuesEnum<States> {
            override val VALUES: Array<States> = values()
            override val NAME_MAP: Map<String, States> = EnumUtil.getEnumValues(VALUES)
        }
    }
    val feelingHappy = AnimationState()
    val scenting = AnimationState()
    val sniffing = AnimationState()
    val digging = AnimationState()
    val rising = AnimationState()

    init {
        data.observe<Any>(STATE) {
            for (state in arrayOf(feelingHappy, scenting, sniffing, digging, rising)) state.stop()
            when (state) {
                States.HAPPY -> feelingHappy
                States.SCENTING -> scenting
                States.SNIFFING -> sniffing
                States.DIGGING -> digging
                States.RISING -> rising
                else -> null
            }?.startIfStopped(age)
            refreshDimensions()
        }
    }

    private fun dig() {
        val elapsed = digging.elapsed(age.toFloat())
        if (elapsed <= 1700L || elapsed >= 6000L) return
        val position = physics.position
        val forward = EntityEffects.viewVector(physics.rotation.pitch, physics.rotation.yaw)
        val head = BlockPosition((position.x + forward.x * 2.25).floor.clampX(), (position.y + 0.2).floor.clampY(), (position.z + forward.z * 2.25).floor.clampZ())
        val below = session.world[head + Directions.DOWN] ?: return
        if (below.isAir() || below.block.identifier in LevelEventHandler.INVISIBLE_RENDER) return
        val data = blockData(below)
        val center = Vec3d(head.x + 0.5, head.y + 0.5 + (-0.65f), head.z + 0.5)
        repeat(30) { particle(EntityEffects.BLOCK, center, data = data) }
        if (age % 10 == 0) BlockSoundSet.of(session.registries, below).hitSound?.let { followingSound(it, 0.5f, 0.5f) }
    }

    /** Sniffer client tick (entity/mob-client-ticks 28). */
    override fun tick() {
        when (state) {
            States.SEARCHING -> if (age % 20 == 0) followingSound(SEARCHING, 1.0f, 1.0f)
            States.DIGGING -> dig()
            else -> Unit
        }
        super.tick()
    }

    companion object : EntityFactory<Sniffer> {
        private val SEARCHING = minecraft("entity.sniffer.searching")
        override val identifier = minecraft("sniffer")
        private val STATE = EntityDataField("STATE")
        private val FINISH_DIG_TIME = EntityDataField("FINISH_DIG_TIME")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Sniffer {
            return Sniffer(session, entityType, data, position, rotation)
        }
    }
}
