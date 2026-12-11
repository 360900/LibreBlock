/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Armadillo(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    private val PEEK = minecraft("entity.armadillo.peek")
    var peekReceived = false

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            64 -> {
                peekReceived = true
                localSound(PEEK, physics.position, 1.0f, 1.0f)
            }

            else -> return super.handleEvent(id)
        }
        return true
    }

    override val maxHeadTurn: Float get() = if (isScared) 0.0f else 32.0f

    private val isScared: Boolean get() = state != States.IDLE

    override fun useBodyControl() = !isScared

    override fun tickAfterBody() {
        if (isScared) clampHeadToBody(0.0f)
    }

    val rollOut = AnimationState()
    val rollUp = AnimationState()
    val peek = AnimationState()
    var inStateTicks = 0

    init {
        data.observe<Any>(STATE_DATA) { inStateTicks = 0 }
    }

    /** In-shell check (rendering/entity-models 97). */
    val isInShell: Boolean
        get() = when (state) {
            States.IDLE -> false
            States.ROLLING -> inStateTicks > 5
            States.SCARED -> true
            States.UNROLLING -> inStateTicks < 26
        }

    /** Armadillo client tick (entity/mob-client-ticks 29). */
    override fun tick() {
        super.tick()
        when (state) {
            States.IDLE -> {
                rollOut.stop()
                rollUp.stop()
                peek.stop()
            }
            States.ROLLING -> {
                rollOut.stop()
                peek.stop()
                rollUp.startIfStopped(age)
            }
            States.UNROLLING -> {
                rollUp.stop()
                peek.stop()
                rollOut.startIfStopped(age)
            }
            States.SCARED -> {
                rollOut.stop()
                rollUp.stop()
                if (peekReceived) {
                    peek.stop()
                    peekReceived = false
                }
                if (inStateTicks == 0) {
                    peek.start(age)
                    peek.fastForward(50, 1.0f)
                } else {
                    peek.startIfStopped(age)
                }
            }
        }
        inStateTicks++
    }


    @get:SynchronizedEntityData
    val state: States
        get() = States.VALUES.getOrElse(data.get(STATE_DATA, 0)) { States.IDLE }

    enum class States {
        IDLE,
        ROLLING,
        SCARED,
        UNROLLING,
        ;

        companion object : ValuesEnum<States> {
            override val VALUES: Array<States> = values()
            override val NAME_MAP: Map<String, States> = EnumUtil.getEnumValues(VALUES)
        }
    }

    companion object : EntityFactory<Armadillo> {
        override val identifier = minecraft("armadillo")
        private val STATE_DATA = EntityDataField("ARMADILLO_STATE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Armadillo {
            return Armadillo(session, entityType, data, position, rotation)
        }
    }
}
