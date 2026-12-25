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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.ProfileSkins
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.glint.GlintTexture
import org.libreblock.gui.rendering.glint.GlintVertexConsumer.Companion.glint
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions.Companion.glint
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.item.special.SpecialItemModels
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.models.block.state.baked.Shades.Companion.shade
import org.libreblock.gui.rendering.tint.TintUtil
import org.libreblock.gui.rendering.util.DepthOrder
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import kotlin.math.sqrt
import org.libreblock.gui.rendering.glint.ItemGlint as Foil

/** Draws resolved item layers into GUI and world meshes. */
object ItemStackDrawer {
    private val PROFILE = ResourceLocation.of("minecraft:profile")

    private val IN_ORDER = intArrayOf(0, 1, 2, 3)
    private val REVERSED = intArrayOf(0, 3, 2, 1)
    private const val GUI_ORDER_CACHE = 256

    /** At most this part of the heap, and no more than [GUI_ORDER_BYTES] */
    private const val GUI_ORDER_SHARE = 32
    private const val GUI_ORDER_BYTES = 64L shl 20
    private const val GUI_SIDE_TOLERANCE = 1.0e-3f

    /** Items with more quads than this are ordered with [COARSE_SIDE_TOLERANCE], less than a pixel of a cell */
    private const val COARSE_ORDER = 1024
    private const val COARSE_SIDE_TOLERANCE = 1.0f / 128.0f

    private class Quad(val positions: FloatArray, val uv: PackedUVArray, val texture: ShaderTexture, val color: Int, val glint: Int, val glintUV: FloatArray?, val overlay: Boolean, val own: Boolean)

    private interface GuiOrderId

    /** Cached geometry snapshot, allocated once per miss; lookups compare against it without copying. */
    private class GuiOrderKey(val data: FloatArray, val hash: Int) : GuiOrderId {
        override fun hashCode() = hash
        override fun equals(other: Any?) = other is GuiOrderLookup && other.hash == hash && other.matches(data)
    }

    /** The current quads as a transient lookup key: no per-quad float copies are made on a hit. */
    private class GuiOrderLookup(val quads: List<Quad>) : GuiOrderId {
        val hash: Int = run {
            var hash = 1
            for (quad in quads) {
                for (value in quad.positions) hash = 31 * hash + value.hashCode()
                for (vertex in 0 until 4) {
                    hash = 31 * hash + quad.uv[vertex].u.hashCode()
                    hash = 31 * hash + quad.uv[vertex].v.hashCode()
                }
                val glint = quad.glintUV
                hash = 31 * hash + (if (glint == null) 0.0f else 1.0f).hashCode()
                for (index in 0 until 8) hash = 31 * hash + (glint?.get(index) ?: 0.0f).hashCode()
                hash = 31 * hash + (if (quad.overlay) 1.0f else 0.0f).hashCode()
            }
            hash
        }
        override fun hashCode() = hash
        override fun equals(other: Any?) = other is GuiOrderKey && other.hash == hash && matches(other.data)
        fun matches(data: FloatArray): Boolean {
            if (data.size != quads.size * GuiOrder.KEY_VALUES) return false
            var index = 0
            for (quad in quads) {
                for (value in quad.positions) if (data[index++].hashCode() != value.hashCode()) return false
                for (vertex in 0 until 4) {
                    if (data[index++].hashCode() != quad.uv[vertex].u.hashCode()) return false
                    if (data[index++].hashCode() != quad.uv[vertex].v.hashCode()) return false
                }
                val glint = quad.glintUV
                if (data[index++].hashCode() != (if (glint == null) 0.0f else 1.0f).hashCode()) return false
                for (i in 0 until 8) {
                    if (data[index++].hashCode() != (glint?.get(i) ?: 0.0f).hashCode()) return false
                }
                if (data[index++].hashCode() != (if (quad.overlay) 1.0f else 0.0f).hashCode()) return false
            }
            return true
        }
    }

    /** The order to draw quads in: their indices, inverted for a part of one, whose points follow in [parts]. Packed, as an item can have thousands. */
    private class GuiOrder(val sources: IntArray, val parts: FloatArray, quads: Int) {
        val bytes = sources.size * 4 + parts.size * 4 + quads * KEY_VALUES * 4 + 128

