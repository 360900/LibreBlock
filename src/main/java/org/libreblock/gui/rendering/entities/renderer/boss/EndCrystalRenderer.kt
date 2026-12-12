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


package org.libreblock.gui.rendering.entities.renderer.boss

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.boss.enderdragon.EndCrystal
import org.libreblock.gui.rendering.chunk.entities.model.rotateAxisAssign
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.beam.BeamFeature
import org.libreblock.gui.rendering.entities.feature.beam.BeamRegister
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Behavior 85: the end crystal. The glass and cube rotations about the diagonal axis are not Euler angles, so the
 * part chain is drawn as one mesh per part with its chained matrix. The beam to its target uses the end crystal beam render type.
 */
class EndCrystalRenderer(renderer: EntitiesRenderer, entity: EndCrystal) : ModelEntityRenderer<EndCrystal>(renderer, entity) {
    private val beam = BeamFeature(this, BeamRegister.CRYSTAL, false).register()
    override val cullingExempt get() = entity.beamTarget != null

    override fun submit(base: MMat4f) {
        val t = entity.time + partial
        val root = MMat4f(base).apply { root(this) }
        if (entity.showBottom) submit(BASE.name, BASE.mesh, null, root)
        val outer = outer(root, t)
        val inner = inner(outer, t)
        submit(GLASS.name, GLASS.mesh, null, outer)
        submit(GLASS.name, GLASS.mesh, null, inner)
        submit(CUBE.name, CUBE.mesh, null, cube(inner, t))
        val target = entity.beamTarget
        if (target == null) return beam.commit(emptyList(), packedLight)
        val position = entity.renderInfo.position
        val offset = Vec3f((target.x + 0.5 - position.x).toFloat(), (target.y + 0.5 - position.y).toFloat(), (target.z + 0.5 - position.z).toFloat())
        val matrix = MMat4f(base)
        val length = beamTransform(matrix, offset, height(t))
        beam.commit(beamVertices(matrix.unsafe, length, t), packedLight)
    }

