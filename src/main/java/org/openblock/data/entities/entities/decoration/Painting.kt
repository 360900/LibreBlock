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
import org.openblock.data.direction.Directions
import org.openblock.data.entities.EntityRotation
import org.openblock.data.entities.data.EntityData
import org.openblock.data.entities.data.EntityDataField
import org.openblock.data.entities.entities.Entity
import org.openblock.data.entities.entities.SynchronizedEntityData
import org.openblock.data.registries.Motif
import org.openblock.data.registries.entities.EntityFactory
import org.openblock.data.registries.entities.EntityType
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.data.world.positions.BlockPosition
import org.openblock.data.world.positions.BlockPositionUtil.entityPosition
import org.openblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import org.openblock.protocol.network.session.play.PlaySession

class Painting(
    session: PlaySession,
    entityType: EntityType,
    data: EntityData,
    position: BlockPosition,
    @get:SynchronizedEntityData val direction: Directions,
    val fixedMotif: Motif?,
) : Entity(session, entityType, data, position.entityPosition, EntityRotation(0.0f, 0.0f)) {

    @get:SynchronizedEntityData
    val motif: Motif?
        get() = fixedMotif ?: data.get<Motif?>(MOTIF_DATA, null)

    companion object : EntityFactory<Painting> {
        override val identifier = minecraft("painting")
        private val MOTIF_DATA = EntityDataField("MOTIF", "MOTIVE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Painting {
            return Painting(session, entityType, data, position.blockPosition, Directions.NORTH, null)
        }
    }
}
