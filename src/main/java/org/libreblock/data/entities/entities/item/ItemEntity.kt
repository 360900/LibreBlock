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
package org.libreblock.data.entities.entities.item

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.entities.item.ItemEntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession

class ItemEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    override val isSimulated: Boolean get() = true

    @get:SynchronizedEntityData
    val stack: ItemStack? by data(ITEM_DATA, null)

    init {
        data.observe<ItemStack>(ITEM_DATA) { if (it == null) discard() }
    }


    override fun onAttack(attacker: Entity): Boolean {
        return false
    }

    override fun createPhysics() = ItemEntityPhysics(this)

    companion object : EntityFactory<ItemEntity> {
        override val identifier = minecraft("item")
        val ITEM_DATA = EntityDataField("ITEM_ITEM")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ItemEntity {
            return ItemEntity(session, entityType, data, position, rotation)
        }
    }
}
