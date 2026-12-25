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
import org.libreblock.camera.target.TargetHandler
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.BlockHit
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.EntityHit
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.blockHook
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.clip
import org.libreblock.data.entities.entities.projectile.ProjectileMotion.segment
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.gui.rendering.particle.ParticleWorld
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession

abstract class Projectile(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    override val simulatedEverywhere: Boolean get() = true

    @get:SynchronizedEntityData
    var owner: Entity? = null

    override fun onAttack(attacker: Entity): Boolean = false

    override fun setObjectData(data: Int) {
        owner = session.world.entities[data]
    }

    class Hit(val position: Vec3d, val block: BlockHit?, val entity: Entity?)

    var lastDeflectedBy: Entity? = null
        private set
    private var leftOwner = false
    protected open val bouncesOnBorder: Boolean get() = false
    val hitMargin: Float get() = ProjectileMotion.hitMargin(age)

    /** Client deflect hook (entity/mob-client-ticks 2). */
    open fun deflect() = true

    protected open fun onHitEntity(entity: Entity) = Unit

    protected open fun onHitBlock(hit: BlockHit) = blockHook(hit)

    private fun stackIntersects(entity: Entity, area: AABB): Boolean = entity.physics.aabb?.intersects(area) == true || entity.attachment.passengerList.any { stackIntersects(it, area) }

    /** Left owner check (entity/client-entities 39). */
    protected fun checkLeftOwner(motion: Vec3d) {
        if (leftOwner) return
        val owner = owner
        val area = physics.aabb?.extend(motion)?.grow(1.0)
        leftOwner = owner == null || area == null || !stackIntersects(owner.attachment.getRootVehicle() ?: owner, area)
    }

    protected open fun canHit(entity: Entity): Boolean {
        if (entity === this || entity.removed) return false
        if (entity is PlayerEntity) {
            if (entity.gamemode == Gamemodes.SPECTATOR || !entity.isAlive) return false
        } else if (!TargetHandler.canBeHitByProjectile(entity) || entity is LivingEntity && !entity.isAlive) {
            return false
        }
        val owner = owner ?: return true
        return leftOwner || (entity.attachment.getRootVehicle() ?: entity) !== (owner.attachment.getRootVehicle() ?: owner)
    }

    /** Entity hits along [delta] (entity/mob-client-ticks 1); [exact] is the arrow test of rule 5. */
    protected fun entityHits(start: Vec3d, delta: Vec3d, exact: Boolean = false): List<EntityHit> {
        val area = physics.aabb?.extend(delta)?.grow(1.0) ?: return emptyList()
        val margin = hitMargin.toDouble()
        val hits = ArrayList<EntityHit>()
        val entities = session.world.entities
        fun test(entity: Entity) {
            val box = entity.physics.aabb ?: return
            if (!box.intersects(area) || !canHit(entity)) return
            val position = when {
                !exact -> box.grow(margin).segment(start, delta)
                margin <= 0.0 -> box.segment(start, delta)
                else -> box.segment(start, delta) ?: box.grow(margin).segment(start, delta)?.takeIf { clip((box.min + box.max) * 0.5 - it, it, false) == null }
            }
            hits += EntityHit(entity, position ?: return)
        }
        for (entity in entities.intersecting(area, TargetHandler::hittableType)) test(entity)
        for (entity in entities.dragonParts) test(entity)
        hits.sortBy { Vec3dUtil.distance2(start, if (exact) it.entity.physics.position else it.position) }
        return hits
    }

    /** Hit test along [motion] (entity/mob-client-ticks 1). */
    protected fun hitTest(motion: Vec3d): Hit? {
        checkLeftOwner(motion)
        val start = physics.position
        val block = clip(motion)
        entityHits(start, block?.let { it.position - start } ?: motion).firstOrNull()?.let { return Hit(it.position, null, it.entity) }
        return block?.let { Hit(it.position, it, null) }
    }

    /** Deflection and hit dispatch (entity/mob-client-ticks 2); true when deflected. */
    protected fun handleHit(hit: Hit?): Boolean {
        val entity = hit?.entity
        if (entity != null) {
            if (entity.deflects(this)) {
                if (entity !== lastDeflectedBy && deflect()) lastDeflectedBy = entity
                return true
            }
            onHitEntity(entity)
            return false
        }
        val block = hit?.block ?: return false
        if (block.border && bouncesOnBorder && deflect()) return true
        if (!block.border && ParticleWorld.isAir(block.block?.let { session.world[it] })) return false
        onHitBlock(block)
        return false
    }
}
