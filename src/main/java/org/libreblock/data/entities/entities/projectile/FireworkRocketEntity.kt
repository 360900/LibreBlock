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
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Arms.Companion.opposite
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.BlockHit
import org.libreblock.data.entities.event.events.FireworkExplosionEvent
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.particle.types.FireworkParticles
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.VanillaMath.yawRad
import org.libreblock.physics.parts.elytra.ElytraPhysics.applyFireworkBoost
import org.libreblock.protocol.network.session.play.PlaySession

class FireworkRocketEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Projectile(session, entityType, data, position, rotation) {
    /** Event 17: the explosion of rendering/particles rule 99 (entity/combat-visuals 33). */
    override fun handleEvent(id: Int): Boolean {
        if (id != 17) return super.handleEvent(id)
        val position = physics.position
        val velocity = physics.velocity
        FireworkParticles.explode(session, position.x, position.y, position.z, velocity.x, velocity.y, velocity.z, FireworkExplosionEvent.explosions(fireworkItem), !isSilent)
        return true
    }

    var life = 0
        private set
    private var attached: LivingEntity? = null
    private var resolved = false

    /** Firework rocket client tick (entity/client-entities 45). */
    override fun tick() {
        baseTickFire()
        val physics = physics
        val velocity = physics.velocity
        val id = _attachedEntity
        if (id != null && !resolved) {
            attached = session.world.entities[id] as? LivingEntity
            resolved = true
        }
        val unresolvedVelocity = if (id != null && attached == null) Vec3d(velocity) else null
        physics.tickFluids()
        val hit: Hit?
        if (id != null) {
            attached?.let {
                val gliding = it.isFlyingWithElytra
                if (gliding) it.physics.applyFireworkBoost()
                val position = it.physics.position
                physics.forceTeleport(if (gliding && it is PlayerEntity) position + handOffset(it) else position)
                velocity.put(Vec3d(it.physics.velocity.x, it.physics.velocity.y, it.physics.velocity.z))
            }
            hit = hitTest(Vec3d(velocity.x, velocity.y, velocity.z))
        } else {
            if (!isShotAtAngle) {
                val horizontal = if (physics.horizontalCollision) 1.0 else 1.15
                velocity.put(Vec3d(velocity.x * horizontal, velocity.y + 0.04, velocity.z * horizontal))
            }
            val motion = Vec3d(velocity.x, velocity.y, velocity.z)
            hit = hitTest(motion)
            physics.move(motion)
            velocity.put(motion)
        }
        handleHit(hit)
        unresolvedVelocity?.let { velocity.put(it) }
        val motion = Vec3d(velocity.x, velocity.y, velocity.z)
        physics.forceSetRotation(ProjectileMotion.ruleA(motion, physics.oldRotation))
        life++
        val x = random.nextGaussian() * 0.05
        val z = random.nextGaussian() * 0.05
        particle(FIREWORK, physics.position, Vec3d(x, -motion.y * 0.5, z))
    }

    private fun handOffset(player: PlayerEntity): Vec3d {
        val equipment = player.equipment
        val offHand = equipment[EquipmentSlots.OFF_HAND]?.item?.identifier == identifier && equipment[EquipmentSlots.MAIN_HAND]?.item?.identifier != identifier
        val arm = if (offHand) player.mainArm.opposite else player.mainArm
        val angle = if (arm == Arms.RIGHT) 80.0f else -80.0f
        val yaw = (player.physics.rotation.yaw + angle).yawRad
        return Vec3d(-0.5 * VanillaMath.sin(yaw), 0.0, 0.5 * VanillaMath.cos(yaw))
    }

    @get:SynchronizedEntityData
    val fireworkItem: ItemStack?
        get() = if (data.has(ITEM_DATA)) data.get<ItemStack?>(ITEM_DATA, null) else defaultItem

    private val defaultItem: ItemStack?
        get() = session.registries.item[minecraft("firework_rocket")]?.let { ItemStackUtil.of(it) }

    @get:SynchronizedEntityData
    var _attachedEntity: Int?
        get() = data.get(ATTACHED_ENTITY_DATA, null)
        set(attachedEntity) {}

    val attachedEntity: Entity?
        get() = session.world.entities[_attachedEntity]

    @get:SynchronizedEntityData
    val isShotAtAngle: Boolean
        get() = data.getBoolean(SHOT_AT_ANGLE_DATA, false)

    override fun onAttack(attacker: Entity): Boolean = false

    /** Block hit: entity inside, then the block hook (entity/mob-client-ticks 8). */
    override fun onHitBlock(hit: BlockHit) {
        hit.block?.let { position -> session.world[position]?.let { (it.block as? EntityCollisionHandler)?.onEntityCollision(this, physics, position, it) } }
        super.onHitBlock(hit)
    }

    override fun rendersAt(distance2: Double, viewScale: Double) = _attachedEntity == null && distance2 < 4096.0

    companion object : EntityFactory<FireworkRocketEntity> {
        private val FIREWORK = minecraft("firework")
        override val identifier = minecraft("firework_rocket")
        val ITEM_DATA = EntityDataField("FIREWORK_ROCKET_ENTITY_ITEM")
        val ATTACHED_ENTITY_DATA = EntityDataField("FIREWORK_ROCKET_ENTITY_ATTACHED_ENTITY")
        private val SHOT_AT_ANGLE_DATA = EntityDataField("FIREWORK_ROCKET_ENTITY_SHOT_AT_ANGLE")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): FireworkRocketEntity {
            return FireworkRocketEntity(session, entityType, data, position, rotation)
        }
    }
}