    companion object {
        const val SHADOW = 0.5f
        const val INNER_SCALE = 0.875f
        const val CUBE_SCALE = 0.765625f
        private val AXIS = Vec3f(sin(PI / 4).toFloat(), 0.0f, sin(PI / 4).toFloat())
        private val TILT = (PI / 3).toFloat()

        val GLASS_MESH = EntityMesh.mesh(64, 32) { part("glass") { box(0, 0, -4, -4, -4, 8, 8, 8) } }
        val CUBE_MESH = EntityMesh.mesh(64, 32) { part("cube") { box(32, 0, -4, -4, -4, 8, 8, 8) } }
        val BASE_MESH = EntityMesh.mesh(64, 32) { part("base") { box(0, 16, -6, 0, -6, 12, 4, 12) } }
        const val TEXTURE = "end_crystal/end_crystal"
        val GLASS = Textured("end_crystal_glass", GLASS_MESH, TEXTURE)
        val CUBE = Textured("end_crystal_cube", CUBE_MESH, TEXTURE)
        val BASE = Textured("end_crystal_base", BASE_MESH, TEXTURE)
        val FACTORY = Factory<EndCrystal>(EndCrystal.identifier, { listOf(GLASS, CUBE, BASE) }) { r, e -> EndCrystalRenderer(r, e) }

        /** h = sin(0.2t)/2 + 0.5, then (h² + h) × 0.4 − 1.4. */
        fun height(t: Float): Float {
            val h = sin(0.2f * t) / 2.0f + 0.5f
            return (h * h + h) * 0.4f - 1.4f
        }

        /** The whole model scaled 2 and dropped 0.5 blocks. */
        fun root(matrix: MMat4f) {
            matrix.scaleAssign(Vec3f(2.0f))
            matrix.translateAssign(Vec3f(0.0f, -0.5f, 0.0f))
        }

        /** Outer glass: pivot 0, 24 + 8h pixels, the Y turn by 3t degrees then π/3 about the diagonal axis. */
        fun outer(root: MMat4f, t: Float) = MMat4f(root).apply {
            translateAssign(Vec3f(0.0f, (24.0f + height(t) * 8.0f) / 16.0f, 0.0f))
            rotateYAssign(rad(3.0f * t))
            rotateAxisAssign(AXIS, TILT)
        }

        /** Inner glass, a child of the outer glass: π/3 about the diagonal axis then the Y turn, scale 0.875. */
        fun inner(outer: MMat4f, t: Float) = MMat4f(outer).apply {
            rotateAxisAssign(AXIS, TILT)
            rotateYAssign(rad(3.0f * t))
            scaleAssign(Vec3f(INNER_SCALE))
        }

        /** Cube, a child of the inner glass: the same turns, scale 0.765625. */
        fun cube(inner: MMat4f, t: Float) = MMat4f(inner).apply {
            rotateAxisAssign(AXIS, TILT)
            rotateYAssign(rad(3.0f * t))
            scaleAssign(Vec3f(CUBE_SCALE))
        }

        /** One beam vertex: position in the beam frame, texture coordinates and whether it is black (start ring) or white. */
        data class BeamVertex(val position: Vec3f, val u: Float, val v: Float, val black: Boolean)

        /** The 8 beam quads of length [length] blocks at time [t]: start ring radius 0.15 black, end ring 0.75 white at Z = length. */
        fun beam(length: Float, t: Float): List<List<BeamVertex>> {
            val v0 = -0.01f * t
            val v1 = length / 32.0f - 0.01f * t
            return (1..8).map { i ->
                val a0 = ((i - 1) * 2 * PI / 8).toFloat()
                val a1 = (i * 2 * PI / 8).toFloat()
                val u0 = (i - 1) / 8.0f
                val u1 = i / 8.0f
                listOf(
                    BeamVertex(Vec3f(0.15f * sin(a0), 0.15f * cos(a0), 0.0f), u0, v0, true),
                    BeamVertex(Vec3f(0.15f * sin(a1), 0.15f * cos(a1), 0.0f), u1, v0, true),
                    BeamVertex(Vec3f(0.75f * sin(a1), 0.75f * cos(a1), length), u1, v1, false),
                    BeamVertex(Vec3f(0.75f * sin(a0), 0.75f * cos(a0), length), u0, v1, false),
                )
            }
        }

        /** The beam frame: [offset] from the crystal to the target block centre, then the [tube] toward the crystal; returns the beam length. */
        fun beamTransform(matrix: MMat4f, offset: Vec3f, h: Float): Float {
            matrix.translateAssign(offset)
            return tube(matrix, -offset.x, -offset.y + h, -offset.z)
        }

        /** The tube frame for the deltas [dx], [dy], [dz]: up 2 blocks, then the Y and X turns that point Z along the deltas; returns their length. */
        fun tube(matrix: MMat4f, dx: Float, dy: Float, dz: Float): Float {
            matrix.translateAssign(Vec3f(0.0f, 2.0f, 0.0f))
            matrix.rotateYAssign(-atan2(dz, dx) - (PI / 2).toFloat())
            matrix.rotateXAssign(-atan2(sqrt(dx * dx + dz * dz), dy) - (PI / 2).toFloat())
            return sqrt(dx * dx + dy * dy + dz * dz)
        }

        /** The [beam] quads through the tube frame [matrix]: black start ring, white end ring, normal (0, −1, 0) through the frame. */
        fun beamVertices(matrix: Mat4f, length: Float, t: Float): List<BeamFeature.Vertex> {
            val normal = BeamFeature.normal(matrix, 0.0f, -1.0f, 0.0f)
            return beam(length, t).flatMap { quad -> quad.map { BeamFeature.Vertex(BeamFeature.point(matrix, it.position.x, it.position.y, it.position.z), it.u, it.v, normal, if (it.black) BLACK else WHITE) } }
        }

        const val BLACK = 0xFF000000.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
    }
}
