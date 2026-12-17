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
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.entitySound
import org.libreblock.data.entities.EntityEffects.itemData
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.parts.JumpPhysics.addJumpVelocity
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.max
import kotlin.math.min

class Panda(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val askForBambooTimer: Int
        get() = data.get(BAMBOO_ASK_TIMER_DATA, 0)

    @get:SynchronizedEntityData
    val sneezeTimer: Int
        get() = data.get(SNEEZE_TIMER_DATA, 0)

    @get:SynchronizedEntityData
    val eatTimer: Int
        get() = data.get(EATING_TICKS_DATA, 0)

    @get:SynchronizedEntityData
    val mainGene: Genes
        get() = Genes.VALUES.getOrNull(data.get(MAIN_GENE_DATA, Genes.NORMAL.ordinal)) ?: Genes.NORMAL

    @get:SynchronizedEntityData
    val hiddenGene: Genes
        get() = Genes.VALUES.getOrNull(data.get(HIDDEN_GENE_DATA, Genes.NORMAL.ordinal)) ?: Genes.NORMAL

    init {
        data.observe<Any>(MAIN_GENE_DATA) { applyGenes() }
        data.observe<Any>(HIDDEN_GENE_DATA) { applyGenes() }
    }

    private fun applyGenes() {
        val main = mainGene
        if (main == Genes.WEAK && hiddenGene == Genes.WEAK) attributes.getOrCreate(MinecraftAttributes.MAX_HEALTH).base = 10.0
        if (main == Genes.LAZY) attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.07f.toDouble()
    }

    private fun getPandaFlag(bitMask: Int): Boolean {
        return data.getBitMask(FLAGS_DATA, bitMask, 0x00)
    }

    @get:SynchronizedEntityData
    val isSneezing: Boolean
        get() = getPandaFlag(0x02)

    @get:SynchronizedEntityData
    val isRolling: Boolean
        get() = getPandaFlag(0x04)

    @get:SynchronizedEntityData
    val isSitting: Boolean
        get() = getPandaFlag(0x08)

    @get:SynchronizedEntityData
    var isOnBack: Boolean
        get() = getPandaFlag(0x10)
        set(value) = setPandaFlag(0x10, value)

    private fun setPandaFlag(mask: Int, value: Boolean) {
        val flags = data.get(FLAGS_DATA, 0x00.toByte()).toInt()
        data[FLAGS_DATA] = (if (value) flags or mask else flags and mask.inv()).toByte()
    }

    val isEating: Boolean get() = eatTimer > 0
    val isWorried: Boolean get() = mainGene == Genes.WORRIED
    val isScared: Boolean get() = isWorried && session.world.thundering

    private fun eat(value: Boolean) {
        data[EATING_TICKS_DATA] = if (value) 1 else 0
    }

    var sitAmount = 0.0f
        private set
    var oldSitAmount = 0.0f
        private set
    var onBackAmount = 0.0f
        private set
    var oldOnBackAmount = 0.0f
        private set
    var rollAmount = 0.0f
        private set
    var oldRollAmount = 0.0f
        private set
    var rollCounter = 0
        private set

    private fun step(value: Float, active: Boolean) = if (active) min(1.0f, value + 0.15f) else max(0.0f, value - 0.19f)

    private fun sneeze() {
        setPandaFlag(0x02, false)
        data[SNEEZE_TIMER_DATA] = 0
        val position = physics.position
        val offset = (dimensions.x + 1.0f) * 0.5f
        val yaw = bodyYaw * VanillaMath.DEGREES_TO_RADIANS
        val velocity = physics.velocity
        particle(SNEEZE, Vec3d(position.x - offset * VanillaMath.sin(yaw), position.y + eyeHeight - 0.1f, position.z + offset * VanillaMath.cos(yaw)), Vec3d(velocity.x, 0.0, velocity.z))
        entitySound(SNEEZE_SOUND, 1.0f, 1.0f)
        val area = physics.aabb?.grow(SNEEZE_RADIUS) ?: return
        for (entity in session.world.entities) {
            if (entity is Panda && entity.physics.aabb?.intersects(area) == true && entity.jumpsAtSneeze) entity.physics().addJumpVelocity()
        }
    }

    /** Client "can perform actions" (entity/mob-tick-gaps 11). */
    val canPerformActions: Boolean get() = !isOnBack && !isRolling && !isSitting && eatTimer <= 0 && !isScared

    /** Whether a sneeze nearby makes this panda jump (entity/mob-tick-gaps 10). */
    val jumpsAtSneeze: Boolean get() = !isBaby && physics.onGround && physics.submersion.waterSurface == null && canPerformActions

    private fun eatParticles() {
        random.nextInt(2)
        entitySound(EAT, 1.0f, (random.nextFloat() - random.nextFloat()) * 0.2f + 1.0f)
        val stack = equipment[EquipmentSlots.MAIN_HAND] ?: return
        val data = itemData(stack)
        val position = physics.position
        val rotation = physics.rotation
        repeat(6) {
            var velocity = Vec3d((random.nextFloat() - 0.5) * 0.1, random.nextFloat() * 0.1 + 0.1, (random.nextFloat() - 0.5) * 0.1)
            velocity = EntityAngles.rotateY(EntityAngles.rotateX(velocity, -rotation.pitch), -rotation.yaw)
            val offset = EntityAngles.rotateY(Vec3d((random.nextFloat() - 0.5) * 0.8, -random.nextFloat() * 0.6 - 0.3, 1.0 + (random.nextFloat() - 0.5) * 0.4), -bodyYaw)
            particle(EntityEffects.ITEM, Vec3d(position.x, position.y + eyeHeight + 1.0, position.z) + offset, velocity.plus(y = 0.05), data)
        }
    }

    /** Panda client tick (entity/mob-client-ticks 41). */
    override fun tick() {
        super.tick()
        if (isWorried) {
            if (session.world.thundering && !inWater) {
                setPandaFlag(0x08, true)
                eat(false)
            } else if (!isEating) {
                setPandaFlag(0x08, false)
            }
        }
        askForBambooTimer.let {
            if (it > 0) {
                if (it == 29 || it == 14) entitySound(CANT_BREED_SOUND, 1.0f, 1.0f)
                data[BAMBOO_ASK_TIMER_DATA] = it - 1
            }
        }
        if (isSneezing) {
            val counter = sneezeTimer + 1
            data[SNEEZE_TIMER_DATA] = counter
            if (counter == 1) entitySound(PRE_SNEEZE_SOUND, 1.0f, 1.0f)
            if (counter > 20) sneeze()
        }
        if (isRolling) {
            if (++rollCounter > 32) setPandaFlag(0x04, false)
        } else {
            rollCounter = 0
        }
        val sitting = isSitting
        if (sitting) physics.setRotation(physics.rotation.yaw, 0.0f)
        oldSitAmount = sitAmount
        sitAmount = step(sitAmount, sitting)
        val holding = equipment[EquipmentSlots.MAIN_HAND] != null
        if (!isEating && sitting && !isScared && holding && random.nextInt(80) == 1) eat(true) else if (!holding || !sitting) eat(false)
        val eating = eatTimer
        if (eating > 0) {
            if (eating % 5 == 0) eatParticles()
            data[EATING_TICKS_DATA] = eating + 1
        }
        oldOnBackAmount = onBackAmount
        onBackAmount = step(onBackAmount, isOnBack)
        oldRollAmount = rollAmount
        rollAmount = step(rollAmount, isRolling)
    }

    enum class Genes {
        NORMAL,
        LAZY,
        WORRIED,
        PLAYFUL,
        BROWN,
        WEAK,
        AGGRESSIVE,
        ;

        companion object : ValuesEnum<Genes> {
            override val VALUES: Array<Genes> = values()
            override val NAME_MAP: Map<String, Genes> = EnumUtil.getEnumValues(VALUES)
        }
    }

    companion object : EntityFactory<Panda> {
        private val SNEEZE = minecraft("sneeze")
        private val EAT = minecraft("entity.panda.eat")
        private val SNEEZE_SOUND = minecraft("entity.panda.sneeze")
        private val PRE_SNEEZE_SOUND = minecraft("entity.panda.pre_sneeze")
        private val CANT_BREED_SOUND = minecraft("entity.panda.cant_breed")
        private const val SNEEZE_RADIUS = 10.0
        override val identifier = minecraft("panda")
        private val BAMBOO_ASK_TIMER_DATA = EntityDataField("PANDA_UNHAPPY_TIMER")
        private val SNEEZE_TIMER_DATA = EntityDataField("PANDA_SNEEZE_TIMER")
        private val EATING_TICKS_DATA = EntityDataField("PANDA_EAT_TIMER")
        private val MAIN_GENE_DATA = EntityDataField("PANDA_MAIN_GENE")
        private val HIDDEN_GENE_DATA = EntityDataField("PANDA_HIDDEN_GENE", "PANDA_HIDDEN_GAME")
        private val FLAGS_DATA = EntityDataField("PANDA_FLAGS")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Panda {
            return Panda(session, entityType, data, position, rotation)
        }
    }
}
