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

package org.libreblock.gui.rendering.entities.feature.block

import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.MovingBlockMesh
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.util.mesh.Mesh

/** A block drawn like one moved by a piston, such as a falling block: lit and tinted at [lookup], its model parts seeded by [seedPosition]. */
class MovingBlockFeature(renderer: EntityRenderer<*>) : BlockFeature(renderer, null) {
    private val baked = MovingBlockMesh(renderer.renderer.context)
    var lookup: BlockPosition? = null
    var seedPosition: BlockPosition? = null

    override val translucent get() = model?.translucent == true
    override val settings get() = BlockEntityRenderLogic.pistonSettings(model)

    override fun updateMesh() {
        val state = this.state ?: return
        val lookup = this.lookup ?: return
        if (mesh == null) baked.forget()
        val biome = if (BlockStateFlags.TINTED in state.flags) renderer.renderer.context.session?.world?.biomes?.lookup(lookup) else null
        val mesh = baked.prepare(state, lookup, biome, seedPosition ?: lookup)
        if (mesh !== this.mesh) this.mesh = mesh
    }

    override fun draw(mesh: Mesh) {
        if (outlineOnly) return
        val matrix = transform ?: return
        BlockEntityRenderSystem.of(renderer.renderer.context).apply { load() }.drawMovingBlock(mesh, matrix.unsafe, model)
    }
}
