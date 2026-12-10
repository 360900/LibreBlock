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
package org.libreblock.data.entities.entities.monster

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animal.AbstractGolem
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

class Shulker(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractGolem(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val attachmentFace: Directions
        get() = data.get(ATTACH_FACE_DATA, Directions.DOWN)

    @get:SynchronizedEntityData
    val attachmentPosition: BlockPosition?
        get() = data.get(ATTACH_POSITION_DATA, null)

    @get:SynchronizedEntityData
    val peek: Byte
        get() = data.get(PEEK_DATA, 0x00.toByte())

    @get:SynchronizedEntityData
    val color: RGBColor
        get() {
            val id = data.get(COLOR_DATA, 16)
            if (id < 0) return DyeColors.WHITE.rgb
            return DyeColors.VALUES.getOrNull(id)?.rgb ?: DyeColors.PURPLE.rgb
        }


    companion object : EntityFactory<Shulker> {
        override val identifier = minecraft("shulker")
        private val ATTACH_FACE_DATA = EntityDataField("SHULKER_ATTACH_FACE")
        private val ATTACH_POSITION_DATA = EntityDataField("SHULKER_ATTACHMENT_POSITION")
        private val PEEK_DATA = EntityDataField("SHULKER_PEEK")
        private val COLOR_DATA = EntityDataField("SHULKER_COLOR")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Shulker {
            return Shulker(session, entityType, data, position, rotation)
        }
    }
}
