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

package org.libreblock.gui.rendering.entities.feature.shadow

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.model.code.EntityShadowPieces
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.AvatarRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil

/** rendering/entity-light-shadows part B: the shadow pieces of an entity, computed at extraction and drawn as one submission. */
class ShadowFeature(renderer: EntityRenderer<*>) : MeshedFeature<Mesh>(renderer) {
    override val layer get() = EntityLayer.Shadow

    /** Computed after the renderer's own update, so render offsets of this frame apply (B10, B12). */
    override fun compute() {
        if (!GameOptionsManager.options.entityShadows.value || renderer.isInvisible) {
            mesh = null
            return
        }
        val entity = renderer.entity
        val info = entity.renderInfo
        val animated = renderer.positionOverride
        val display = renderer.display
        val rendered = animated ?: (info.position - info.passengerOffset)
        // Sample a spawner mob's stored position; place the resulting pieces in its display pose.
        val position = animated ?: display?.position ?: rendered
        val current = animated ?: display?.position ?: entity.physics.position
        val camera = renderer.renderer.context.camera
        val distance2 = Vec3dUtil.distance2(camera.view.view.eyePosition, current)
        val world = entity.session.world
        val pieces = EntityShadowPieces.pieces(position.x, position.y, position.z, distance2, renderer.shadowRadius, renderer.shadowStrength, world.dimension.ambientLight.base, { EntityShadowPieces.floor(world, it) }, { EntityShadowPieces.light(world, it) })
        if (pieces.isEmpty()) {
            mesh = null
            return
        }
        var pose = Vec3f(rendered - camera.offset.offset)
        val renderOffset = renderer.shadowOffset
        val displayPose = display?.let {
            MMat4f().apply { translateAssign(pose); this *= it.transform; translateAssign(renderOffset) }.unsafe
        }
        pose += renderOffset
        if (animated == null && renderer !is AvatarRenderer<*>) pose += info.passengerOffset.let { Vec3f(it.x.toFloat(), it.y.toFloat(), it.z.toFloat()) }
        val vertices = FloatArray(pieces.size * 4 * VERTEX_FLOATS)
        var index = 0
        for (piece in pieces) {
            val quad = EntityShadowPieces.quad(piece, position.x, position.y, position.z, renderer.shadowRadius)
            val alpha = piece.alphaByte.toFloat()
            for (vertex in 0 until 4) {
                val corner = vertex * 5
                if (displayPose != null) {
                    val point = displayPose * Vec3f(quad[corner], quad[corner + 1], quad[corner + 2])
                    vertices[index++] = point.x; vertices[index++] = point.y; vertices[index++] = point.z
                } else {
                    vertices[index++] = pose.x + quad[corner]; vertices[index++] = pose.y + quad[corner + 1]; vertices[index++] = pose.z + quad[corner + 2]
                }
                vertices[index++] = quad[corner + 3]; vertices[index++] = quad[corner + 4]; vertices[index++] = alpha
            }
        }
        if (mesh == null || !vertices.contentEquals(this.vertices)) {
            val mesh = ShadowMeshBuilder(renderer, pieces.size)
            for (start in vertices.indices step 4 * VERTEX_FLOATS) {
                for (vertex in start until start + 4 * VERTEX_FLOATS step VERTEX_FLOATS) {
                    val color = RGBAColor(255, 255, 255, vertices[vertex + 5].toInt())
                    mesh.data.add(vertices[vertex], vertices[vertex + 1], vertices[vertex + 2], color.rgba.buffer(), vertices[vertex + 3], vertices[vertex + 4])
                }
                mesh.addIndexQuad(false, true)
            }
            this.mesh = mesh.bake()
            this.vertices = vertices
        }
    }

    override fun collect(drawer: EntityDrawer) {
        if (mesh != null) super.collect(drawer)
    }

    /** The vertices of [mesh]; a frame computing the same ones keeps it instead of uploading a copy */
    private var vertices = FloatArray(0)

    override fun draw(mesh: Mesh) {
        val context = renderer.renderer.context
        context.system.set(layer.settings)
        if (!renderer.renderer.features.shadow.use()) return
        super.draw(mesh)
    }

    private class ShadowMeshBuilder(renderer: EntityRenderer<*>, pieces: Int) : QuadMeshBuilder(renderer.renderer.context, ShadowMeshStruct, pieces * 4)

    data class ShadowMeshStruct(
        val position: Vec3f,
        val color: RGBAColor,
        val uv: Vec2f,
    ) {
        companion object : MeshStruct(ShadowMeshStruct::class)
    }

    private companion object {
        const val VERTEX_FLOATS = 6
    }
}
