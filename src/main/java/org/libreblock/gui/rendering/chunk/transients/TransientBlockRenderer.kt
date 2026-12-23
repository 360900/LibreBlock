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

package org.libreblock.gui.rendering.chunk.transients

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.modding.event.events.TransientBlockEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.util.MonotonicClock
import java.util.*

/** Draws the transient blocks like moving piston blocks, without distance, frustum or section tests (spec other/gaps-8 statements 32 and 33). */
class TransientBlockRenderer(override val context: RenderContext) : WorldRenderer, AsyncRenderer {
    override val layers = LayerSettings()
    private val blocks = TransientBlocks.of(context)
    private val system by lazy { BlockEntityRenderSystem.of(context).apply { load() } }
    private val meshes = HashMap<Triple<BlockState, Biome?, BlockPosition>, Mesh?>()

    override fun init(latch: AbstractLatch) {
        context.events.listen<TransientBlockEvent> { blocks.add(it.position, it.state, it.arrival) }
    }

    override fun registerLayers() {
        layers.register(Layer, null, this::draw, skip = { blocks.empty })
    }

    override fun prepareDrawAsync() {
        val world = context.requireSession().world
        blocks.drain(MonotonicClock.millis) { world.biomes.lookup(it) }
    }

    /** Built like a moving piston block: tinted and seeded at its position, no neighbour culls a face. */
    private fun mesh(state: BlockState, biome: Biome?, position: BlockPosition): Mesh? = meshes.getOrPut(Triple(state, biome, position)) {
        val model = state.block.model ?: state.model ?: return@getOrPut null
        val builder = BlockMeshBuilder(context)
        builder.diffuse = true
        model.render(builder, state, context.tints.getMovingBlockTint(state, position, biome), null, null, Random(TerrainSeeds.seedPosition(state, position).hash))
        builder.bake().apply { load() }
    }

    private fun draw() {
        val entries = blocks.frame(MonotonicClock.millis)
        val used = HashSet<Triple<BlockState, Biome?, BlockPosition>>()
        if (entries.isNotEmpty()) {
            val shader = system.block
            shader.use()
            context.session?.world?.dimension?.let { shader.lights = CardinalLights.of(it) }
            for (entry in entries) {
                val state = entry.state ?: continue
                if (state.isAir()) continue
                used += Triple(state, entry.biome, entry.position)
                val mesh = mesh(state, entry.biome, entry.position) ?: continue
                context.system.set(BlockEntityRenderLogic.pistonSettings(state.block.model ?: state.model))
                shader.cutout = BlockEntityRenderLogic.pistonCutout(state.block.model ?: state.model)
                shader.matrix = MMat4f().apply { translateAssign(system.camera(entry.position)) }.unsafe
                shader.tint = system.color(BlockEntityRenderLogic.pistonLight(entry.position, system::light))
                mesh.draw()
            }
            shader.cutout = 0.0f
        }
        val iterator = meshes.entries.iterator()
        while (iterator.hasNext()) {
            val (key, mesh) = iterator.next()
            if (key in used) continue
            mesh?.dispose()
            iterator.remove()
        }
    }

    override fun unload() {
        for (mesh in meshes.values) mesh?.dispose()
        meshes.clear()
    }

    private object Layer : RenderLayer {
        override val settings = RenderSettings()
        // Draw after the breaking overlays and before the terrain and particles in the classic pass.
        override val priority get() = TranslucentLayer.priority - 1
    }

    companion object : RendererBuilder<TransientBlockRenderer> {
        override fun build(context: RenderContext) = TransientBlockRenderer(context)
    }
}
