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

package org.libreblock.gui.rendering.chunk.breaking

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.properties.offset.OffsetBlock
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.breaking.BlockBreakingProgress
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.breaking.mesh.BlockBreakShader
import org.libreblock.gui.rendering.chunk.breaking.mesh.BreakingMeshBuilder
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.MeshUtil.quadVertices
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import java.util.*

class BlockBreakRenderer(
    override val context: RenderContext,
    val animation: BreakAnimation,
) : WorldRenderer, AsyncRenderer {
    private val shader = context.system.shader.create(libreblock("chunk/breaking"), ::BlockBreakShader)
    override val layers = LayerSettings()
    private val lock = Lock.lock()

    private class Part(val mesh: Mesh, val translucent: Boolean) {
        /** Its vertices, for the shaders of a resource pack */
        val vertices by lazy(LazyThreadSafetyMode.NONE) { mesh.buffer.read() }
    }
    private class Instance(val key: Any, val parts: List<Part>) {
        var stage = 0
    }

    private var instances: Map<BlockPosition, Instance> = emptyMap()
    private val unloading = ArrayList<Mesh>()

    override fun postInit(latch: AbstractLatch) {
        shader.load()
    }

    override fun registerLayers() {
        layers.register(SolidDestroyLayer, shader, { draw(false) }, skip = { instances.values.none { instance -> instance.parts.any { !it.translucent } } })
        layers.register(TranslucentDestroyLayer, shader, { draw(true) }, skip = { instances.values.none { instance -> instance.parts.any { it.translucent } } })
    }

    override fun prepareDrawAsync() {
        val session = context.requireSession()
        val stages = session.world.breaking.stages()
        if (stages.isEmpty() && instances.isEmpty()) return
        val camera = context.camera.view.view.eyePosition
        val offset = context.camera.offset.offset
        val chunks = context.renderer[ChunkRenderer]
        val previous = instances
        val next = HashMap<BlockPosition, Instance>()
        for ((position, stage) in stages) {
            val state = session.world[position] ?: continue
            val model = BreakingOverlayLogic.extracted(position, camera) && BreakingOverlayLogic.model(state.block.identifier)
            val crumbling = chunks?.drawnBlockEntity(position)?.crumbling().orEmpty()
            if (!model && crumbling.isEmpty()) continue
            val sorted = !context.transparency.active
            val key = listOf(state, offset, model, crumbling, sorted)
            val instance = previous[position]?.takeIf { it.key == key } ?: build(position, state, key, model, crumbling, offset, sorted) ?: continue
            instance.stage = stage
            next[position] = instance
        }
        lock.locked {
            for ((position, instance) in previous) if (next[position] !== instance) unloading += instance.parts.map { it.mesh }
            instances = next
        }
    }

    private fun build(position: BlockPosition, state: BlockState, key: Any, model: Boolean, crumbling: List<BlockEntityRenderer.Crumbling>, offset: BlockPosition, sorted: Boolean): Instance? {
        val origin = Vec3f(position - offset)
        val parts = ArrayList<Part>()
        if (model) {
            val builder = BreakingMeshBuilder(context, sorted)
            var randomOffset = Vec3f.EMPTY
            if (BlockStateFlags.OFFSET in state.flags && state.block is OffsetBlock) {
                val raw = state.block.getModelOffset(position)
                randomOffset = Vec3f(TerrainSeeds.quantize(raw.x), TerrainSeeds.quantize(raw.y), TerrainSeeds.quantize(raw.z))
            }
            val random = RANDOM.get().apply { setSeed(TerrainSeeds.seedPosition(state, position).hash) }
            val blockModel = state.model ?: state.block.model
            blockModel?.render(builder, state, null, origin + randomOffset, null, random)
            builder.bakeOrNull()?.let { parts += Part(it, BreakingOverlayLogic.translucent(state)) }
        }
        for (part in crumbling.sortedBy { it.order }) {
            val builder = BreakingMeshBuilder(context, sorted)
            val consumer = Origin(builder, origin)
            val skin = part.skin
            if (skin != null) CodeModelEmitter.emit(part.model, part.matrix, consumer, skin, poses = part.poses)
            else CodeModelEmitter.emit(context.textures.static, part.model, part.matrix, consumer, poses = part.poses, texture = part.texture)
            builder.bakeOrNull()?.let { parts += Part(it, part.blending) }
        }
        return Instance(key, parts)
    }

    override fun unload() = lock.locked {
        for (mesh in unloading) mesh.dispose()
        unloading.clear()
        for (instance in instances.values) for (part in instance.parts) part.mesh.dispose()
        instances = emptyMap()
    }

    override fun postPrepareDraw() = lock.locked {
        for (mesh in unloading) if (mesh.state == MeshStates.LOADED) mesh.unload() else if (mesh.state == MeshStates.PREPARING) mesh.drop()
        unloading.clear()
        for (instance in instances.values) for (part in instance.parts) if (part.mesh.state == MeshStates.PREPARING) part.mesh.load()
    }

    private fun draw(translucent: Boolean) = lock.locked {
        val oit = context.transparency.active
        for (instance in instances.values) {
            for (part in instance.parts) {
                if (part.translucent != translucent || part.mesh.state != MeshStates.LOADED) continue
                val texture = animation[instance.stage, oit, part.translucent]?.takeIf { it.uploaded } ?: continue
                val effects = context.packEffects
                val cracks = part.vertices
                if (effects != null && cracks != null && effects.crumbling(cracks, texture)) continue
                shader.texture = texture.shaderId
                shader.textureEnd = texture.transformUV(Vec2f(1.0f, 1.0f))
                if (effects != null) {
                    val vertices = cracks?.let { it.size / 6 } ?: part.mesh.buffer.quadVertices()
                    effects.skipWorld(vertices, PackShaderFamilies.BLOCK.stride)
                }
                part.mesh.draw()
            }
        }
    }

    /** Block entity model quads arrive in block space with CCW winding; flip to CW block-model winding so normals and culling match. */
    private class Origin(private val builder: BreakingMeshBuilder, private val origin: Vec3f) : BlockVertexConsumer {
        override fun ensureSize(primitives: Int) = builder.ensureSize(primitives)

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            builder.addQuad(origin, BreakingOverlayLogic.flipQuad(positions), uv, texture, light, tint, ao)
        }
    }

    /** Translucent blocks' overlays go through the improved transparency pass, which replaces the blend and the depth bias (rendering/terrain rules 109 and 110) */
    private class DestroyLayer(override val priority: Int, override val transparency: LayerTransparency) : RenderLayer {
        override val settings = RenderSettings(
            blending = true,
            sourceRGB = BlendingFunctions.DESTINATION_COLOR,
            destinationRGB = BlendingFunctions.SOURCE_COLOR,
            sourceAlpha = BlendingFunctions.ONE,
            destinationAlpha = BlendingFunctions.ZERO, // rendering/block-breaking-outline 19: replace alpha, not depth
            depthMask = false,
            polygonOffset = true,
            polygonOffsetFactor = BreakingOverlayLogic.DEPTH_BIAS_SLOPE,
            polygonOffsetUnit = BreakingOverlayLogic.DEPTH_BIAS_CONSTANT,
        )
    }

    companion object : RendererBuilder<BlockBreakRenderer> {
        private val RANDOM = ThreadLocal.withInitial { Random() }
        internal val SolidDestroyLayer: RenderLayer = DestroyLayer(1350, LayerTransparency.OPAQUE)
        internal val TranslucentDestroyLayer: RenderLayer = DestroyLayer(TranslucentLayer.priority - 2, LayerTransparency.TRANSLUCENT) // after translucent blocks and items, before transient blocks and translucent terrain

        fun expired(age: Long, updated: Long) = BlockBreakingProgress.expired(age, updated)

        override fun build(context: RenderContext): BlockBreakRenderer? {
            val animation = ignoreAll { BreakAnimation.load(context.textures) } ?: return null

            return BlockBreakRenderer(context, animation)
        }
    }
}
