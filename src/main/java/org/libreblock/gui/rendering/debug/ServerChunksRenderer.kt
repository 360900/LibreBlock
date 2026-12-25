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

package org.libreblock.gui.rendering.debug

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.markers.GameTestHighlightRenderer
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugHUDElement
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.singleplayer.SingleplayerSessions

/** The client's status of the chunks around the camera on a hosted world; the server process does not share its own. */
class ServerChunksRenderer(override val context: RenderContext) : WorldRenderer {
    override val layers = LayerSettings()
    private val texts = LabelTexts(context)
    private var chunks: List<Pair<ChunkPosition, String>> = emptyList()
    private var refreshed = 0L

    override fun postInit(latch: AbstractLatch) {
        // loads the shared text shader before the first frame
        context.shaders.billboardTextShader
    }

    override fun registerLayers() {
        layers.register(TextLayer, null, this::draw, skip = { chunks.isEmpty() })
    }

    override fun prePrepareDraw() {
        val session = context.requireSession()
        if (!context.debug.isEnabled(VISUALIZE_CHUNKS_ON_SERVER) || SingleplayerSessions.manager(session) == null) {
            chunks = emptyList()
            return
        }
        val now = System.nanoTime() / 1_000_000
        if (chunks.isEmpty() || now - refreshed >= REFRESH) {
            refreshed = now
            val center = session.camera.entity.physics.positionInfo.position.chunkPosition
            chunks = (-RADIUS..RADIUS).flatMap { x -> (-RADIUS..RADIUS).map { z -> ChunkPosition(center.x + x, center.z + z) } }.map { it to status(session.world.chunks[it]) }
        }
        texts.prepare(chunks.map { it.second })
    }

    private fun draw() {
        val shader = context.shaders.billboardTextShader
        shader.use()
        shader.fogged = 0
        val view = context.camera.view.view
        val offset = context.camera.offset.offset
        val y = (view.eyePosition.y * HEIGHT - offset.y).toFloat()
        for ((position, status) in chunks) {
            val text = texts[status] ?: continue
            val matrix = GameTestHighlightRenderer.textMatrix(Vec3f((position.x * 16 + 8 - offset.x).toFloat(), y, (position.z * 16 + 8 - offset.z).toFloat()), view.rotation, text.width, SCALE)
            LabelTexts.draw(context, shader, text.mesh, matrix, ChatColors.WHITE.rgb())
        }
    }

    override fun unload() = texts.unload()

    private object TextLayer : RenderLayer {
        override val settings get() = GameTestHighlightRenderer.TEXT
        override val priority get() = 10000
        override val oitPhase get() = RenderLayer.OitPhase.ON_TOP
    }

    companion object : RendererBuilder<ServerChunksRenderer> {
        private val VISUALIZE_CHUNKS_ON_SERVER = minecraft("visualize_chunks_on_server")
        const val RADIUS = 12
        const val REFRESH = 3000L
        const val SCALE = 2.4f
        const val HEIGHT = 0.85

        fun status(chunk: Chunk?) = "Client: " + when {
            chunk == null -> "0n/a"
            DebugHUDElement.isEmpty(chunk) -> " E"
            else -> ""
        }

        override fun build(context: RenderContext) = ServerChunksRenderer(context)
    }
}
