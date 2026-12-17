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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.model.code.EntityShadowPieces
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.AvatarRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil

/** rendering/entity-light-shadows part B: the shadow pieces of an entity, computed at extraction and drawn as one submission. */
class ShadowFeature(renderer: EntityRenderer<*>) : MeshedFeature<Mesh>(renderer) {
    override val layer get() = EntityLayer.Shadow

    /** Computed after the renderer's own update, so render offsets of this frame apply (B10, B12). */
    override fun collect(drawer: EntityDrawer) {
        val pieces = pieces()
        if (pieces.isEmpty()) {
            mesh = null
            return
        }
        val info = renderer.entity.renderInfo
        val animated = renderer.positionOverride
        val position = animated ?: (info.position - info.passengerOffset)
        val offset = renderer.renderer.context.camera.offset.offset
        var pose = Vec3f((position.x - offset.x).toFloat(), (position.y - offset.y).toFloat(), (position.z - offset.z).toFloat()) + renderer.shadowOffset
        if (animated == null && renderer !is AvatarRenderer<*>) pose += info.passengerOffset.let { Vec3f(it.x.toFloat(), it.y.toFloat(), it.z.toFloat()) }
        val vertices = FloatArray(pieces.size * 4 * VERTEX_FLOATS)
        var index = 0
        for (piece in pieces) {
            val quad = EntityShadowPieces.quad(piece, position.x, position.y, position.z, renderer.shadowRadius)
            val alpha = piece.alphaByte / 255.0f
            for (vertex in 0 until 4) {
                val corner = vertex * 5
                vertices[index++] = pose.x + quad[corner]; vertices[index++] = pose.y + quad[corner + 1]; vertices[index++] = pose.z + quad[corner + 2]
                vertices[index++] = quad[corner + 3]; vertices[index++] = quad[corner + 4]; vertices[index++] = alpha
            }
        }
        if (mesh == null || !vertices.contentEquals(this.vertices)) {
            val mesh = ShadowMeshBuilder(renderer, pieces.size)
            for (start in vertices.indices step 4 * VERTEX_FLOATS) {
                for (vertex in start until start + 4 * VERTEX_FLOATS step VERTEX_FLOATS) mesh.data.add(vertices[vertex], vertices[vertex + 1], vertices[vertex + 2], vertices[vertex + 3], vertices[vertex + 4], vertices[vertex + 5])
                mesh.addIndexQuad(false, true)
            }
            this.mesh = mesh.bake()
            this.vertices = vertices
        }
        super.collect(drawer)
    }

    /** The vertices of [mesh]; a frame computing the same ones keeps it instead of uploading a copy */
    private var vertices = FloatArray(0)

    /** B1 and B2: no pieces with the option off, for an invisible entity or one drawn by a block entity. */
    private fun pieces(): List<EntityShadowPieces.Piece> {
        val entity = renderer.entity
        if (!GameOptionsManager.options.entityShadows.value || entity.isInvisible || renderer.display != null) return emptyList()
        val world = entity.session.world
        val position = renderer.positionOverride ?: (entity.renderInfo.position - entity.renderInfo.passengerOffset)
        val distance2 = Vec3dUtil.distance2(renderer.renderer.context.camera.view.view.eyePosition, renderer.positionOverride ?: entity.physics.position)
        return EntityShadowPieces.pieces(position.x, position.y, position.z, distance2, renderer.shadowRadius, renderer.shadowStrength, world.dimension.ambientLight.base, { EntityShadowPieces.floor(world, it) }, { EntityShadowPieces.light(world, it) })
    }

    override fun draw(mesh: Mesh) {
        val context = renderer.renderer.context
        context.system.set(layer.settings)
        if (!renderer.renderer.features.shadow.use()) return
        super.draw(mesh)
    }

    private class ShadowMeshBuilder(renderer: EntityRenderer<*>, pieces: Int) : QuadMeshBuilder(renderer.renderer.context, ShadowMeshStruct, pieces * 4)

    data class ShadowMeshStruct(
        val position: Vec3f,
        val uv: Vec2f,
        val alpha: Float,
    ) {
        companion object : MeshStruct(ShadowMeshStruct::class)
    }

    private companion object {
        const val VERTEX_FLOATS = 6
    }
}
