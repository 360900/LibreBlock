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
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.entities.entities.animation.BinaryAnimator
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Axolotl(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    override val maxHeadTurn: Float get() = 1.0f

    @get:SynchronizedEntityData
    override val airSupply: Int
        get() = data.get(Entity.AIR_SUPPLY_DATA, 6000)

    @get:SynchronizedEntityData
    val variant: AxolotlVariants
        get() = AxolotlVariants.VALUES.getOrNull(data.get(VARIANT_DATA, AxolotlVariants.LUCY.ordinal)) ?: AxolotlVariants.LUCY

    @get:SynchronizedEntityData
    val isPlayingDead: Boolean
        get() = data.getBoolean(PLAYING_DEAD_DATA, false)

    @get:SynchronizedEntityData
    val isFromBucket: Boolean
        get() = data.getBoolean(FROM_BUCKET_DATA, false)

    enum class AxolotlVariants {
        LUCY,
        WILD,
        GOLD,
        CYAN,
        BLUE,
        ;

        companion object : ValuesEnum<AxolotlVariants> {
            override val VALUES: Array<AxolotlVariants> = values()
            override val NAME_MAP: Map<String, AxolotlVariants> = EnumUtil.getEnumValues(VALUES)
        }
    }

    val playingDeadAnimator = BinaryAnimator(10)
    val inWaterAnimator = BinaryAnimator(10)
    val onGroundAnimator = BinaryAnimator(10)
    val movingAnimator = BinaryAnimator(10)

    val playDeadAnimation = AnimationState()
    val swimAnimation = AnimationState()
    val walkAnimation = AnimationState()
    val walkUnderwaterAnimation = AnimationState()
    val idleUnderwaterAnimation = AnimationState()
    val idleUnderwaterOnGroundAnimation = AnimationState()
    val idleOnGroundAnimation = AnimationState()

    /** Axolotl client base tick (entity/mob-client-ticks 24). */
    override fun baseTick() {
        super.baseTick()
        val moving = super.walk.isMoving || physics.rotation != physics.oldRotation
        val water = inWater
        val ground = physics.onGround
        if (isBaby) {
            movingAnimator.tick(moving)
            val active = when {
                isPlayingDead -> playDeadAnimation
                moving -> if (water && !ground) swimAnimation else if (!water && ground) walkAnimation else walkUnderwaterAnimation
                water && !ground -> idleUnderwaterAnimation
                water -> idleUnderwaterOnGroundAnimation
                else -> idleOnGroundAnimation
            }
            for (state in arrayOf(playDeadAnimation, swimAnimation, walkAnimation, walkUnderwaterAnimation, idleUnderwaterAnimation, idleUnderwaterOnGroundAnimation, idleOnGroundAnimation)) {
                if (state === active) state.startIfStopped(age) else state.stop()
            }
            return
        }
        val dead = isPlayingDead
        playingDeadAnimator.tick(dead)
        inWaterAnimator.tick(!dead && water)
        onGroundAnimator.tick(!dead && !water && ground)
        movingAnimator.tick(moving)
    }

    companion object : EntityFactory<Axolotl> {
        override val identifier = minecraft("axolotl")
        private val VARIANT_DATA = EntityDataField("AXOLOTL_VARIANT")
        private val PLAYING_DEAD_DATA = EntityDataField("AXOLOTL_PLAYING_DEAD")
        private val FROM_BUCKET_DATA = EntityDataField("AXOLOTL_FROM_BUCKET")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Axolotl {
            return Axolotl(session, entityType, data, position, rotation)
        }
    }
}
