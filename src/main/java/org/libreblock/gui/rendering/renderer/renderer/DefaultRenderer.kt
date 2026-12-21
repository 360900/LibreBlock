/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.renderer.renderer

import org.libreblock.gui.rendering.camera.arm.ArmRenderer
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.border.ChunkBorderRenderer
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderRenderer
import org.libreblock.gui.rendering.chunk.breaking.BlockBreakRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntityGizmoRenderer
import org.libreblock.gui.rendering.chunk.markers.GameTestHighlightRenderer
import org.libreblock.gui.rendering.chunk.markers.StructureDebugRenderer
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineRenderer
import org.libreblock.gui.rendering.chunk.transients.TransientBlockRenderer
import org.libreblock.gui.rendering.debug.ServerChunksRenderer
import org.libreblock.gui.rendering.debug.WorldDebugRenderer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.sky.clouds.CloudRenderer
import org.libreblock.gui.rendering.sky.weather.WeatherRenderer
import org.libreblock.gui.rendering.title.TitleBackgroundRenderer

object DefaultRenderer {
    // draw order (from back to front)
    val base: List<RendererBuilder<*>> = listOf(
        TitleBackgroundRenderer,
        GUIRenderer,
    )

    val play: List<RendererBuilder<*>> = listOf(
        SkyRenderer,
        ChunkRenderer,
        BlockOutlineRenderer,
        BlockBreakRenderer,
        TransientBlockRenderer,
        GameTestHighlightRenderer,
        ParticleRenderer,

        EntitiesRenderer,
        CloudRenderer,
        WeatherRenderer,
        ChunkBorderRenderer,
        WorldDebugRenderer,
        ServerChunksRenderer,
        StructureDebugRenderer,
        BlockEntityGizmoRenderer,
        WorldBorderRenderer,
        ArmRenderer,
    )
}
