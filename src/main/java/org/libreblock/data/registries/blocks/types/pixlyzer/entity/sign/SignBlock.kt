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

package org.libreblock.data.registries.blocks.types.pixlyzer.entity.sign

import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.PixLyzerBlockWithEntity
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.renderer.sign.SignBlockEntityRenderer
import org.libreblock.gui.rendering.models.block.state.DirectBlockModel
import org.libreblock.gui.rendering.models.loader.legacy.ModelChooser
import org.libreblock.protocol.network.session.play.PlaySession

abstract class SignBlock(identifier: ResourceLocation, registries: Registries, data: Map<String, Any>) : PixLyzerBlockWithEntity<SignBlockEntity>(identifier, registries, data), ModelChooser {

    override fun createBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) = SignBlockEntity(session, position, state)

    override fun bakeModel(context: RenderContext, model: DirectBlockModel) {
        super.bakeModel(context, model)
        this.model = SignBlockEntityRenderer(context)
    }
}

