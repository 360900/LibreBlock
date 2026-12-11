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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.properties.offset.OffsetBlock
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.breaking.mesh.BlockBreakShader
import org.libreblock.gui.rendering.chunk.breaking.mesh.BreakingMeshBuilder
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import org.libreblock.modding.event.events.BlockBreakAnimationEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import java.util.*
import kotlin.math.roundToInt

class BlockBreakRenderer(
    override val context: RenderContext,
    val animation: BreakAnimation,
) : WorldRenderer {
    private val shader = context.system.shader.create(libreblock("chunk/breaking"), ::BlockBreakShader)
    override val layers = LayerSettings()
    private val lock = Lock.lock()
    private val instances: HashMap<Int, BreakInstance> = HashMap()
    private val random = Random()

    override fun postInit(latch: AbstractLatch) {
        shader.load()
    }

    private fun unload(id: Int) {
        val existing = lock.locked { instances.remove(id) } ?: return
        if (existing.mesh.state == MeshStates.PREPARING) {
            return existing.mesh.drop()
        }
        context.queue += { existing.mesh.unload() }
    }

    private fun time() = context.requireSession().world.time.age

    private fun update(id: Int, position: BlockPosition, stage: Int) = lock.locked {
        if (!BreakingStages.isVisible(stage)) return unload(id)
        val state = context.requireSession().world[position] ?: return unload(id)

        val existing = instances[id]

        if (existing != null) {
            if (existing.position == position && existing.state == state) {
                existing.stage = stage
                existing.updated = time()
                return
            }
            unload(id)
        }
        while (instances.size >= MAX_INSTANCES) {
            unload(instances.keys.first())
        }
        val model = state.model ?: state.block.model
        val form = BlockStateForms.form(state)?.takeIf { BlockStateForms.crumbles(state) }
        if (model == null && form == null) return
        val builder = BreakingMeshBuilder(context)
        val offset = Vec3f(position - context.camera.offset.offset) // TODO: listen for offset changes

        if (model != null) {
            var blockOffset = Vec3f.EMPTY
            if (BlockStateFlags.OFFSET in state.flags && state.block is OffsetBlock) {
                val raw = state.block.getModelOffset(position)
                blockOffset = Vec3f(TerrainSeeds.quantize(raw.x), TerrainSeeds.quantize(raw.y), TerrainSeeds.quantize(raw.z))
            }
            builder.blockOffset = blockOffset
            random.setSeed(TerrainSeeds.seedPosition(state, position).hash)
            model.render(builder, state, null, offset + blockOffset, null, random)
        }
        form?.let { it.model.emit(context.textures.static, it.matrix, DecalConsumer(builder, offset)) }

        instances[id] = BreakInstance(position, state, stage, builder.bake(), time())
    }

    /** Drops cracks not updated for 400 ticks, checked every 20 ticks of world age (world/time-weather-sync, rule 8). */
    private fun expire() {
        val world = context.requireSession().world
        if (!world.runsNormally) return
        val age = world.time.age
        val expired = lock.locked { instances.filterValues { expired(age, it.updated) }.keys }
        for (id in expired) unload(id)
    }

    override fun init(latch: AbstractLatch) {
        context.requireSession().ticker += Runnable { expire() }
        context.events.listen<BlockBreakAnimationEvent> {
            val progress = it.progress
            if (progress == null) {
                unload(it.id)
                return@listen
            }
            update(it.id, it.position, (progress * (BreakingStages.STAGES - 1)).roundToInt())
        }
    }

    override fun registerLayers() {
        layers.register(SolidDestroyLayer, shader, { draw(false) }) { this.instances.isEmpty() }
        layers.register(BlockDestroyLayer, shader, { draw(true) }) { this.instances.isEmpty() }
    }

    override fun prePrepareDraw() = lock.locked {
        for (instance in instances.values) {
            if (instance.mesh.state == MeshStates.PREPARING) {
                instance.mesh.load()
            }
        }
    }

    private fun draw(translucent: Boolean) = lock.locked {
        val camera = context.requireSession().camera.entity.renderInfo.eyePosition
        val drawn: HashMap<BlockPosition, Pair<Int, BreakInstance>> = HashMap()
        for ((id, instance) in instances) {
            val current = drawn[instance.position]
            if (current == null || BreakingStages.wins(instance.stage, id, current.second.stage, current.first)) drawn[instance.position] = id to instance
        }
        for ((_, instance) in drawn.values) {
            if (!BreakingStages.isInRange(camera, instance.position)) continue
            if ((instance.state.model?.translucent == true) != translucent) continue

            if (instance.mesh.state == MeshStates.PREPARING) continue // created after preparing state
            val texture = animation[instance.stage] ?: continue
            shader.texture = texture.shaderId

            instance.mesh.draw()
        }
    }

    private object SolidDestroyLayer : RenderLayer {
        override val settings get() = BlockDestroyLayer.settings
        override val priority get() = TranslucentLayer.priority - 100
    }

    private object BlockDestroyLayer : RenderLayer {
        override val settings = RenderSettings(
            blending = true,
            sourceRGB = BlendingFunctions.DESTINATION_COLOR,
            destinationRGB = BlendingFunctions.SOURCE_COLOR,
            sourceAlpha = BlendingFunctions.ONE,
            destinationAlpha = BlendingFunctions.ZERO,
            depthMask = false,
            polygonOffset = true,
            polygonOffsetFactor = -1.0f,
            polygonOffsetUnit = -10.0f,
        )
        override val priority get() = TranslucentLayer.priority - 50
    }

    companion object : RendererBuilder<BlockBreakRenderer> {
        const val MAX_INSTANCES = 64

        fun expired(age: Long, updated: Long) = age % BreakingStages.EXPIRY_CHECK == 0L && BreakingStages.isExpired(age, updated)

        override fun build(context: RenderContext): BlockBreakRenderer? {
            val animation = ignoreAll { BreakAnimation.load(context.textures, context.environment.assets) } ?: return null

            return BlockBreakRenderer(context, animation)
        }
    }
}

/** Projects the break texture onto each block entity model face by its block-space position, as model UVs refer to entity textures. */
private class DecalConsumer(private val builder: BreakingMeshBuilder, private val offset: Vec3f) : BlockVertexConsumer {
    override fun ensureSize(primitives: Int) = builder.ensureSize(primitives)

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
        builder.addDecal(this.offset, positions, BlockEntityRenderLogic.decalUVs(positions))
    }
}
