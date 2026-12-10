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
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class FireworkRocketEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Projectile(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val fireworkItem: ItemStack?
        get() = data.get(ITEM_DATA, defaultItem)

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

    companion object : EntityFactory<FireworkRocketEntity> {
        override val identifier = minecraft("firework_rocket")
        private val ITEM_DATA = EntityDataField("FIREWORK_ROCKET_ENTITY_ITEM")
        private val ATTACHED_ENTITY_DATA = EntityDataField("FIREWORK_ROCKET_ENTITY_ATTACHED_ENTITY")
        private val SHOT_AT_ANGLE_DATA = EntityDataField("FIREWORK_ROCKET_ENTITY_SHOT_AT_ANGLE")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): FireworkRocketEntity {
            return FireworkRocketEntity(session, entityType, data, position, rotation)
        }
    }
}
