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
package org.libreblock.gui.rendering.chunk.entities

import org.libreblock.data.entities.block.BeaconBlockEntity
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BrushableBlockEntity
import org.libreblock.data.entities.block.CampfireBlockEntity
import org.libreblock.data.entities.block.EndGatewayBlockEntity
import org.libreblock.data.entities.block.EndPortalBlockEntity
import org.libreblock.data.entities.block.MobSpawnerBlockEntity
import org.libreblock.data.entities.block.ShelfBlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.data.entities.block.trial.TrialSpawnerBlockEntity
import org.libreblock.data.entities.block.vault.VaultBlockEntity
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.renderer.beam.BeaconBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.item.BrushableBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.item.CampfireBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.item.ShelfBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.item.VaultBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.piston.MovingPistonRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.sign.SignTextRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.spawner.SpawnerDisplayRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.structure.StructureBoxRenderer

/** Selects the block entity renderer by block entity type (rendering/block-entity-models, behavior 1). */
object BlockEntityRenderers {

    fun create(entity: BlockEntity, context: RenderContext): BlockEntityRenderer? = entity.createRenderer(context) ?: when (entity) {
        is SignBlockEntity -> SignTextRenderer(entity, context)
        is BeaconBlockEntity -> BeaconBlockEntityRenderer(entity, context)
        is EndPortalBlockEntity, is EndGatewayBlockEntity -> EndCubeRenderer(entity, context)
        is CampfireBlockEntity -> CampfireBlockEntityRenderer(entity, context)
        is BrushableBlockEntity -> BrushableBlockEntityRenderer(entity, context)
        is ShelfBlockEntity -> ShelfBlockEntityRenderer(entity, context)
        is VaultBlockEntity -> VaultBlockEntityRenderer(entity, context)
        is PistonBlockEntity -> MovingPistonRenderer(entity, context)
        is MobSpawnerBlockEntity, is TrialSpawnerBlockEntity -> SpawnerDisplayRenderer(entity, context)
        is StructureBlockEntity, is TestInstanceBlockBlockEntity -> StructureBoxRenderer(entity, context)
        else -> null
    }
}
