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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityRenderGate
import org.libreblock.data.entities.block.ConduitBlockEntity
import org.libreblock.data.entities.block.container.LecternBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.properties.offset.OffsetBlock
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.breaking.BlockBreakingProgress
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.breaking.mesh.BlockBreakShader
import org.libreblock.gui.rendering.chunk.breaking.mesh.BreakingMeshBuilder
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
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

    private class Instance(val key: Any, val mesh: Mesh, val translucent: Boolean) {
        var stage = 0
    }

    private var instances: Map<BlockPosition, Instance> = emptyMap()
    private val unloading = ArrayList<Mesh>()

    override fun postInit(latch: AbstractLatch) {
        shader.load()
    }

    override fun registerLayers() {
        layers.register(SolidDestroyLayer, shader, { draw(false) }, skip = { instances.values.none { !it.translucent } })
        layers.register(TranslucentDestroyLayer, shader, { draw(true) }, skip = { instances.values.none { it.translucent } })
    }

    private fun entityForm(state: BlockState, entity: BlockEntity?): BlockStateForms.Form? {
        if (entity == null || BlockEntityRenderGate.offScreen(entity)) return null
        if (entity is LecternBlockEntity) {
            if (state.getOrNull(BlockProperties.LECTERN_BOOK) != true) return null
            val clockwise = when (state.getFacing()) {
                Directions.NORTH -> 270.0f
                Directions.EAST -> 0.0f
                Directions.SOUTH -> 90.0f
                else -> 180.0f
            }
            val matrix = MMat4f().apply {
                translateAssign(Vec3f(0.5f, 1.0625f, 0.5f))
                rotateYAssign(Math.toRadians(-clockwise.toDouble()).toFloat())
                rotateZAssign(Math.toRadians(67.5).toFloat())
                translateYAssign(-0.125f)
            }.unsafe
            return BlockStateForms.Form(SpecialModel.Book(1.5f, 0.1f, 0.9f), matrix)
        }
        return BlockStateForms.form(state)?.takeIf { BlockStateForms.crumbles(state) }
    }

    override fun prepareDrawAsync() {
        val session = context.requireSession()
        val stages = session.world.breaking.stages()
        if (stages.isEmpty() && instances.isEmpty()) return
        val camera = context.camera.view.view.eyePosition
        val offset = context.camera.offset.offset
        val viewDistance = session.world.view.viewDistance
        val previous = instances
        val next = HashMap<BlockPosition, Instance>()
        for ((position, stage) in stages) {
            val state = session.world[position] ?: continue
            val model = BreakingOverlayLogic.extracted(position, camera) && BreakingOverlayLogic.model(state.block.identifier)
            val entity = session.world.getBlockEntity(position)?.takeIf { !BlockEntityRenderGate.offScreen(it) && BlockEntityRenderGate.passes(it, camera, viewDistance) }
            val form = entityForm(state, entity)
            val activeConduit = entity is ConduitBlockEntity && entity.active
            if (!model && form == null) continue
            val key = listOf(state, offset, model, form != null, activeConduit)
            val instance = previous[position]?.takeIf { it.key == key } ?: build(position, state, key, model, form, activeConduit, offset) ?: continue
            instance.stage = stage
            next[position] = instance
        }
        lock.locked {
            for ((position, instance) in previous) if (next[position] !== instance) unloading += instance.mesh
            instances = next
        }
    }

    private fun build(position: BlockPosition, state: BlockState, key: Any, model: Boolean, form: BlockStateForms.Form?, activeConduit: Boolean, offset: BlockPosition): Instance? {
        val builder = BreakingMeshBuilder(context)
        val origin = Vec3f(position - offset)
        if (model) {
            var randomOffset = Vec3f.EMPTY
            if (BlockStateFlags.OFFSET in state.flags && state.block is OffsetBlock) {
                val raw = state.block.getModelOffset(position)
                randomOffset = Vec3f(TerrainSeeds.quantize(raw.x), TerrainSeeds.quantize(raw.y), TerrainSeeds.quantize(raw.z))
            }
            val random = RANDOM.get().apply { setSeed(TerrainSeeds.seedPosition(state, position).hash) }
            val blockModel = state.model ?: state.block.model
            builder.translucent = BreakingOverlayLogic.translucent(state)
            blockModel?.render(builder, state, null, origin + randomOffset, null, random)
        }
        if (form != null) {
            val consumer = Origin(builder, origin)
            when {
                activeConduit -> CodeModelEmitter.emit(context.textures.static, BlockEntityModels.CONDUIT_CAGE, form.matrix, consumer)
                form.model is SpecialModel.Banner -> {
                    for (submission in form.model.submissions().take(2)) {
                        CodeModelEmitter.emit(context.textures.static, submission.model, form.matrix, consumer, submission.tint, submission.poses, submission.texture)
                    }
                }
                else -> form.model.emit(context.textures.static, form.matrix, consumer)
            }
        }
        return Instance(key, builder.bake(), builder.translucent)
    }

    override fun unload() = lock.locked {
        for (mesh in unloading) mesh.dispose()
        unloading.clear()
        for (instance in instances.values) instance.mesh.dispose()
        instances = emptyMap()
    }

    override fun postPrepareDraw() = lock.locked {
        for (mesh in unloading) if (mesh.state == MeshStates.LOADED) mesh.unload() else if (mesh.state == MeshStates.PREPARING) mesh.drop()
        unloading.clear()
        for (instance in instances.values) if (instance.mesh.state == MeshStates.PREPARING) instance.mesh.load()
    }

    private fun draw(translucent: Boolean) = lock.locked {
        val oit = context.transparency.active
        for (instance in instances.values) {
            if (instance.translucent != translucent || instance.mesh.state != MeshStates.LOADED) continue
            val texture = animation[instance.stage, oit, translucent]?.takeIf { it.uploaded } ?: continue
            shader.texture = texture.shaderId
            shader.textureEnd = texture.transformUV(Vec2f(1.0f, 1.0f))
            instance.mesh.draw()
        }
    }

    /** Block entity model quads arrive in block space with CCW winding; flip to CW block-model winding so normals and culling match. */
    private class Origin(private val builder: BreakingMeshBuilder, private val origin: Vec3f) : BlockVertexConsumer {
        override fun ensureSize(primitives: Int) = builder.ensureSize(primitives)

        override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
            if (texture.transparency == TextureTransparencies.TRANSLUCENT) builder.translucent = true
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
        internal val TranslucentDestroyLayer: RenderLayer = DestroyLayer(TranslucentLayer.priority - 1, LayerTransparency.TRANSLUCENT)

        fun expired(age: Long, updated: Long) = BlockBreakingProgress.expired(age, updated)

        override fun build(context: RenderContext): BlockBreakRenderer? {
            val animation = ignoreAll { BreakAnimation.load(context.textures) } ?: return null

            return BlockBreakRenderer(context, animation)
        }
    }
}
