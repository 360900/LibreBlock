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
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.entities.item.PrimedTNTPhysics
import org.libreblock.protocol.network.session.play.PlaySession

class PrimedTNT(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    override val simulatedEverywhere: Boolean get() = true
    override val hasBaseTick: Boolean get() = false

    @get:SynchronizedEntityData
    var fuseTime: Int = data.get(FUSE_TIME_DATA, 80)
        private set

    @get:SynchronizedEntityData
    val blockState: BlockState?
        get() = if (data.has(BLOCK_STATE_DATA)) data.get<BlockState?>(BLOCK_STATE_DATA, null) else defaultBlockState
    private val defaultBlockState get() = session.registries.block[minecraft("tnt")]?.states?.default

    init {
        data.observe<Int>(FUSE_TIME_DATA) { fuseTime = it ?: 80 }
    }

    override fun tick() {
        super.tick()
        if (--fuseTime <= 0) return discard()
        physics.submersion.tick()
        particle(SMOKE, physics.position + SMOKE_OFFSET)
    }

    override fun createPhysics() = PrimedTNTPhysics(this)

    companion object : EntityFactory<PrimedTNT> {
        private val SMOKE_OFFSET = Vec3d(0.0, 0.5, 0.0)
        private val SMOKE = minecraft("smoke")
        override val identifier = minecraft("tnt")
        val FUSE_TIME_DATA = EntityDataField("PRIMED_TNT_FUSE_TIME")
        private val BLOCK_STATE_DATA = EntityDataField("PRIMED_TNT_BLOCK_STATE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): PrimedTNT {
            return PrimedTNT(session, entityType, data, position, rotation)
        }
    }
}
