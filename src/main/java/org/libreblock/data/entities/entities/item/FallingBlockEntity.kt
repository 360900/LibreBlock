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
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.air.AirBlock
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import org.libreblock.physics.entities.item.FallingBlockPhysics
import org.libreblock.protocol.network.session.play.PlaySession

class FallingBlockEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    override val simulatedEverywhere: Boolean get() = true
    override val hasBaseTick: Boolean get() = false

    @get:SynchronizedEntityData
    var blockState: BlockState? by observed(null)
        internal set

    @get:SynchronizedEntityData
    val spawnPosition: BlockPosition
        get() = data.get(SPAWN_POSITION_DATA, BlockPosition())


    override fun onAttack(attacker: Entity): Boolean = false
    override fun createPhysics() = FallingBlockPhysics(this)

    override fun setObjectData(data: Int) {
        blockState = session.registries.blockState.getOrNull(data)
        this.data[SPAWN_POSITION_DATA] = physics.position.blockPosition
    }

    override fun tick() {
        if (blockState == null || blockState!!.block is AirBlock) return discard()
        super.tick()
    }

    companion object : EntityFactory<FallingBlockEntity> {
        override val identifier = minecraft("falling_block")
        private val SPAWN_POSITION_DATA = EntityDataField("FALLING_BLOCK_SPAWN_POSITION")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): FallingBlockEntity {
            return FallingBlockEntity(session, entityType, data, position, rotation)
        }
    }
}
