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

package org.libreblock.gui.rendering.entities.portrait

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions.Companion.glint
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Places portrait quads in a GUI rectangle: orthographic, lit by the entity-in-UI lights, back to front and clipped to the rectangle. */
object GuiPortrait {
    /** rendering/shaders-core 21, entity in UI. */
    val LIGHT_0 = normalize(0.2f, -1.0f, 1.0f)
    val LIGHT_1 = normalize(-0.2f, -1.0f, 0.0f)

    private class Projected(val positions: FloatArray, val depth: Float, val quad: EntityPortrait.Quad, val diffuse: Float, val z: FloatArray? = null, val uv: PackedUVArray = quad.uv)

    /**
     * inventory/containers follow rule: a model point p goes to centre + (s, s, −s) × (Rz(180°) × Rx([tilt] degrees) × p + (0, [t], 0)),
     * in GUI pixels with y down and a larger z nearer the viewer.
     */
    fun follow(x0: Int, y0: Int, x1: Int, y1: Int, scale: Float, t: Float, tilt: Float): Mat4f = place(x0, y0, x1, y1, scale, t) {
        rotateZ(180.0f)
        rotateX(tilt)
    }

    /** Multiplies by a rotation of [degrees] about X with exact trigonometry. */
    fun MMat4f.rotateX(degrees: Float) = rotate(degrees, 1, 2)

    /** Multiplies by a rotation of [degrees] about Y with exact trigonometry. */
    fun MMat4f.rotateY(degrees: Float) = rotate(degrees, 2, 0)

    /** Multiplies by a rotation of [degrees] about Z with exact trigonometry. */
    fun MMat4f.rotateZ(degrees: Float) = rotate(degrees, 0, 1)

    private fun MMat4f.rotate(degrees: Float, a: Int, b: Int) {
        val radians = Math.toRadians(degrees.toDouble())
        val cos = cos(radians).toFloat()
        val sin = sin(radians).toFloat()
        for (row in 0 until 4) {
            val first = this[row, a]
            val second = this[row, b]
            this[row, a] = first * cos + second * sin
            this[row, b] = second * cos - first * sin
        }
    }

    /** The placement around the rectangle centre with the model rotation [rotation], the rotated model raised by [t] blocks. */
    fun place(x0: Int, y0: Int, x1: Int, y1: Int, scale: Float, t: Float, rotation: MMat4f.() -> Unit): Mat4f = MMat4f().apply {
        translateAssign((x0 + x1) / 2.0f, (y0 + y1) / 2.0f, 0.0f)
        scaleAssign(Vec3f(scale, scale, -scale))
        translateAssign(0.0f, t, 0.0f)
        rotation()
    }.unsafe

    /** The diffuse factor min(1, 0.6 × (max(0, L0 · n) + max(0, L1 · n)) + 0.4) of a GUI-space normal. */
    fun diffuse(normal: Vec3f): Float {
        val a = max(0.0f, LIGHT_0.x * normal.x + LIGHT_0.y * normal.y + LIGHT_0.z * normal.z)
        val b = max(0.0f, LIGHT_1.x * normal.x + LIGHT_1.y * normal.y + LIGHT_1.z * normal.z)
        return min(1.0f, (a + b) * 0.6f + 0.4f)
    }

    /** The GUI-space normal of a quad under [matrix]; a two-sided face takes the side facing the viewer, null for a degenerate quad, or with [cull] for a face turned away from the viewer. */
    fun normal(matrix: Mat4f, quad: EntityPortrait.Quad, cull: Boolean = false): Vec3f? {
        val n = quad.normal ?: face(quad.positions) ?: return null
        val x = matrix[0, 0] * n.x + matrix[0, 1] * n.y + matrix[0, 2] * n.z
        val y = matrix[1, 0] * n.x + matrix[1, 1] * n.y + matrix[1, 2] * n.z
        val z = matrix[2, 0] * n.x + matrix[2, 1] * n.y + matrix[2, 2] * n.z
        val length = sqrt(x * x + y * y + z * z)
        if (length == 0.0f || (cull && z < 0.0f)) return null
        val sign = if (quad.normal == null && z < 0.0f) -1.0f else 1.0f
        return Vec3f(sign * x / length, sign * y / length, sign * z / length)
    }

