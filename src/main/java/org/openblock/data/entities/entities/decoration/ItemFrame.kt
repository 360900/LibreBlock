/*
 * OpenBlock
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
package org.openblock.data.entities.entities.decoration

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.openblock.camera.target.targets.EntityTarget
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.direction.Directions
import org.openblock.data.entities.EntityRotation
import org.openblock.data.entities.data.EntityData
import org.openblock.data.entities.data.EntityDataField
import org.openblock.data.entities.entities.SynchronizedEntityData
import org.openblock.data.entities.wawla.EntityWawlaProvider
import org.openblock.data.registries.entities.EntityFactory
import org.openblock.data.registries.entities.EntityType
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.data.text.ChatComponent
import org.openblock.data.text.TextComponent
import org.openblock.protocol.network.session.play.PlaySession

open class ItemFrame(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : HangingEntity(session, entityType, data, position, rotation), EntityWawlaProvider {

    @get:SynchronizedEntityData
    val item: ItemStack?
        get() = data.get(ITEM_DATA, null)

    @get:SynchronizedEntityData
    val itemRotation: Int
        get() = data.get(ROTATION_DATA, 0)

    @get:SynchronizedEntityData
    var facing: Directions = Directions.NORTH


    override fun setObjectData(data: Int) {
        facing = Directions[data]
    }

    override fun getWawlaInformation(session: PlaySession, target: EntityTarget): ChatComponent {
        return TextComponent("Item: $item")
    }

    companion object : EntityFactory<ItemFrame> {
        override val identifier = minecraft("item_frame")
        private val ITEM_DATA = EntityDataField("ITEM_FRAME_ITEM")
        private val ROTATION_DATA = EntityDataField("ITEM_FRAME_ROTATION")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ItemFrame {
            return ItemFrame(session, entityType, data, position, rotation)
        }
    }
}
