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
package org.libreblock.data.entities.entities.animal.water

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.inRain
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityEffects.spread
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Ageable
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession

class Dolphin(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : WaterAnimal(session, entityType, data, position, rotation), Ageable {
    override fun handleEvent(id: Int): Boolean {
        when (id) {
            38 -> spread(EntityEffects.HAPPY_VILLAGER, 7, 0.2, 0.01)
            else -> return super.handleEvent(id)
        }
        return true
    }

    override val maxHeadTurn: Float get() = 1.0f

    @get:SynchronizedEntityData
    override val airSupply: Int
        get() = data.get(Entity.AIR_SUPPLY_DATA, 4800)

    @get:SynchronizedEntityData
    val treasurePosition: BlockPosition?
        get() = data.get(TREASURE_POSITION_DATA, null)

    @get:SynchronizedEntityData
    var hasFish: Boolean
        get() = data.getBoolean(HAS_FISH_DATA, false)
        set(value) {
            data[HAS_FISH_DATA] = value
        }

    @get:SynchronizedEntityData
    val moistnessLevel: Int
        get() = data.get(MOISTNESS_LEVEL_DATA, 2400)

    @get:SynchronizedEntityData
    override var isBaby: Boolean
        get() = data.getBoolean(AgeableMob.BABY, false)
        set(value) {
            data[AgeableMob.BABY] = value
        }

    @get:SynchronizedEntityData
    override var ageLocked: Boolean
        get() = data.getBoolean(AgeableMob.AGE_LOCKED, false)
        set(value) {
            data[AgeableMob.AGE_LOCKED] = value
        }

    override var dandelionCooldown = 0

    /** The raw age, client-local (entity/interaction-results 50.1). */
    var rawAge = 0

    override val isBabyForSize: Boolean get() = isBaby

    override fun movementStep() {
        tickDandelion()
        super.movementStep()
    }


    init {
        data.observe<Any>(AgeableMob.BABY) { refreshDimensions() }
    }

    /** Dolphin client tick (entity/mob-client-ticks 43). */
    override fun tick() {
        super.tick()
        if (!hasAi) {
            data[Entity.AIR_SUPPLY_DATA] = 4800
            return
        }
        val velocity = physics.velocity
        if (inWater || inRain) {
            data[MOISTNESS_LEVEL_DATA] = 2400
        } else {
            data[MOISTNESS_LEVEL_DATA] = moistnessLevel - 1
            if (physics.onGround) {
                velocity += Vec3d(((random.nextFloat() * 2.0f - 1.0f) * 0.2f).toDouble(), 0.5, ((random.nextFloat() * 2.0f - 1.0f) * 0.2f).toDouble())
                physics.setRotation(random.nextFloat() * 360.0f, physics.rotation.pitch)
                physics.onGround = false
            }
        }
        if (!inWater || velocity.length2() <= 0.03) return
        val view = EntityEffects.viewVector(physics.oldRotation.pitch, oldHeadYaw)
        val yaw = physics.rotation.yaw * VanillaMath.DEGREES_TO_RADIANS
        val cos = VanillaMath.cos(yaw) * 0.3f
        val sin = VanillaMath.sin(yaw) * 0.3f
        val position = physics.position
        repeat(2) {
            val scale = 1.2f - random.nextFloat() * 0.7f
            particle(DOLPHIN, Vec3d(position.x - view.x * scale + cos, position.y - view.y, position.z - view.z * scale + sin))
            particle(DOLPHIN, Vec3d(position.x - view.x * scale - cos, position.y - view.y, position.z - view.z * scale - sin))
        }
    }

    companion object : EntityFactory<Dolphin> {
        private val DOLPHIN = minecraft("dolphin")
        override val identifier = minecraft("dolphin")
        private val TREASURE_POSITION_DATA = EntityDataField("DOLPHIN_TREASURE_POSITION")
        private val HAS_FISH_DATA = EntityDataField("DOLPHIN_HAS_FISH")
        private val MOISTNESS_LEVEL_DATA = EntityDataField("DOLPHIN_MOISTNESS_LEVEL")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Dolphin {
            return Dolphin(session, entityType, data, position, rotation)
        }
    }
}
