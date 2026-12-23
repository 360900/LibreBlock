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
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.MovingBlockMesh
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.modding.event.events.TransientBlockEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.util.MonotonicClock

/** Draws the transient blocks like moving piston blocks, without distance, frustum or section tests. */
class TransientBlockRenderer(override val context: RenderContext, private val clock: () -> Long = { MonotonicClock.millis }) : WorldRenderer, AsyncRenderer {
    override val layers = LayerSettings()
    private val blocks = TransientBlocks.of(context)
    private val meshes = HashMap<BlockPosition, MovingBlockMesh>()
    private var frame: List<Drawn>? = null

    override fun init(latch: AbstractLatch) {
        context.events.listen<TransientBlockEvent> { blocks.add(it.position, it.state, it.arrival) }
    }

    override fun registerLayers() {
        for (layer in LAYERS) layers.register(layer, null, { draw(layer.transparency == LayerTransparency.TRANSLUCENT) }, skip = { blocks.empty })
    }

    override fun prepareDrawAsync() {
        val world = context.requireSession().world
        blocks.drain(clock()) { world.biomes.lookup(it) }
    }

    override fun prePrepareDraw() {
        frame = null
    }

    /** The blocks of this frame, taken when its first stage draws: removals, expiry and meshes are decided once, so every stage draws the same blocks. */
    private fun frame(): List<Drawn> = frame ?: extract().also { frame = it }

    private fun extract(): List<Drawn> {
        val drawn = ArrayList<Drawn>()
        val used = HashSet<BlockPosition>()
        for (entry in blocks.frame(clock())) {
            val state = entry.state ?: continue
            if (state.isAir()) continue
            used += entry.position
            val mesh = meshes.getOrPut(entry.position) { MovingBlockMesh(context) }.get(state, entry.position, entry.biome) ?: continue
            drawn += Drawn(entry.position, mesh, state.block.model ?: state.model)
        }
        val iterator = meshes.entries.iterator()
        while (iterator.hasNext()) {
            val (key, mesh) = iterator.next()
            if (key in used) continue
            mesh.dispose()
            iterator.remove()
        }
        return drawn
    }

    /** Draws the blocks whose moving block pipeline is [translucent] or not. */
    private fun draw(translucent: Boolean) {
        val blocks = frame().filter { BlockEntityRenderLogic.pistonSettings(it.model).blending == translucent }
        if (blocks.isEmpty()) return
        val system = BlockEntityRenderSystem.of(context).apply { load() }
        for (block in blocks) {
            val matrix = MMat4f().apply { translateAssign(system.camera(block.position)) }.unsafe
            system.drawMovingBlock(block.mesh, matrix, block.model)
        }
    }

    override fun unload() {
        for (mesh in meshes.values) mesh.dispose()
        meshes.clear()
        frame = null
    }

    private class Drawn(val position: BlockPosition, val mesh: Mesh, val model: BlockRender?)

    private class Layer(override val priority: Int, override val transparency: LayerTransparency) : RenderLayer {
        override val settings = RenderSettings()
    }

    companion object : RendererBuilder<TransientBlockRenderer> {
        /** After the breaking overlays of their phase: solid blocks with the solid geometry, translucent ones before the terrain and particles. */
        private val LAYERS = listOf(Layer(1351, LayerTransparency.OPAQUE), Layer(TranslucentLayer.priority - 1, LayerTransparency.TRANSLUCENT))

        override fun build(context: RenderContext) = TransientBlockRenderer(context)
    }
}
