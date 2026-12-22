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
import org.libreblock.data.entities.EntityEffects.mutedSound
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.monster.Enderman
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.sqrt

class ThrownTrident(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractArrow(session, entityType, data, position, rotation) {
    override val waterDrag: Float get() = 0.99f
    var returnTicks = 0
        private set

    /** Loyalty return (entity/client-entities 43). */
    override fun tick() {
        val owner = owner
        val loyalty = loyaltyLevel.toInt()
        if (loyalty > 0 && owner != null && (inGroundTime > 4 || dealtDamage || noPhysics)) {
            if (owner.removed || (owner is LivingEntity && !owner.isAlive)) return discard()
            val eye = owner.physics.position.plus(y = owner.eyeHeight.toDouble())
            if (owner !is PlayerEntity && Vec3dUtil.distance2(eye, physics.position) < (owner.dimensions.x + 1.0).let { it * it }) return discard()
            noPhysics = true
            val delta = eye - physics.position
            physics.forceTeleport(physics.position.plus(y = delta.y * 0.015 * loyalty))
            val velocity = physics.velocity
            val length = sqrt(delta.length2())
            val pull = if (length == 0.0) Vec3d.EMPTY else delta / length * (0.05 * loyalty)
            velocity.put(Vec3d(velocity.x, velocity.y, velocity.z) * 0.95 + pull)
            returnTicks++
        }
        super.tick()
    }


    @get:SynchronizedEntityData
    val loyaltyLevel: Byte
        get() = data.get(TRIDENT_LOYALTY_LEVEL_DATA, 0.toByte())

    @get:SynchronizedEntityData
    val isEnchanted: Boolean
        get() = data.getBoolean(ENCHANTED_DATA, false)

    var dealtDamage = false
        private set

    /** Trident hits (entity/mob-client-ticks 6). */
    override fun arrowHits(start: Vec3d, delta: Vec3d) = if (dealtDamage) emptyList() else super.arrowHits(start, delta).take(1)

    override fun onHitEntity(entity: Entity) {
        dealtDamage = true
        if (entity !is Enderman) mutedSound()
    }

    override fun rendersAt(distance2: Double, viewScale: Double) = true

    companion object : EntityFactory<ThrownTrident> {
        override val identifier = minecraft("trident")
        private val TRIDENT_LOYALTY_LEVEL_DATA = EntityDataField("THROWN_TRIDENT_LOYALTY_LEVEL")
        private val ENCHANTED_DATA = EntityDataField("THROWN_TRIDENT_FOIL")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ThrownTrident {
            return ThrownTrident(session, entityType, data, position, rotation)
        }
    }
}
