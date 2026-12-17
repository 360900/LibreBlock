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

package org.libreblock.data.registries.blocks.types.pixlyzer.plant

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.primitive.d
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.animal.Fox
import org.libreblock.data.registries.blocks.factory.PixLyzerBlockFactory
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics

open class SweetBerryBushBlock(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>) : PlantBlock(identifier, registries, data), EntityCollisionHandler {

    override val flags get() = super.flags + BlockStateFlags.MINOR_VISUAL_IMPACT

    override fun onEntityCollision(entity: Entity, physics: EntityPhysics<*>, position: BlockPosition, state: BlockState) {
        if (entity !is LivingEntity || entity is Fox || entity is Bee) {
            return
        }
        physics.slowMovement(state, SLOW)
    }

    companion object : PixLyzerBlockFactory<SweetBerryBushBlock> {
        val SLOW = Vec3d(0.8f.d, 0.75, 0.8f.d)

        override fun build(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>): SweetBerryBushBlock {
            return SweetBerryBushBlock(identifier, registries, data)
        }
    }
}