        companion object {
            const val POINT = 7
            const val PART = 4 * POINT
            const val KEY_VALUES = 30
        }
    }

    /** Sorted GUI pieces by projected geometry in unit cell space, shared across slots and frames. */
    private val guiOrder = WeightedCache<GuiOrderId, GuiOrder>(GUI_ORDER_CACHE, minOf(Runtime.getRuntime().maxMemory() / GUI_ORDER_SHARE, GUI_ORDER_BYTES).toInt()) { it.bytes }

    /**
     * Layers in a GUI cell at [offset] and [size], lit by the item's gui light and drawn back to front. Geometry is ordered in unit cell space and scaled on
     * emit, so the order is shared across cell sizes and offsets.
     */
    fun gui(context: RenderContext, state: ItemRenderState, stack: ItemStack, offset: Vec2f, size: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val lights = ItemLighting.lights(state.guiLight)
        val quads = ArrayList<Quad>()
        collect(context, state, stack, false, endCube = { model, matrix ->
            model.emit(context.textures.static, matrix, Collector { positions, uv, texture, _ ->
                quads += Quad(positions.copyOf(), PackedUVArray(uv.raw.copyOf()), GuiBlend.EndCube(texture, model.effect), -1, 0, null, false, true)
            })
            true
        }) { positions, uv, texture, tint, _, glint, own, _, glintUV, _ ->
            val normal = normal(positions, own)
            // The GUI projection looks toward decreasing Z; the baked item pipelines cull back faces.
            if (!own && normal.z <= 0.0f) return@collect
            val diffuse = ItemLighting.diffuse(normal, lights)
            val overlay = glint and Foil.OVERLAY != 0
            val color = if (overlay) tint else shade(tint, diffuse)
            quads += Quad(positions, uv, texture, color, glint, glintUV, overlay, own)
        }
        val clipped = !state.oversizedInGui || ItemDecorations.oversized(state.bounds(), 0, 0) == null
        val bounds = floatArrayOf(offset.x, offset.y, offset.x + size.x, offset.y + size.y)
        fun emit(quad: Quad, positions: FloatArray, uv: PackedUVArray, glintUV: FloatArray?) {
            val color = quad.color
            val tint = RGBAColor((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF, (color ushr 24) and 0xFF)
            val glint = options.glint(quad.glint)
            val texture = if (quad.overlay) GuiBlend.ADD.texture(GuiBlend.flat(quad.texture)) else if (quad.own) quad.texture else GuiBlend.Cutout(quad.texture)
            fun add(positions: FloatArray, uv: PackedUVArray, glintUV: FloatArray?) {
                consumer.addQuad(positions, uv, texture, tint, glint, glintUV)
            }
            if (!clipped) add(positions, uv, glintUV)
            else clip(positions, uv, glintUV, bounds, ::add)
        }
        val lookup = GuiOrderLookup(quads)
        // Also called on RenderingThreadPool (GUI mesh building), not only the render thread.
        val ordered = synchronized(guiOrder) {
            guiOrder[lookup] ?: run {
                val groups = arrayOf(ArrayList<DepthOrder.Piece<Int>>(), ArrayList<DepthOrder.Piece<Int>>())
                for ((index, quad) in quads.withIndex()) {
                    val glint = quad.glintUV
                    val points = List(4) { vertex ->
                        floatArrayOf(
                            0.5f + quad.positions[vertex * 3],
                            0.5f - quad.positions[vertex * 3 + 1],
                            quad.positions[vertex * 3 + 2],
                            quad.uv[vertex].u,
                            quad.uv[vertex].v,
                            glint?.get(vertex * 2) ?: 0.0f,
                            glint?.get(vertex * 2 + 1) ?: 0.0f,
                        )
                    }
                    groups[if (quad.overlay) 1 else 0] += DepthOrder.Piece(points, index, true)
                }
                val pieces = groups.flatMap { if (it.size > COARSE_ORDER) DepthOrder.sort(it, COARSE_SIDE_TOLERANCE, true) else DepthOrder.sort(it, GUI_SIDE_TOLERANCE) }
                val parts = FloatArray(pieces.count { !it.whole } * GuiOrder.PART)
                var part = 0
                for (piece in pieces) if (!piece.whole) for (point in piece.points) { point.copyInto(parts, part); part += GuiOrder.POINT }
                val result = GuiOrder(IntArray(pieces.size) { index -> pieces[index].let { if (it.whole) it.source else it.source.inv() } }, parts, quads.size)
                guiOrder[guiKey(quads, lookup.hash)] = result
                result
            }
        }
        val parts = ordered.parts
        var part = 0
        for (source in ordered.sources) {
            if (source >= 0) {
                val quad = quads[source]
                emit(quad, FloatArray(8) { if (it % 2 == 0) (0.5f + quad.positions[it / 2 * 3]) * size.x + offset.x else (0.5f - quad.positions[it / 2 * 3 + 1]) * size.y + offset.y }, quad.uv, quad.glintUV)
                continue
            }
            val quad = quads[source.inv()]
            val start = part
            part += GuiOrder.PART
            fun value(vertex: Int, index: Int) = parts[start + vertex * GuiOrder.POINT + index]
            val positions = FloatArray(8) { if (it % 2 == 0) value(it / 2, 0) * size.x + offset.x else value(it / 2, 1) * size.y + offset.y }
            val uv = PackedUVArray(FloatArray(4) { PackedUV.pack(value(it, 3), value(it, 4)) })
            emit(quad, positions, uv, if (quad.glintUV == null) null else FloatArray(8) { value(it / 2, 5 + it % 2) })
        }
    }

    private fun guiKey(quads: List<Quad>, hash: Int): GuiOrderKey {
        val data = FloatArray(quads.size * GuiOrder.KEY_VALUES)
        var index = 0
        for (quad in quads) {
            quad.positions.copyInto(data, index); index += 12
            for (vertex in 0 until 4) {
                data[index++] = quad.uv[vertex].u; data[index++] = quad.uv[vertex].v
            }
            val glint = quad.glintUV
            data[index++] = if (glint == null) 0.0f else 1.0f
            if (glint != null) glint.copyInto(data, index)
            index += 8
            data[index++] = if (quad.overlay) 1.0f else 0.0f
        }
        return GuiOrderKey(data, hash)
    }

    fun clip(positions: FloatArray, uv: PackedUVArray, bounds: FloatArray, emit: (FloatArray, PackedUVArray) -> Unit) =
        clip(positions, uv, null, bounds) { positions, uv, _ -> emit(positions, uv) }

    private fun inside(positions: FloatArray, bounds: FloatArray): Boolean {
        for (vertex in 0 until 4) {
            val x = positions[vertex * 2]
            val y = positions[vertex * 2 + 1]
            if (!(x >= bounds[0] && x <= bounds[2] && y >= bounds[1] && y <= bounds[3])) return false
        }
        return true
    }

    /** Rules 39 and 40: clips a projected quad to the item cell [bounds] (min x, min y, max x, max y), emitting the rest as quads. */
    fun clip(positions: FloatArray, uv: PackedUVArray, glintUV: FloatArray?, bounds: FloatArray, emit: (FloatArray, PackedUVArray, FloatArray?) -> Unit) {
        if (inside(positions, bounds)) return emit(positions, uv, glintUV)
        val width = if (glintUV != null) 6 else 4
        var polygon = List(4) { floatArrayOf(positions[it * 2], positions[it * 2 + 1], uv[it].u, uv[it].v, glintUV?.get(it * 2) ?: 0.0f, glintUV?.get(it * 2 + 1) ?: 0.0f) }
        for (edge in 0 until 4) {
            val axis = edge % 2
            val limit = bounds[edge]
            fun inside(point: FloatArray) = if (edge < 2) point[axis] >= limit else point[axis] <= limit
            val clipped = ArrayList<FloatArray>()
            for ((index, a) in polygon.withIndex()) {
                val b = polygon[(index + 1) % polygon.size]
                if (inside(a)) clipped += a
                if (inside(a) != inside(b)) {
                    val t = (limit - a[axis]) / (b[axis] - a[axis])
                    clipped += FloatArray(width) { a[it] + t * (b[it] - a[it]) }
                }
            }
            polygon = clipped
            if (polygon.size < 3) return
        }
        for (index in 1 until polygon.size - 1) {
            val corners = arrayOf(polygon[0], polygon[index], polygon[index + 1], polygon[index + 1])
            emit(
                FloatArray(8) { corners[it / 2][it % 2] },
                PackedUVArray(FloatArray(4) { PackedUV.pack(corners[it][2], corners[it][3]) }),
                if (glintUV == null) null else FloatArray(8) { corners[it / 2][4 + it % 2] },
            )
        }
    }

    /**
     * The layers transformed by their local and display transforms, offset by [offset], with each quad's light emission; [shade] bakes the face shade into the tint.
     * With [diffuse] the item shader shades them: nothing is baked and every quad is in emission order, so its winding gives the face normal.
     */
    fun world(context: RenderContext, state: ItemRenderState, stack: ItemStack, offset: Vec3f, consumer: BlockVertexConsumer, shade: Boolean = true, diffuse: Boolean = false) {
        collect(
            context, state, stack, !diffuse,
            endCube = { model, matrix ->
                val transformed = if (offset.x == 0.0f && offset.y == 0.0f && offset.z == 0.0f) matrix else MMat4f().apply {
                    translateAssign(offset)
                    this *= matrix
                }.unsafe
                consumer.addEndCube(transformed, model.effect)
            },
        ) { positions, uv, texture, tint, direction, glint, own, emission, glintUV, renderType ->
            val color = RGBColor(tint)
            val order = if (own && diffuse) REVERSED else IN_ORDER
            val shaded = direction?.takeIf { shade && !diffuse }?.let { TintUtil.calculateTint(color, it.shade) } ?: color
            val orderedPositions = FloatArray(12) { positions[order[it / 3] * 3 + it % 3] }
            val orderedUV = PackedUVArray(FloatArray(4) { uv.raw[order[it]] })
            val quadTint = shaded.with(alpha = tint ushr 24)
            consumer.glint(glint).addQuad(offset, orderedPositions, orderedUV, texture, 0xFF, quadTint, AmbientOcclusionUtil.EMPTY, emission, glintUV, renderType == ItemLayerRenderType.TRANSLUCENT)
        }
    }

    /** Draws [mesh], ordering translucent quads for [view] when it is a sorted item mesh; [view] maps item space into camera space. */
    fun drawMesh(mesh: Mesh, view: Mat4f) {
        if (mesh is SortedItemMesh) mesh.draw(view) else mesh.draw()
    }

    /** Draws a world [mesh] at [matrix], sorting from the camera eye rather than the camera's coarse world offset. */
    fun drawMesh(mesh: Mesh, context: RenderContext, matrix: Mat4f) {
        if (mesh !is SortedItemMesh) return mesh.draw()
        val eye = context.camera.view.view.eyePosition
        val offset = context.camera.offset.offset
        mesh.draw(matrix, (eye.x - offset.x).toFloat(), (eye.y - offset.y).toFloat(), (eye.z - offset.z).toFloat())
    }

    /** Whether a special item is a patterned shield with foil and so needs the separate final glint pass. */
    fun shieldGlintPass(type: String?, glint: Int) = type == "shield" && glint and Foil.OVERLAY != 0

    /** The glint mode of rendering/item-glint-dye for a layer's [GlintKind]. */
    fun glint(layer: ItemRenderState.Layer, stack: ItemStack) = when (layer.glint) {
        GlintKind.NONE -> 0
        GlintKind.SPECIAL -> Foil.SPECIAL
        GlintKind.STANDARD -> layer.special?.let { Foil.specialMode(listOf(it.path), stack) } ?: Foil.STANDARD
    }

    /** Emits each quad with whether it is in its own winding ([SpecialModel] quads) rather than emission order ([BakedFace]); [shade] bakes the axis shade into special model tints. */
    private fun collect(
        context: RenderContext,
        state: ItemRenderState,
        stack: ItemStack,
        shade: Boolean,
        endCube: ((SpecialModel.EndCube, Mat4f) -> Boolean)? = null,
        emit: (FloatArray, PackedUVArray, ShaderTexture, Int, Directions?, Int, Boolean, Int, FloatArray?, ItemLayerRenderType) -> Unit,
    ) {
        for (layer in state.layers) {
            val matrix = layer.transform(state.context)
            val glint = glint(layer, stack)
            for (quad in layer.quads) {
                val texture = quad.texture ?: continue
                val specialUV = if (glint and Foil.SPECIAL != 0) specialUV(quad.positions, quad.direction, state.context) else null
                emit(transform(matrix, quad.positions), UnpackedUVArray(quad.uv).pack(), texture, layer.tint(quad.tintIndex), quad.direction, glint, false, quad.lightEmission, specialUV, layer.renderType)
            }
            val type = layer.special ?: continue
            val model = special(context, type, layer.specialData ?: continue, stack, layer.specialModel) ?: continue
            if (model is SpecialModel.EndCube && endCube?.invoke(model, matrix) == true) continue
            val collector = Collector { positions, uv, texture, tint ->
                val mode = (texture as? GlintTexture)?.mode ?: 0
                val base = (texture as? GlintTexture)?.texture ?: texture
                emit(positions.copyOf(), PackedUVArray(uv.raw.copyOf()), base, tint.rgb or (0xFF shl 24), null, mode, true, 0, null, layer.renderType)
            }
            model.emit(context.textures.static, matrix, collector, shade, glint)
        }
    }

    private fun specialUV(positions: FloatArray, direction: Directions, context: DisplayContext): FloatArray {
        val normal = direction.vectorf
        val uv = FloatArray(8)
        for (vertex in 0 until 4) {
            val point = ItemGlint.specialDecalUV(positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2], normal, context)
            uv[vertex * 2] = point.x; uv[vertex * 2 + 1] = point.y
        }
        return uv
    }

