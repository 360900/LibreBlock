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
package org.libreblock.data.entities.entities.monster

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.min

class Creaking(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Monster(session, entityType, data, position, rotation) {
    var attackTicks = 0
        private set
    var invulnerabilityAnimation = 0
        private set

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            4 -> {
                attackTicks = 15
                repeat(2) { random.nextFloat() }
            }

            66 -> {
                invulnerabilityAnimation = 8
                ambientSoundTime = -80
                val generic = session.registries.damageType[GENERIC_DAMAGE]
                if (generic == null || !session.tags.isIn(DAMAGE_TYPE, NO_HURT_SOUND, generic)) {
                    repeat(2) { random.nextFloat() }
                }
            }

            else -> return super.handleEvent(id)
        }
        return true
    }

    override val walkScale: Float get() = 1.0f

    override fun walkTarget(distance: Float) = min(distance * 25.0f, 3.0f)

    override fun useBodyControl() = canMove

    var eyesGlowing = false
    private var nextFlicker = 0
    val attack = AnimationState()
    val invulnerable = AnimationState()
    val death = AnimationState()

    /** Creaking movement step (entity/mob-client-ticks 31). */
    override fun movementStep() {
        if (invulnerabilityAnimation > 0) invulnerabilityAnimation--
        if (attackTicks > 0) attackTicks--
        super.movementStep()
    }

    /** Creaking client tick (entity/mob-client-ticks 31). */
    override fun tick() {
        super.tick()
        attack.animateWhen(attackTicks > 0, age)
        invulnerable.animateWhen(invulnerabilityAnimation > 0, age)
        death.animateWhen(isTearingDown, age)
        if (deathTime <= nextFlicker) return
        val min = if (eyesGlowing) 2 else deathTime / 4
        val max = if (eyesGlowing) 8 else deathTime / 2
        nextFlicker = deathTime + min + random.nextInt(max - min + 1)
        eyesGlowing = !eyesGlowing
    }

    override val redOverlay: Boolean get() = !isTearingDown && super.redOverlay

    override val deathFlipAngle: Float get() = if (home != null && isTearingDown) 0.0f else super.deathFlipAngle

    override fun tickDeath() {
        if (home != null && isTearingDown) {
            deathTime++
            return
        }
        super.tickDeath()
    }

    @get:SynchronizedEntityData
    val canMove: Boolean
        get() = data.getBoolean(CAN_MOVE_DATA, true)

    @get:SynchronizedEntityData
    val isActive: Boolean
        get() = data.getBoolean(ACTIVE_DATA, false)

    @get:SynchronizedEntityData
    val isTearingDown: Boolean
        get() = data.getBoolean(TEARING_DOWN_DATA, false)

    @get:SynchronizedEntityData
    val home: BlockPosition?
        get() = data.get(HOME_DATA, null)

    override val isFireImmune: Boolean get() = super.isFireImmune || home != null

    companion object : EntityFactory<Creaking> {
        override val identifier = minecraft("creaking")
        private val CAN_MOVE_DATA = EntityDataField("CREAKING_CAN_MOVE")
        private val ACTIVE_DATA = EntityDataField("CREAKING_ACTIVE")
        private val TEARING_DOWN_DATA = EntityDataField("CREAKING_TEARING_DOWN")
        private val HOME_DATA = EntityDataField("CREAKING_HOME")
        private val GENERIC_DAMAGE = minecraft("generic")
        private val DAMAGE_TYPE = minecraft("damage_type")
        private val NO_HURT_SOUND = minecraft("no_hurt_sound")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Creaking {
            return Creaking(session, entityType, data, position, rotation)
        }
    }
}
