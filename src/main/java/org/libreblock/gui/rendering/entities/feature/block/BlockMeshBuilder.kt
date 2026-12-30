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

package org.libreblock.gui.rendering.entities.feature.block

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.EndCubeEffect
import org.libreblock.gui.rendering.chunk.entities.model.EndCubePass
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.glint.GlintTexture
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.item.SortedItemMesh
import org.libreblock.gui.rendering.shader.pack.model.PackItemVertices
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadConsumer.Companion.iterate
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

/** With [emission], the light emission of each quad is kept in the top bits of its tint (rendering/first-person-light 10.2). */
class BlockMeshBuilder(context: RenderContext, private val emission: Boolean = false, private val splitOverlay: Boolean = true) : QuadMeshBuilder(context, BlockMeshStruct), BlockVertexConsumer {
    private var overlay: BlockMeshBuilder? = null
    val endCubes: MutableList<EndCubePass> = ArrayList()

    /** The number of quads added to this mesh. */
    val quads: Int
        get() = (_data?.size ?: 0) / (4 * BlockMeshStruct.floats)

    private var sortCentres: FloatArray? = null
    private var sortTranslucent: BooleanArray? = null
    private var sortCount = 0
    private val pack = if (context.packModels != null) PackItemVertices.Builder() else null

    /** Whether the added quads are those of a special model */
    var special = false

    /** While set, the added quads are in their own counter-clockwise winding and the shader shades them by their normal in the level. */
    var diffuse = false

    override var shaded = true

    /** Quads with this texture are left out. */
    var skipped: ShaderTexture? = null

    override fun addEndCube(matrix: Mat4f, effect: EndCubeEffect): Boolean {
        endCubes += EndCubePass(effect, matrix)
        return true
    }

