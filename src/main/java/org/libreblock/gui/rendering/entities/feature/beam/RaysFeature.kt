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

package org.libreblock.gui.rendering.entities.feature.beam

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.LightningBoltRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.MeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct

/** Untextured coloured triangles with the lightning blend, back faces culled, faded by fog (rendering/shaders-core rule 35, dragon rays). */
class RaysFeature(renderer: EntityRenderer<*>) : MeshedFeature<Mesh>(renderer) {
    override val layer get() = EntityLayer.Translucent
    override val priority get() = BillboardTextFeature.GEOMETRY_PRIORITY

    /** A vertex in camera-relative world space with its ARGB [color]. */
    class Vertex(val position: Vec3f, val color: Int)

    /** What the mesh is made of, for the shaders of a resource pack */
    private var vertices: List<Vertex> = emptyList()

    /** Replaces the frame's triangles, three [vertices] each; none draws nothing. */
    fun commit(vertices: List<Vertex>) {
        this.vertices = vertices
        if (vertices.isEmpty()) {
            if (mesh != null) mesh = null
            return
        }
        val builder = object : MeshBuilder(renderer.renderer.context, RaysMeshStruct, PrimitiveTypes.TRIANGLE, vertices.size / 3) {}
        for (vertex in vertices) {
            val p = vertex.position
            val c = vertex.color
            builder.data.add(p.x, p.y, p.z, RGBAColor((c ushr 16) and 0xFF, (c ushr 8) and 0xFF, c and 0xFF, c ushr 24).rgba.buffer())
        }
        mesh = builder.bake()
    }

    override fun isVisible() = super.isVisible() && mesh != null

    override fun draw(mesh: Mesh) {
        val context = renderer.renderer.context
        context.system.set(LightningBoltRenderer.SETTINGS)
        val effects = context.packEffects
        if (effects?.rays(vertices) == true) return
        renderer.renderer.features.beam.rays.use()
        if (effects != null) effects.skipWorld(vertices.size, PackShaderFamilies.COLOR.stride)
        super.draw(mesh)
    }

    data class RaysMeshStruct(
        val position: Vec3f,
        val color: RGBAColor,
    ) {
        companion object : MeshStruct(RaysMeshStruct::class)
    }
}