    /**
     * Draws [quads] under [matrix] at [offset], clipped to the rectangle ([x0], [y0]) to ([x1], [y1]) in GUI pixels; see-through text last, in order.
     * [depthTested] quads are back-face culled, split and ordered so that every pixel shows the nearest face, as a culled and depth-tested target would; otherwise they are sorted by average depth.
     */
    fun draw(quads: List<EntityPortrait.Quad>, matrix: Mat4f, x0: Int, y0: Int, x1: Int, y1: Int, offset: Vec2f, scale: Float, consumer: GuiVertexConsumer, options: GUIVertexOptions?, depthTested: Boolean = false) {
        var projected = ArrayList<Projected>(quads.size)
        val seeThrough = ArrayList<Projected>()
        for (quad in quads) {
            val normal = if (quad.text != null) null else normal(matrix, quad, cull = depthTested) ?: continue
            val positions = FloatArray(8)
            val z = if (depthTested) FloatArray(4) else null
            var depth = 0.0f
            for (vertex in 0 until 4) {
                val point = CodeModelEmitter.transform(matrix, quad.positions[vertex * 3], quad.positions[vertex * 3 + 1], quad.positions[vertex * 3 + 2])
                positions[vertex * 2] = offset.x + point.x * scale
                positions[vertex * 2 + 1] = offset.y + point.y * scale
                z?.set(vertex, point.z)
                depth += point.z / 4.0f
            }
            val entry = Projected(positions, depth, quad, normal?.let { diffuse(it) } ?: 1.0f, z)
            if (quad.text?.seeThrough == true) seeThrough += entry else projected += entry
        }
        if (depthTested) projected = depthOrdered(projected) else projected.sortBy { it.depth }
        projected += seeThrough
        val bounds = floatArrayOf(offset.x + x0 * scale, offset.y + y0 * scale, offset.x + x1 * scale, offset.y + y1 * scale)
        for (entry in projected) {
            if (entry.quad.text != null) {
                ItemStackDrawer.clip(entry.positions, entry.uv, bounds) { positions, uv -> consumer.addQuad(positions, uv, entry.quad.texture, tint(entry.quad.color), options) }
                continue
            }
            val glint = options.glint(entry.quad.glint)
            if (entry.quad.pass) {
                ItemStackDrawer.clip(entry.positions, entry.uv, bounds) { positions, uv -> consumer.addQuad(positions, uv, pass(entry.quad.texture), WHITE, glint) }
                continue
            }
            val (color, added) = overlay(entry.quad.color, entry.diffuse, entry.quad.overlay)
            ItemStackDrawer.clip(entry.positions, entry.uv, bounds) { positions, uv -> consumer.addQuad(positions, uv, entry.quad.texture, tint(color), glint) }
            if (added == null) continue
            val mask = GuiBlend.ADD.texture(GuiBlend.flat(entry.quad.texture))
            ItemStackDrawer.clip(entry.positions, entry.uv, bounds) { positions, uv -> consumer.addQuad(positions, uv, mask, tint(added), options) }
        }
    }

    /** A convex piece of [source]: points (x, y, z, u, v), x and y on screen, a larger z nearer. */
    private class Piece(val points: List<FloatArray>, val source: Projected, val whole: Boolean = false)

    /** Back to front through a BSP tree of the faces, each face split on the planes before it, so overlapping and crossing faces draw as a depth test shows them. */
    private fun depthOrdered(entries: List<Projected>): ArrayList<Projected> {
        val output = ArrayList<Projected>(entries.size)
        fun visit(pieces: List<Piece>) {
            if (pieces.isEmpty()) return
            val root = pieces[0]
            val plane = plane(root.points)
            if (plane == null) {
                emit(root, output)
                return visit(pieces.subList(1, pieces.size))
            }
            val front = ArrayList<Piece>()
            val back = ArrayList<Piece>()
            val on = arrayListOf(root)
            for (index in 1 until pieces.size) split(pieces[index], plane, front, back, on)
            val (far, near) = if (plane[2] >= 0.0f) Pair(back, front) else Pair(front, back)
            visit(far)
            for (piece in on) emit(piece, output)
            visit(near)
        }
        visit(entries.map { entry -> Piece(List(4) { floatArrayOf(entry.positions[it * 2], entry.positions[it * 2 + 1], entry.z!![it], entry.uv[it].u, entry.uv[it].v) }, entry, true) })
        return output
    }

    /** The plane (nx, ny, nz, d) of [points] by Newell's method, null for a degenerate piece. */
    private fun plane(points: List<FloatArray>): FloatArray? {
        var x = 0.0f; var y = 0.0f; var z = 0.0f
        for ((index, a) in points.withIndex()) {
            val b = points[(index + 1) % points.size]
            x += (a[1] - b[1]) * (a[2] + b[2])
            y += (a[2] - b[2]) * (a[0] + b[0])
            z += (a[0] - b[0]) * (a[1] + b[1])
        }
        val length = sqrt(x * x + y * y + z * z)
        if (length < 1.0e-6f) return null
        val c = points.fold(FloatArray(3)) { sum, point -> sum[0] += point[0]; sum[1] += point[1]; sum[2] += point[2]; sum }
        val d = -(x * c[0] + y * c[1] + z * c[2]) / points.size / length
        return floatArrayOf(x / length, y / length, z / length, d)
    }