    inline fun addVertex(x: Float, y: Float, z: Float, uv: PackedUV, texture: ShaderTexture, tint: RGBColor, glintU: Float = 0.0f, glintV: Float = 0.0f, alpha: Float = 1.0f) = data.add(
        x, y, z,
        uv.raw,
        texture.shaderId.buffer(),
        tint.rgb.buffer(),
        glintU, glintV,
        alpha,
    )

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
        addQuad(offset, positions, uv, texture, light, tint.rgba(), ao, 0, null)
    }

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray, emission: Int, glintUV: FloatArray?) =
        addQuad(offset, positions, uv, texture, light, tint.rgba(), ao, emission, glintUV)

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray?) =
        addQuadInternal(offset, positions, uv, texture, light, tint, ao, emission, glintUV, null)

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray?, translucent: Boolean) =
        addQuadInternal(offset, positions, uv, texture, light, tint, ao, emission, glintUV, translucent)

    private fun addQuadInternal(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray?, translucent: Boolean?) {
        if (texture === skipped) return
        val glint = texture as? GlintTexture
        if (splitOverlay && glint != null && glint.mode and ItemGlint.OVERLAY != 0) {
            (overlay ?: BlockMeshBuilder(context, this.emission, splitOverlay = false).also { overlay = it })
                .also { it.special = special }
                .addQuad(offset, positions, uv, texture, light, tint, ao, emission, glintUV)
            return
        }
        if (translucent != null) recordCentre(offset, positions, translucent)
        ensureSize(1)
        pack?.add(positions, offset, { uv[it].u }, { uv[it].v }, texture, tint.rgba, emission, glintUV, !diffuse, special)
        held.add(texture)
        val color = when {
            this.emission -> emissive(tint.rgb(), emission)
            diffuse -> RGBColor((tint.rgb().rgb and 0xFFFFFF) or DIFFUSE)
            else -> tint.rgb()
        }
        iterate {
            val vertexOffset = it * Vec3f.LENGTH
            addVertex(
                offset.x + positions[vertexOffset], offset.y + positions[vertexOffset + 1], offset.z + positions[vertexOffset + 2],
                uv[it],
                texture,
                color,
                glintUV?.get(it * 2) ?: 0.0f, glintUV?.get(it * 2 + 1) ?: 0.0f,
                tint.alphaf,
            )
        }
        addIndexQuad(!diffuse, diffuse)
    }

    private fun recordCentre(offset: Vec3f, positions: FaceVertexData, translucent: Boolean) {
        val index = sortCount
        var centres = sortCentres
        if (centres == null) {
            centres = FloatArray(INITIAL_SORT_QUADS * 3)
            sortCentres = centres
            sortTranslucent = BooleanArray(INITIAL_SORT_QUADS)
        } else if ((index + 1) * 3 > centres.size) {
            val size = maxOf(centres.size * 2, (index + 1) * 3)
            centres = centres.copyOf(size)
            sortCentres = centres
            sortTranslucent = sortTranslucent!!.copyOf(size / 3)
        }
        centres[index * 3] = (positions[0] + positions[3] + positions[6] + positions[9]) * 0.25f + offset.x
        centres[index * 3 + 1] = (positions[1] + positions[4] + positions[7] + positions[10]) * 0.25f + offset.y
        centres[index * 3 + 2] = (positions[2] + positions[5] + positions[8] + positions[11]) * 0.25f + offset.z
        sortTranslucent!![index] = translucent
        sortCount = index + 1
    }

    /** End cubes are drawn apart from the mesh, anywhere. */
    override fun radius(): Float = if (endCubes.isNotEmpty()) Float.MAX_VALUE else maxOf(super.radius(), overlay?.radius() ?: 0.0f)

    /** The mesh, or null without anything to draw; the builder is freed either way. */
    fun bakeOrNull(): Mesh? {
        if (quads == 0 && overlay == null && endCubes.isEmpty()) return drop().let { null }
        return bake()
    }

    override fun bake(): Mesh {
        val count = quads
        if (count == 0 && overlay == null && endCubes.isNotEmpty()) return CubesOnlyMesh(createVertexBuffer())
        val centres = sortCentres
        if (centres != null) check(sortCount == count) { "Item quad sort data ($sortCount) does not match the $count quads of the mesh" }
        val flags = sortTranslucent
        val sorted = centres != null && (0 until count).any { flags!![it] }
        val centred = if (sorted) centres.copyOf(count * 3) else null
        val translucent = if (sorted) flags!!.copyOf(count) else null
        val indices = if (sorted) _index?.let { index -> IntArray(index.size) { index[it] } } else null
        val base = super.bake()
        val overlay = overlay
        base.item = pack?.build(overlay?.pack?.build(null))
        val mesh = if (overlay != null) GlintOverlayMesh(base, overlay.bake(), context) else base
        if (!sorted) return mesh
        check(indices != null) { "Item mesh has translucent quads but no indices" }
        return SortedItemMesh(mesh, indices, centred!!, translucent!!)
    }

    override fun drop(free: Boolean) {
        super.drop(free)
        overlay?.drop(free)
    }

    data class BlockMeshStruct(
        val position: Vec3f,
        val uv: PackedUV,
        val texture: ShaderTexture,
        val tint: RGBColor,
        val glint: Vec2f,
        val alpha: Float,
    ) {
        companion object : MeshStruct(BlockMeshStruct::class)
    }

    companion object {
        private const val INITIAL_SORT_QUADS = 16
        const val DIFFUSE = 1 shl 28

        /** [tint] with [emission] in bits 24 to 27, as the held item shader reads it. */
        fun emissive(tint: RGBColor, emission: Int) = RGBColor((tint.rgb and 0xFFFFFF) or ((emission and 0x0F) shl 24))
    }

    /** Stands for a model of end cubes only, which draw on their own: nothing is uploaded. */
    private class CubesOnlyMesh(buffer: VertexBuffer) : Mesh(buffer) {
        override fun load() {
            assert(state == MeshStates.PREPARING) { "Invalid mesh state: $state" }
            state = MeshStates.LOADED
        }

        override fun unload() {
            assert(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
            state = MeshStates.UNLOADED
            buffer.drop()
        }

        override fun draw() = Unit
    }

    private class GlintOverlayMesh(base: Mesh, private val overlay: Mesh, private val context: RenderContext) : Mesh(base.buffer) {
        init {
            item = base.item
        }

        override fun load() {
            super.load()
            overlay.load()
        }

        override fun unload() {
            super.unload()
            overlay.unload()
        }

        override fun draw() {
            val previous = context.system.settings
            super.draw()
            context.system.reset(
                faceCulling = false,
                blending = true,
                depthMask = false,
                depth = DepthFunctions.EQUAL,
                sourceRGB = BlendingFunctions.SOURCE_COLOR,
                destinationRGB = BlendingFunctions.ONE,
                sourceAlpha = BlendingFunctions.ZERO,
                destinationAlpha = BlendingFunctions.ONE,
            )
            overlay.draw()
            context.system.set(previous)
        }

        override fun drop() {
            if (state == MeshStates.PREPARING) {
                super.drop()
                overlay.drop()
            }
        }

        override fun dispose() {
            when (state) {
                MeshStates.PREPARING -> drop()
                MeshStates.LOADED -> unload()
                MeshStates.UNLOADED -> Unit
            }
            overlay.dispose()
        }
    }
}
