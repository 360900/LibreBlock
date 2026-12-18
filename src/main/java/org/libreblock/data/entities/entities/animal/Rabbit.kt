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
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Rabbit(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    override fun leashOffset(partial: Float): Vec3d = leashOffset(0.6f * eyeHeight, 0.4f * dimensions.x)

    var jumpDuration = 0
        private set
    var jumpTicks = 0
        private set

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            1 -> {
                sprintParticles()
                jumpDuration = 15
                jumpTicks = 0
            }

            else -> return super.handleEvent(id)
        }
        return true
    }


    @get:SynchronizedEntityData
    val variant: RabbitVariants
        get() = when (val id = data.get(VARIANT_DATA, RabbitVariants.BROWN.ordinal)) {
            99 -> RabbitVariants.CAERBANNOG
            in 0..5 -> RabbitVariants.VALUES[id]
            else -> RabbitVariants.BROWN
        }

    init {
        data.observe<Any>(VARIANT_DATA) { if (variant == RabbitVariants.CAERBANNOG) attributes.getOrCreate(MinecraftAttributes.ARMOR).base = 8.0 }
    }

    enum class RabbitVariants {
        BROWN,
        WHITE,
        BLACK,
        WHITE_SPOTTED,
        GOLD,
        SALT,
        CAERBANNOG,
        ;

        companion object : ValuesEnum<RabbitVariants> {
            override val VALUES: Array<RabbitVariants> = values()
            override val NAME_MAP: Map<String, RabbitVariants> = EnumUtil.getEnumValues(VALUES)
        }
    }

    val hop = AnimationState()
    val idleHeadTilt = AnimationState()
    private var idleTimeout = 0

    override fun onLeashData() = idleHeadTilt.stop()

    /** entity/mob-tick-gaps 4. */
    override fun canSprintParticle() = false

    /** Rabbit movement step (entity/mob-client-ticks 42). */
    override fun movementStep() {
        super.movementStep()
        if (jumpTicks != jumpDuration) {
            jumpTicks++
        } else if (jumpDuration != 0) {
            jumpTicks = 0
            jumpDuration = 0
            physics().input.jumping = false
        }
    }

    /** Rabbit base tick (entity/mob-client-ticks 42). */
    override fun baseTick() {
        super.baseTick()
        if (idleTimeout <= 0 && attachment.leashHolder == null && hasAi) {
            idleTimeout = random.nextInt(40) + 180
            idleHeadTilt.start(age)
        } else if (jumpTicks > 0) {
            hop.startIfStopped(age)
            idleHeadTilt.stop()
        } else {
            idleTimeout--
            hop.stop()
        }
    }

    companion object : EntityFactory<Rabbit> {
        override val identifier = minecraft("rabbit")
        private val VARIANT_DATA = EntityDataField("RABBIT_VARIANT")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Rabbit {
            return Rabbit(session, entityType, data, position, rotation)
        }
    }
}
