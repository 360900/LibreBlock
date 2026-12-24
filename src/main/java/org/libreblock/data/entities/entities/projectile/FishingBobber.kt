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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.BlockHit
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.entities.interpolation.LinearInterpolator
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt

class FishingBobber(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Projectile(session, entityType, data, position, rotation) {
    override fun handleEvent(id: Int): Boolean {
        when (id) {
            31 -> {
                val hooked = hooked ?: return true
                val owner = owner ?: return true
                if (hooked.isSimulated) hooked.physics.velocity += (owner.physics.position - physics.position) * 0.1
            }

            else -> return super.handleEvent(id)
        }
        return true
    }

    override fun createInterpolator(): EntityInterpolator = LinearInterpolator(this)

    override fun createPhysics() = object : EntityPhysics<FishingBobber>(this@FishingBobber) {
        override fun getGravity(vertical: Double) = if (hasGravity) GRAVITY else 0.0
    }

    override fun canSpawn() = owner is PlayerEntity

    override fun setObjectData(data: Int) {
        super.setObjectData(data)
        owner.nullCast<PlayerEntity>()?.fishing = this
    }

    override fun onRemove() {
        owner.nullCast<PlayerEntity>()?.let { if (it.fishing === this) it.fishing = null }
    }

    @get:SynchronizedEntityData
    val hookedEntityId: Int?
        get() = data.get(HOOKED_ENTITY_DATA, null)

    @get:SynchronizedEntityData
    val isCatchable: Boolean
        get() = data.getBoolean(CATCHABLE_DATA, false)

    enum class States {
        FLYING,
        HOOKED_IN_ENTITY,
        BOBBING,
    }

    var state = States.FLYING
        private set
    var hooked: Entity? = null
        private set
    private val synchronized = java.util.Random(0L)
    private var biting = false
    var outOfWaterTime = 0
        private set
    private var groundLife = 0

    init {
        data.observe<Int>(HOOKED_ENTITY_DATA) { hooked = it?.takeIf { it > 0 }?.let { id -> session.world.entities[id - 1] } }
        data.observe<Boolean>(CATCHABLE_DATA) {
            val value = it == true
            if (value && !biting) physics.velocity.y = (-0.4f * (0.6f + 0.4f * synchronized.nextFloat())).toDouble()
            biting = value
        }
    }

    private fun liquidHeight(): Float {
        val position = physics.position
        val block = BlockPosition(position.x.floor.clampX(), position.y.floor.clampY(), position.z.floor.clampZ())
        val state = session.world[block] ?: return 0.0f
        val water = session.registries.fluid[WaterFluid] ?: return 0.0f
        if (!water.matches(state)) return 0.0f
        return water.cellHeight(state, session.world[block + Directions.UP])
    }

    /** Fishing hook client tick (entity/client-entities 44). */
    override fun tick() {
        val physics = physics
        val velocity = physics.velocity
        physics.tickFluids()
        baseTickFire()
        if (owner !is PlayerEntity) return discard()
        if (physics.onGround) {
            if (++groundLife >= 1200) return discard()
        } else {
            groundLife = 0
        }
        val height = liquidHeight()
        val water = height > 0.0f
        when (state) {
            States.FLYING -> {
                if (hooked != null) {
                    velocity.clear()
                    state = States.HOOKED_IN_ENTITY
                    return
                }
                if (water) {
                    velocity.put(Vec3d(velocity.x * 0.3, velocity.y * 0.2, velocity.z * 0.3))
                    state = States.BOBBING
                    return
                }
                handleHit(hitTest(Vec3d(velocity.x, velocity.y, velocity.z)))
            }

            States.HOOKED_IN_ENTITY -> {
                val hooked = hooked ?: return
                if (!hooked.removed && (hooked !is LivingEntity || hooked.isAlive) && (hooked !is PlayerEntity || hooked.gamemode != Gamemodes.SPECTATOR)) {
                    physics.forceTeleport(hooked.physics.position.plus(y = 0.8 * hooked.dimensions.y))
                } else {
                    this.hooked = null
                    data[HOOKED_ENTITY_DATA] = 0
                    state = States.FLYING
                }
                return
            }

            States.BOBBING -> {
                val position = physics.position
                var force = position.y + velocity.y - position.y.floor - height
                if (abs(force) < 0.01) force += sign(force) * 0.1
                velocity.put(Vec3d(velocity.x * 0.9, velocity.y - force * random.nextFloat() * 0.2, velocity.z * 0.9))
                if (water) {
                    outOfWaterTime = maxOf(0, outOfWaterTime - 1)
                    if (biting) {
                        synchronized.setSeed((uuid?.leastSignificantBits ?: 0L) xor session.world.time.age)
                        velocity.y += -0.1 * synchronized.nextFloat() * synchronized.nextFloat()
                    }
                } else {
                    outOfWaterTime = minOf(10, outOfWaterTime + 1)
                }
            }
        }
        if (height <= 0.0f && !physics.onGround && hooked == null && hasGravity) velocity.y -= GRAVITY
        physics.move(Vec3d(velocity.x, velocity.y, velocity.z))
        physics.forceSetRotation(ProjectileMotion.ruleA(Vec3d(velocity.x, velocity.y, velocity.z), physics.oldRotation))
        if (state == States.FLYING && (physics.onGround || physics.horizontalCollision)) velocity.clear()
        velocity *= 0.92
        physics.forceTeleport(physics.position)
    }


    override val bouncesOnBorder: Boolean get() = true

    override fun canHit(entity: Entity) = super.canHit(entity) || entity is ItemEntity && !entity.removed

    /** Block hit (entity/mob-client-ticks 9). */
    override fun onHitBlock(hit: BlockHit) {
        super.onHitBlock(hit)
        val velocity = physics.velocity
        val length = velocity.length()
        if (length > 0.0) velocity *= sqrt(Vec3dUtil.distance2(physics.position, hit.position)) / length
    }

    override fun rendersAt(distance2: Double, viewScale: Double) = distance2 < 4096.0

    companion object : EntityFactory<FishingBobber> {
        override val identifier = minecraft("fishing_bobber")
        val HOOKED_ENTITY_DATA = EntityDataField("FISHING_HOOK_HOOKED_ENTITY")
        private val CATCHABLE_DATA = EntityDataField("FISHING_HOOK_CATCHABLE")
        val GRAVITY = 0.03f.toDouble()

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): FishingBobber {
            return FishingBobber(session, entityType, data, position, rotation)
        }
    }
}
