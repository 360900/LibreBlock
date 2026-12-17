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
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

@Deprecated("TODO")
class BlockDisplayEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : DisplayEntity(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val blockState: BlockState?
        get() = when (val state = data.get<Any?>(BLOCK_STATE, null)) {
            is BlockState -> state // the metadata decoder resolves the registry id
            is Int -> session.registries.blockState.getOrNull(state)
            else -> null
        }

    @Volatile var shownBlockState: BlockState? = null
        private set

    init {
        shownBlockState = blockState
        observeContent(BLOCK_STATE)
    }

    override fun updateContent() {
        shownBlockState = blockState
    }

    companion object : EntityFactory<BlockDisplayEntity> {
        override val identifier = minecraft("block_display")
        private val BLOCK_STATE = EntityDataField("BLOCK_STATE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): BlockDisplayEntity {
            return BlockDisplayEntity(session, entityType, data, position, rotation)
        }
    }
}