    private fun special(context: RenderContext, type: ResourceLocation, data: JsonObject, stack: ItemStack, cached: SpecialModel? = null): SpecialModel? {
        val model = cached ?: SpecialItemModels.create(type.path, data, stack, context.session?.registries) ?: return null
        if (model !is SpecialModel.PlayerHead) return model
        return model.copy(skin = stack.components[PROFILE]?.let { ProfileSkins.resolve(context, it) }?.takeIf { it.state == DynamicTextureState.LOADED })
    }

    /** The geometry vertices of a special model, in item space. */
    fun specialExtents(context: RenderContext, type: ResourceLocation, data: JsonObject, stack: ItemStack, cached: SpecialModel? = null): FloatArray {
        val model = cached ?: SpecialItemModels.create(type.path, data, stack, context.session?.registries) ?: return ItemRenderState.EMPTY_FLOATS
        val positions = ArrayList<Float>()
        model.emit(context.textures.static, ItemTransform.IDENTITY, Collector { quad, _, _, _ -> for (value in quad) positions += value })
        return positions.toFloatArray()
    }

    private fun interface Collector : BlockVertexConsumer {
        fun quad(positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, tint: RGBColor)

        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) = quad(positions, uv, texture, tint)
    }

    private fun transform(matrix: Mat4f, positions: FloatArray): FloatArray {
        val out = FloatArray(positions.size)
        for (vertex in 0 until positions.size / 3) {
            val point = ItemTransform.transformPoint(matrix, positions[vertex * 3], positions[vertex * 3 + 1], positions[vertex * 3 + 2])
            out[vertex * 3] = point.x; out[vertex * 3 + 1] = point.y; out[vertex * 3 + 2] = point.z
        }
        return out
    }

    /** The face normal of a quad in emission order, or in its own (counter-clockwise) winding when [own] (rule 31). */
    fun normal(positions: FloatArray, own: Boolean = false): Vec3f {
        val ax = positions[3] - positions[0]; val ay = positions[4] - positions[1]; val az = positions[5] - positions[2]
        val bx = positions[9] - positions[0]; val by = positions[10] - positions[1]; val bz = positions[11] - positions[2]
        var x = by * az - bz * ay; var y = bz * ax - bx * az; var z = bx * ay - by * ax
        val length = sqrt(x * x + y * y + z * z)
        if (length == 0.0f) return Vec3f(0.0f, 0.0f, 1.0f)
        val scale = if (own) -1.0f / length else 1.0f / length
        x *= scale; y *= scale; z *= scale
        return Vec3f(x, y, z)
    }

    private fun shade(color: Int, diffuse: Float): Int {
        val red = (((color shr 16) and 0xFF) * diffuse).toInt()
        val green = (((color shr 8) and 0xFF) * diffuse).toInt()
        val blue = ((color and 0xFF) * diffuse).toInt()
        return (color and 0xFF000000.toInt()) or (red shl 16) or (green shl 8) or blue
    }
}
