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
package org.libreblock.data.entities.entities.animal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.protocol.network.session.play.PlaySession

class Sheep(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    var eatAnimation = 0
        private set

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            10 -> eatAnimation = 40
            else -> return super.handleEvent(id)
        }
        return true
    }



    @get:SynchronizedEntityData
    val color: RGBColor
        get() = DyeColors.VALUES.getOrNull(data.get(FLAGS_DATA, 0x00) and 0x0F)?.rgb ?: DyeColors.WHITE.rgb

    /** The wool dye (bits 0 to 3 of the flags). */
    @get:SynchronizedEntityData
    val woolDye: DyeColors
        get() = DyeColors.VALUES.getOrNull(data.get(FLAGS_DATA, 0x00) and 0x0F) ?: DyeColors.WHITE

    @get:SynchronizedEntityData
    val isSheared: Boolean
        get() = data.getBitMask(FLAGS_DATA, 0x10, 0x00)


    companion object : EntityFactory<Sheep> {
        override val identifier = minecraft("sheep")
        private val FLAGS_DATA = EntityDataField("SHEEP_FLAGS")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Sheep {
            return Sheep(session, entityType, data, position, rotation)
        }
    }
}