    private fun split(piece: Piece, plane: FloatArray, front: MutableList<Piece>, back: MutableList<Piece>, on: MutableList<Piece>) {
        val distances = piece.points.map { plane[0] * it[0] + plane[1] * it[1] + plane[2] * it[2] + plane[3] }
        when {
            distances.all { abs(it) <= EPSILON } -> on += piece
            distances.all { it >= -EPSILON } -> front += piece
            distances.all { it <= EPSILON } -> back += piece
            else -> {
                val inFront = ArrayList<FloatArray>()
                val behind = ArrayList<FloatArray>()
                for ((index, a) in piece.points.withIndex()) {
                    val next = (index + 1) % piece.points.size
                    val b = piece.points[next]
                    val da = distances[index]
                    val db = distances[next]
                    if (da >= -EPSILON) inFront += a
                    if (da <= EPSILON) behind += a
                    if ((da > EPSILON && db < -EPSILON) || (da < -EPSILON && db > EPSILON)) {
                        val t = da / (da - db)
                        val point = FloatArray(5) { a[it] + t * (b[it] - a[it]) }
                        inFront += point
                        behind += point
                    }
                }
                if (inFront.size >= 3) front += Piece(inFront, piece.source)
                if (behind.size >= 3) back += Piece(behind, piece.source)
            }
        }
    }

    private fun emit(piece: Piece, output: MutableList<Projected>) {
        if (piece.whole) {
            output += piece.source
            return
        }
        val points = piece.points
        for (index in 1 until points.size - 1) {
            val corners = arrayOf(points[0], points[index], points[index + 1], points[index + 1])
            output += Projected(FloatArray(8) { corners[it / 2][it % 2] }, 0.0f, piece.source.quad, piece.source.diffuse, FloatArray(4) { corners[it][2] }, PackedUVArray(FloatArray(4) { PackedUV.pack(corners[it][3], corners[it][4]) }))
        }
    }

    /**
     * The separate glint pass of rendering/item-glint-dye rule 7 on the flat GUI layer: a flat quad with the overlay glint, masked by [texture], whose only colour is
     * that glint (the GUI shader's `(fade × texel)²`), added to the colour below: the glint blending out = dst + src × src.
     */
    fun pass(texture: ShaderTexture): ShaderTexture = GuiBlend.ADD.texture(GuiBlend.flat(texture))

    private const val EPSILON = 1.0e-4f

    private val WHITE = RGBAColor(0xFF, 0xFF, 0xFF, 0xFF)

    private fun tint(color: Int) = RGBAColor((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF, (color ushr 24) and 0xFF)

    /**
     * The entity overlay mix of rendering/shaders-core 23 for a quad lit by [diffuse], mix(overlay RGB, colour RGB, overlay alpha) × diffuse, as the
     * colour of the textured quad and the colour added on top where the texture is opaque (null without an overlay).
     */
    fun overlay(color: Int, diffuse: Float, packed: Int): Pair<Int, Int?> {
        val texel = OverlayTexture.sample(packed)
        val weight = (texel ushr 24) / 255.0f
        if (weight >= 1.0f) return Pair(shade(color, diffuse), null)
        return Pair(shade(color, diffuse * weight), shade(texel or (0xFF shl 24), diffuse * (1.0f - weight)))
    }

    private fun face(positions: FloatArray): Vec3f? {
        val ax = positions[6] - positions[0]; val ay = positions[7] - positions[1]; val az = positions[8] - positions[2]
        val bx = positions[9] - positions[3]; val by = positions[10] - positions[4]; val bz = positions[11] - positions[5]
        val x = ay * bz - az * by
        val y = az * bx - ax * bz
        val z = ax * by - ay * bx
        val length = sqrt(x * x + y * y + z * z)
        if (length < 1.0e-12f) return null
        return Vec3f(x / length, y / length, z / length)
    }

    private fun shade(color: Int, diffuse: Float): Int {
        val red = (((color shr 16) and 0xFF) * diffuse).toInt()
        val green = (((color shr 8) and 0xFF) * diffuse).toInt()
        val blue = ((color and 0xFF) * diffuse).toInt()
        return (color and 0xFF000000.toInt()) or (red shl 16) or (green shl 8) or blue
    }

    private fun normalize(x: Float, y: Float, z: Float): Vec3f {
        val length = sqrt(x * x + y * y + z * z)
        return Vec3f(x / length, y / length, z / length)
    }
}
