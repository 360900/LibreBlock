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
package org.libreblock.data.entities.entities.animal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.entities.leash.QuadLeash
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.entities.living.animal.HappyGhastPhysics
import org.libreblock.protocol.network.session.play.PlaySession

class HappyGhast(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    override val ambientSoundInterval: Int get() = if (attachment.passengers.isEmpty()) super.ambientSoundInterval else 720
    override val leashOffset: Vec3d get() = Vec3d.EMPTY
    override val quadHolder: QuadLeash get() = QuadLeash.HAPPY_GHAST

    override fun turnBody(target: Float) {
        if (attachment.passengers.isNotEmpty()) {
            setHeadRotation(physics.rotation.yaw)
            bodyYaw = physics.headYaw
        }
        super.turnBody(target)
    }


    override val hasGravity: Boolean get() = false

    val isHarnessed: Boolean
        get() = VehicleEquipment.hasValidBodyItem(this)

    override val primaryPassenger: Entity?
        get() {
            if (health <= 0.0 || isBaby || staysStill || !isHarnessed) return null
            return attachment.firstPassenger as? PlayerEntity
        }

    override fun isCollidableWith(other: Entity?): Boolean {
        if (health <= 0.0 || isBaby) return false
        if (other == null || other === this) return false
        if (attachment.hasIndirectPassenger(other) || other.attachment.hasIndirectPassenger(this)) return false
        if (staysStill) return true
        if (other is HappyGhast && attachment.passengers.isNotEmpty()) return true
        if (other is PlayerEntity) {
            val box = physics.aabb ?: return false
            if (other.physics.position.y >= box.max.y) return true
        }
        return false
    }

    @get:SynchronizedEntityData
    val isLeashHolder: Boolean
        get() = data.getBoolean(LEASH_HOLDER_DATA, false)

    @get:SynchronizedEntityData
    var staysStill: Boolean
        get() = data.getBoolean(STAYS_STILL_DATA, false)
        set(value) {
            data[STAYS_STILL_DATA] = value
        }

    override fun createPhysics() = HappyGhastPhysics(this)

    override fun physics(): HappyGhastPhysics = super.physics() as HappyGhastPhysics

    companion object : EntityFactory<HappyGhast> {
        override val identifier = minecraft("happy_ghast")
        private val LEASH_HOLDER_DATA = EntityDataField("HAPPY_GHAST_IS_LEASH_HOLDER")
        val STAYS_STILL_DATA = EntityDataField("HAPPY_GHAST_STAYS_STILL")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): HappyGhast {
            return HappyGhast(session, entityType, data, position, rotation)
        }
    }
}
