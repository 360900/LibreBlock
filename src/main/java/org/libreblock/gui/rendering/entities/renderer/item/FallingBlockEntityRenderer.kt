/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.registries.identified.Identified
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** Behavior 85: the falling block, translated −0.5 on X and Z and skipped while the world holds the same state at its block position. */
class FallingBlockEntityRenderer(renderer: EntitiesRenderer, entity: FallingBlockEntity) : EntityRenderer<FallingBlockEntity>(renderer, entity) {
    val block = BlockFeature(this, null).register()

    override fun update(time: ValueTimeMark, delta: Duration) {
        super.update(time, delta)
        val state = entity.blockState
        block.state = if (state != null && entity.session.world[entity.physics.positionInfo.position] == state) null else state
        block.transform = MMat4f(matrix).apply { translateAssign(Vec3f(-0.5f, 0.0f, -0.5f)) }
    }


    companion object : RegisteredEntityModelFactory<FallingBlockEntity>, Identified {
        override val identifier get() = FallingBlockEntity.identifier

        override fun create(renderer: EntitiesRenderer, entity: FallingBlockEntity) = FallingBlockEntityRenderer(renderer, entity)
    }
}
