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

package org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.container.storage.ChestBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.StorageBlockEntityRenderer
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.util.vec.vec3.Vec3fUtil.rad

abstract class ChestRenderer(
    state: BlockState,
    skeletal: SkeletalInstance?,
    val position: BlockPosition,
) : StorageBlockEntityRenderer<ChestBlockEntity>(state, skeletal) {
    val animation = skeletal?.let { ChestAnimation(it) }


    override fun update(light: LightLevel) {
        super.update(light)
        val rotation = ROTATION[state.getFacing().ordinal - Directions.SIDE_OFFSET]
        skeletal?.update(position, rotation)
    }

    override fun open() {
        animation?.open()
    }

    override fun close() {
        animation?.close()
    }

    private companion object {
        val ROTATION = arrayOf(
            Vec3f(0, 0, 0).rad,
            Vec3f(0, 180, 0).rad,
            Vec3f(0, 90, 0).rad,
            Vec3f(0, 270, 0).rad,
        )
    }
}
