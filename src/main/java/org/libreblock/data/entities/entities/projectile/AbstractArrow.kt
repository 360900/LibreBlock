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
package org.libreblock.data.entities.entities.projectile

import org.libreblock.data.entities.entities.EntityDistanceGates
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.entities.EntityEffects.mutedSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.monster.Enderman
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.BlockHit
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.bubbles
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.clip
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.inWater
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.sign

abstract class AbstractArrow(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Projectile(session, entityType, data, position, rotation) {

    private fun getAbstractArrowFlag(bitMask: Int): Boolean {
        return data.getBitMask(FLAGS_DATA, bitMask, 0x00)
    }

    @get:SynchronizedEntityData
    val isCritical: Boolean
        get() = getAbstractArrowFlag(0x01)

    @get:SynchronizedEntityData
    val isNoClip: Boolean
        get() = getAbstractArrowFlag(0x02)

    @get:SynchronizedEntityData
    val piercingLevel: Byte
        get() = data.get(PIERCE_LEVEL_DATA, 0)

    @get:SynchronizedEntityData
    val isInGround: Boolean
        get() = data.getBoolean(IN_GROUND_DATA, false)

    @get:SynchronizedEntityData
    val ownerUUID: UUID?
        get() = data.get(OWNER_DATA, null)


    override fun onAttack(attacker: Entity): Boolean {
        return false
    }

    var inGround = false
    var shake = 0
    var inGroundTime = 0
        private set
    var life = 0
        private set
    var critical = false
    var pierce = 0
    private var ticked = false
    protected open val waterDrag: Float get() = 0.6f

    init {
        data.observe<Any>(FLAGS_DATA) { critical = isCritical; noPhysics = isNoClip }
        data.observe<Any>(PIERCE_LEVEL_DATA) { pierce = piercingLevel.toInt() }
        data.observe<Boolean>(IN_GROUND_DATA) {
            val value = it == true
            if (value && ticked && shake <= 0) shake = SHAKE
            inGround = value
        }
    }

    override fun setVelocityFromPacket(velocity: Vec3d) {
        super.setVelocityFromPacket(velocity)
        life = 0
        if (velocity.length2() > 0.0) inGround = false
    }

    private fun isInsideBlock(): Boolean {
        val position = physics.position
        val block = BlockPosition(position.x.floor.clampX(), position.y.floor.clampY(), position.z.floor.clampZ())
        val state = session.world[block] ?: return false
        val area = AABB(block.x.toDouble(), block.y.toDouble(), block.z.toDouble(), block.x + 1.0, block.y + 1.0, block.z + 1.0)
        val shape = WorldIterator(area, session.world).getCollisionShape(block, state, EntityCollisionContext(this, aabb = area)) ?: return false
        return (shape + block).raycast(position, Vec3d(0.0, 1.0, 0.0))?.inside == true
    }

    /** Arrow and trident client tick (entity/client-entities 42). */
    override fun tick() {
        val physics = physics
        val velocity = physics.velocity
        val start = physics.position
        val motion = Vec3d(velocity.x, velocity.y, velocity.z)
        if (!noPhysics && isInsideBlock()) {
            velocity.clear()
            inGround = true
        }
        if (shake > 0) shake--
        if (inGround && !noPhysics) {
            inGroundTime++
            physics.checkBlockCollisions()
        } else {
            inGroundTime = 0
            val water = inWater
            if (water) {
                velocity *= waterDrag.toDouble()
                bubbles(start, Vec3d(velocity.x, velocity.y, velocity.z))
            }
            if (critical) for (i in 0 until 4) particle(CRIT, start + motion * (i / 4.0), Vec3d(-motion.x, -motion.y + 0.2, -motion.z))
            physics.forceSetRotation(if (noPhysics) ProjectileMotion.ruleA(motion, physics.rotation, (atan2(-motion.x, -motion.z) * (180.0 / PI)).toFloat()) else ProjectileMotion.ruleA(motion, physics.rotation))
            checkLeftOwner(motion)
            if (noPhysics) {
                physics.forceTeleport(start + motion)
                physics.checkBlockCollisions()
            } else {
                stepMove(motion)
            }
            if (!water) velocity *= AIR_DRAG
            if (!noPhysics && !inGround && hasGravity) velocity.y -= GRAVITY
            baseTickFire()
            physics.tickFluids()
        }
        ticked = true
    }

    private val pierced = HashSet<Int>()
    private var stepMotion = Vec3d.EMPTY

    override val bouncesOnBorder: Boolean get() = true
    protected open val damageType get() = minecraft("arrow")

    override fun canHit(entity: Entity): Boolean {
        val owner = owner
        if (entity is PlayerEntity && owner is PlayerEntity && !owner.canHarm(entity)) return false
        return entity.id !in pierced && super.canHit(entity)
    }

    protected open fun arrowHits(start: Vec3d, delta: Vec3d) = entityHits(start, delta, true)

    /** Multi-entity step move (entity/mob-client-ticks 5). */
    private fun stepMove(motion: Vec3d) {
        stepMotion = motion
        val block = clip(motion)
        val end = block?.position ?: (physics.position + motion)
        while (!removed) {
            val start = physics.position
            val hits = arrowHits(start, end - start)
            physics.forceTeleport(hits.firstOrNull()?.position ?: end)
            physics.checkBlockCollisions()
            if (hits.isEmpty()) {
                if (block != null) handleHit(Hit(block.position, block, null))
                return
            }
            var deflected = false
            for (hit in hits) {
                if (removed || deflected) break
                deflected = handleHit(Hit(hit.position, null, hit.entity))
            }
            if (pierce <= 0 || deflected) return
        }
    }

    /** Entity hit (entity/mob-client-ticks 5). */
    override fun onHitEntity(entity: Entity) {
        val damage = ceil((physics.velocity.length().toFloat() * BASE_DAMAGE).coerceIn(0.0, Int.MAX_VALUE.toDouble())).toInt()
        if (pierce > 0) {
            if (pierced.size >= pierce + 1) return discard()
            entity.id?.let { pierced += it }
        }
        if (critical) random.nextInt(damage / 2 + 2)
        (owner as? LivingEntity)?.lastHurtMob = entity
        val burning = entity.burningTime
        if (showsFire) {
            entity.ignite(BURNING_HIT)
            entity.data[Entity.TICKS_FROZEN_DATA] = 0
        }
        if (!ProjectileMotion.hurts(entity, owner, ProjectileMotion.source(session, damageType, owner, this))) {
            if (entity !is Enderman) entity.burningTime = burning
            return
        }
        random.nextFloat()
        mutedSound()
        if (pierce <= 0) discard()
    }

    override fun onHitBlock(hit: BlockHit) {
        super.onHitBlock(hit)
        onBlockHit(stepMotion)
    }

    /** Non-self movement (entity/mob-client-ticks 5). */
    override fun createPhysics() = object : EntityPhysics<AbstractArrow>(this@AbstractArrow) {
        override fun getGravity(vertical: Double) = if (hasGravity) GRAVITY else 0.0
        override fun getVerticalDrag() = AIR_DRAG

        override fun moveEndEffects() = unstick()
    }

    private fun unstick() {
        val position = physics.position
        if (!inGround || !session.world.isSpaceEmpty(this, AABB(position - 0.06, position + 0.06))) return
        inGround = false
        val velocity = physics.velocity
        velocity.put(Vec3d(velocity.x * (random.nextFloat() * 0.2f), velocity.y * (random.nextFloat() * 0.2f), velocity.z * (random.nextFloat() * 0.2f)))
        life = 0
    }

    /** Render distance rule (entity/mob-client-ticks 5). */
    override fun rendersAt(distance2: Double, viewScale: Double) = EntityDistanceGates.far(distance2, averageEdge, viewScale)

    /** A block hit (entity/client-entities 42). */
    fun onBlockHit(motion: Vec3d) {
        physics.forceTeleport(physics.position - Vec3d(sign(motion.x), sign(motion.y), sign(motion.z)) * HIT_OFFSET)
        physics.velocity.clear()
        hitPitch(random.nextFloat())
        mutedSound()
        inGround = true
        shake = SHAKE
        critical = false
        pierce = 0
    }

    companion object {
        const val SHAKE = 7
        const val GRAVITY = 0.05
        const val BASE_DAMAGE = 2.0
        const val BURNING_HIT = 100
        val AIR_DRAG = 0.99f.toDouble()
        val HIT_OFFSET = 0.05f.toDouble()
        val CRIT = minecraft("crit")

        /** The pitch of a block hit sound, from one float of the entity random. */
        fun hitPitch(value: Float) = 1.2f / (value * 0.2f + 0.9f)

        private val FLAGS_DATA = EntityDataField("ABSTRACT_ARROW_FLAGS")
        private val PIERCE_LEVEL_DATA = EntityDataField("ABSTRACT_ARROW_PIERCE_LEVEL")
        private val IN_GROUND_DATA = EntityDataField("ABSTRACT_ARROW_IN_GROUND")
        private val OWNER_DATA = EntityDataField("ABSTRACT_ARROW_OWNER_UUID")
    }
}
