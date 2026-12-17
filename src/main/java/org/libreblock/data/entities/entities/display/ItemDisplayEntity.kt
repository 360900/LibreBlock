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
package org.libreblock.data.entities.entities.display

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

@Deprecated("TODO")
class ItemDisplayEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : DisplayEntity(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val item: ItemStack?
        get() = data.get(ITEM, null)

    @get:SynchronizedEntityData
    val displayContext: Int
        get() = data.get(ITEM_DISPLAY, 0.toByte()).toInt().takeIf { it in 0..9 } ?: 0

    @Volatile var shownItem: ItemStack? = null
        private set
    @Volatile var shownDisplayContext: Int = 0
        private set

    init {
        shownItem = item
        shownDisplayContext = displayContext
        observeContent(ITEM)
        observeContent(ITEM_DISPLAY)
    }

    override fun updateContent() {
        shownItem = item
        shownDisplayContext = displayContext
    }

    companion object : EntityFactory<ItemDisplayEntity> {
        override val identifier = minecraft("item_display")
        private val ITEM = EntityDataField("ITEM")
        private val ITEM_DISPLAY = EntityDataField("ITEM_DISPLAY")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ItemDisplayEntity {
            return ItemDisplayEntity(session, entityType, data, position, rotation)
        }
    }
}
