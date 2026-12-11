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

package org.libreblock.gui.rendering.chunk.border.world.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.border.world.WorldBorderWall
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct

class WorldBorderMeshBuilder(
    context: RenderContext,
    geometry: WorldBorderWall.Geometry,
    side: Int,
) : QuadMeshBuilder(context, WorldBorderMeshStruct, 1) {

    init {
        val quad = geometry.quad(side)
        for (vertex in 0 until 4) {
            val offset = vertex * 5
            data.add(quad[offset], quad[offset + 1], quad[offset + 2], quad[offset + 3], quad[offset + 4])
        }
        addIndexQuad()
    }


    data class WorldBorderMeshStruct(
        val position: Vec3f,
        val uv: Vec2f,
    ) {
        companion object : MeshStruct(WorldBorderMeshStruct::class)
    }
}
