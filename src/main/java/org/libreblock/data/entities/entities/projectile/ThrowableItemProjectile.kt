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
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession

abstract class ThrowableItemProjectile(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : ThrowableProjectile(session, entityType, data, position, rotation) {

    abstract val defaultItemType: ResourceLocation

    var itemExplicitlyEmpty = false
        private set

    override fun init() {
        super.init()
        data.observe<ItemStack>(ITEM_DATA) { value ->
            itemExplicitlyEmpty = (value == null)
        }
    }

    @get:SynchronizedEntityData
    open val item: ItemStack? get() = if (itemExplicitlyEmpty) null else data.get(ITEM_DATA, defaultItem)
    open val defaultItem get() = session.registries.item[defaultItemType]?.let { ItemStackUtil.of(it) }


    companion object {
        val ITEM_DATA = EntityDataField("THROWABLE_ITEM_PROJECTILE_ITEM")
    }
}
