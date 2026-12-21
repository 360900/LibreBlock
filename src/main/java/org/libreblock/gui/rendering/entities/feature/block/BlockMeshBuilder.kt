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
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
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

    /** While set, the added quads are in their own counter-clockwise winding and the shader shades them by their normal in the level. */
    var diffuse = false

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

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBAColor, ao: IntArray, emission: Int, glintUV: FloatArray?) {
        val glint = texture as? GlintTexture
        if (splitOverlay && glint != null && glint.mode and ItemGlint.OVERLAY != 0) {
            (overlay ?: BlockMeshBuilder(context, this.emission, splitOverlay = false).also { overlay = it })
                .addQuad(offset, positions, uv, texture, light, tint, ao, emission, glintUV)
            return
        }
        ensureSize(1)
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

    override fun bake(): Mesh {
        val overlay = overlay ?: return super.bake()
        return GlintOverlayMesh(super.bake(), overlay.bake(), context)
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
        const val DIFFUSE = 1 shl 28

        /** [tint] with [emission] in bits 24 to 27, as the held item shader reads it. */
        fun emissive(tint: RGBColor, emission: Int) = RGBColor((tint.rgb and 0xFFFFFF) or ((emission and 0x0F) shl 24))
    }

    private class GlintOverlayMesh(base: Mesh, private val overlay: Mesh, private val context: RenderContext) : Mesh(base.buffer) {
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
