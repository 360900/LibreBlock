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

package org.libreblock.gui.rendering.entities.renderer.item

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Identified
import org.libreblock.gui.rendering.chunk.breaking.BreakingOverlayLogic
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition

/**
 * Behavior 85: the falling block, a moving block model translated −0.5 on X and Z, drawn only for the model render shape and while the world
 * holds another state at its block position; lit and tinted at the block containing its X, bounding box top and Z, model parts seeded by its start position.
 */
class FallingBlockEntityRenderer(renderer: EntitiesRenderer, entity: FallingBlockEntity) : EntityRenderer<FallingBlockEntity>(renderer, entity) {
    val block = BlockFeature(this, null).apply { moving = true }.register()
    override val showsName get() = block.state != null
    private val matchesWorld get() = entity.blockState?.let { it == entity.session.world[entity.physics.positionInfo.position] } == true
    override val shadowRadius get() = if (matchesWorld) 0.0f else super.shadowRadius

    override fun submitModels() {
        val state = entity.blockState
        block.state = if (drawn(state, entity.session.world[entity.physics.positionInfo.position])) state else null
        if (block.state == null) return
        val lightPosition = lightPosition()
        block.tintPosition = lightPosition
        block.light = entity.session.world.getLight(lightPosition)
        block.seedPosition = entity.spawnPosition
        block.transform = MMat4f(matrix).apply { translateAssign(Vec3f(-0.5f, 0.0f, -0.5f)) }
    }

    override fun collect(drawer: EntityDrawer) {
        if (block.state != null) return super.collect(drawer)
        if (!matchesWorld && shadow.isVisible()) shadow.collect(drawer)
        if (hitbox.isVisible()) hitbox.collect(drawer)
    }

    private fun lightPosition() = lightPosition(entity.physics.position, entity.physics.aabb?.max?.y)

    companion object : RegisteredEntityModelFactory<FallingBlockEntity>, Identified {
        const val SHADOW = 0.5f
        override val identifier get() = FallingBlockEntity.identifier

        /** Whether [state] draws: it has the model render shape and differs from the [world] state at the entity's block position. */
        fun drawn(state: BlockState?, world: BlockState?) = state != null && state != world && BreakingOverlayLogic.model(state.block.identifier)

        /** The block containing the entity's X, the top of its bounding box and its Z. */
        fun lightPosition(position: Vec3d, top: Double?) = Vec3d(position.x, top ?: position.y, position.z).blockPosition

        override fun create(renderer: EntitiesRenderer, entity: FallingBlockEntity) = FallingBlockEntityRenderer(renderer, entity)
    }
}
