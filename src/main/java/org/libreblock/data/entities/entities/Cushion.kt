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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.protocol.network.session.play.PlaySession

class Cushion(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val dye: DyeColors
        get() = DyeColors.VALUES.getOrNull(data.get(DYE_COLOR_DATA, 0)) ?: DyeColors.WHITE

    @get:SynchronizedEntityData
    val color: RGBColor
        get() = dye.rgb

    /** physics/vehicles 41. */
    override fun passengerPoint(index: Int) = Vec3d(0.0, 0.25, 0.0)

    companion object : EntityFactory<Cushion> {
        override val identifier = minecraft("cushion")
        private val DYE_COLOR_DATA = EntityDataField("CUSHION_DYE_COLOR")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Cushion {
            return Cushion(session, entityType, data, position, rotation)
        }
    }
}
