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
package org.libreblock.gui.rendering.chunk.entities.renderer.beam

import org.libreblock.data.entities.block.BeaconBlockEntity
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer

class BeaconBlockEntityRenderer(entity: BeaconBlockEntity, context: RenderContext) : MeshBlockEntityRenderer<BeaconBlockEntity>(entity, context) {

    override fun draw(system: BlockEntityRenderSystem) {
        val sections = entity.published
        if (sections.isEmpty()) return
        val time = BlockEntityRenderLogic.beaconTime(system.gameTime, system.partial)
        val scale = BeamDrawer.radiusScale(context, entity.position)
        for (section in BlockEntityRenderLogic.beaconSections(sections.map { it.height }, sections.map { it.color.argb })) {
            BeamDrawer.draw(system, entity.position, BeamDrawer.BEACON, section.start.toFloat(), section.height.toFloat(), 1.0f, 0.2f * scale, 0.25f * scale, section.color, time)
        }
    }
}
