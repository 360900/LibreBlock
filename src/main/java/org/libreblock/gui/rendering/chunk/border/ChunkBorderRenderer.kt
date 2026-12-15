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

package org.libreblock.gui.rendering.chunk.border

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec3.i.Vec3i
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.debug.GizmoMesh
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.input.key.DebugKeyBindings.debugFeedback
import org.libreblock.gui.rendering.renderer.MeshSwapper
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.generic.LineShader
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.ScreenLineMeshBuilder
import org.libreblock.protocol.network.session.play.PlaySession

class ChunkBorderRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer, MeshSwapper<GizmoMesh> {
    override val layers = LayerSettings()
    private var offset = BlockPosition()
    private var chunkPosition: ChunkPosition? = null
    private var sectionHeight: Int = Int.MIN_VALUE

    override var mesh: GizmoMesh? = null
    private var top: Mesh? = null
    private var nextTop: Mesh? = null
    private var unloadTop = false

    override var nextMesh: GizmoMesh? = null
    override var unload = false
    private val shader = context.system.shader.create(libreblock("generic/line"), ::LineShader)

    override fun registerLayers() {
        layers.register(ChunkBorderLayer, shader, this::draw, skip = { mesh == null || !enabled })
        layers.register(GizmoMesh.TranslucentLayer(ChunkBorderLayer.priority), shader, this::drawOuter, skip = { mesh?.hasTranslucent != true || !enabled })
        layers.register(ChunkBorderTopLayer, shader, this::drawTop, skip = { top == null || !enabled })
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
    }

    override fun init(latch: AbstractLatch) {
        context.input.bindings.register(
            CHUNK_BORDER_TOGGLE_KEY_COMBINATION,
            KeyBinding(
                KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3),
                KeyActions.PRESS to setOf(KeyCodes.KEY_G),
            )
        ) {
            if (context.debugShortcuts?.crashSuppressing() == true) return@register
            if (context.reducedDebugInfo) return@register
            session.debugFeedback(if (context.debug.toggle(DebugEntries.CHUNK_BORDERS)) "debug.chunk_boundaries.on" else "debug.chunk_boundaries.off")
        }
    }

    private val enabled get() = context.debug.isEnabled(DebugEntries.CHUNK_BORDERS)

    override fun prepareDrawAsync() {
        if (!enabled) {
            this.unload = true
            this.unloadTop = true
            return
        }
        val position = session.camera.entity.physics.positionInfo.position
        val chunkPosition = position.chunkPosition
        val sectionHeight = position.sectionHeight
        val offset = context.camera.offset.offset
        if (chunkPosition == this.chunkPosition && sectionHeight == this.sectionHeight && this.offset == offset && mesh != null) {
            return
        }
        unload = true
        val dimension = context.requireSession().world.dimension
        val mesh = GizmoMesh.Builder(ScreenLineMeshBuilder(context))
        val top = ScreenLineMeshBuilder(context)
        for ((from, to, width, color) in lines(chunkPosition.x * 16, sectionHeight * 16, chunkPosition.z * 16, dimension.minY, dimension.maxY + 1, dimension.minY <= sectionHeight * 16 && sectionHeight * 16 <= dimension.maxY)) {
            val start = Vec3f(from.x - offset.x, from.y - offset.y, from.z - offset.z)
            val end = Vec3f(to.x - offset.x, to.y - offset.y, to.z - offset.z)
            val rgba = RGBAColor(color ushr 16 and 0xFF, color ushr 8 and 0xFF, color and 0xFF, color ushr 24)
            if (width < 0.0f) top.addLine(start, end, -width, rgba)
            else mesh.add(rgba) { addLine(start, end, width, it) }
        }

        this.chunkPosition = chunkPosition
        this.sectionHeight = sectionHeight
        this.offset = offset
        this.nextMesh = mesh.bake()
        this.nextTop = top.bake()
    }

    override fun unload() {
        super<MeshSwapper>.unload()
        top?.dispose()
        top = null
        nextTop?.dispose()
        nextTop = null
    }

    override fun postPrepareDraw() {
        super<MeshSwapper>.postPrepareDraw()
        if (unloadTop) {
            top?.unload()
            top = null
            unloadTop = false
        }
        val next = nextTop ?: return
        next.load()
        top?.unload()
        top = next
        nextTop = null
    }

    private fun uniforms() {
        val size = context.window.size
        shader.viewMatrix = context.camera.matrix.viewMatrix
        shader.projectionMatrix = context.camera.matrix.projectionMatrix
        shader.screenSize = Vec2f(size.x.toFloat(), size.y.toFloat())
        shader.lineWidth = 1.0f
        shader.color = ChatColors.WHITE
    }

    private fun draw() {
        uniforms()
        mesh?.drawSolid()
    }

    private fun drawOuter() {
        uniforms()
        mesh?.drawTranslucent()
    }

    private fun drawTop() {
        uniforms()
        top?.draw()
    }

    data class Line(val from: Vec3i, val to: Vec3i, val width: Float, val color: Int)

    private object ChunkBorderLayer : RenderLayer {
        override val settings = RenderSettings(
            blending = true,
            faceCulling = false,
            polygonOffset = true,
            polygonOffsetFactor = 1.0f,
            polygonOffsetUnit = 2.0f,
        )
        override val priority get() = 1500
    }


    private object ChunkBorderTopLayer : RenderLayer {
        override val settings = RenderSettings(depthTest = false, faceCulling = false)
        override val priority get() = 1501
        override val oitPhase get() = RenderLayer.OitPhase.ON_TOP
    }

    companion object : RendererBuilder<ChunkBorderRenderer> {
        private val CHUNK_BORDER_TOGGLE_KEY_COMBINATION = libreblock("toggle_chunk_borders")
        private const val OUTER = 0x7FFF0000
        private const val MAJOR = 0xFF3F3FFF.toInt()
        private const val CYAN = 0xFF009B9B.toInt()
        private const val YELLOW = 0xFFFFFF00.toInt()

        /** Chunk border lines of spec ui/debug-overlay, Behavior 8.2, for the chunk at ([x], [z]) and the section at [y]; widths are in pixels and a negative width is drawn on top. */
        fun lines(x: Int, y: Int, z: Int, minY: Int, maxY: Int, section: Boolean): List<Line> {
            val lines = mutableListOf<Line>()
            for (dx in intArrayOf(-16, 0, 16, 32)) for (dz in intArrayOf(-16, 0, 16, 32)) {
                val current = (dx == 0 || dx == 16) && (dz == 0 || dz == 16)
                lines += Line(Vec3i(x + dx, minY, z + dz), Vec3i(x + dx, maxY, z + dz), 4.0f, if (current) MAJOR else OUTER)
            }
            for (offset in 2 until 16 step 2) {
                val color = if (offset % 4 == 0) CYAN else YELLOW
                lines += Line(Vec3i(x + offset, minY, z), Vec3i(x + offset, maxY, z), 1.0f, color)
                lines += Line(Vec3i(x + offset, minY, z + 16), Vec3i(x + offset, maxY, z + 16), 1.0f, color)
                lines += Line(Vec3i(x, minY, z + offset), Vec3i(x, maxY, z + offset), 1.0f, color)
                lines += Line(Vec3i(x + 16, minY, z + offset), Vec3i(x + 16, maxY, z + offset), 1.0f, color)
            }
            for (height in minY..maxY step 2) lines += loop(x, height, z, 1.0f, if (Math.floorMod(height, 8) == 0) CYAN else YELLOW)
            for (height in minY..maxY step 16) lines += loop(x, height, z, 4.0f, MAJOR)
            if (section) {
                lines += loop(x, y, z, -1.0f, MAJOR)
                lines += loop(x, y + 16, z, -1.0f, MAJOR)
                for (dx in intArrayOf(0, 16)) for (dz in intArrayOf(0, 16)) lines += Line(Vec3i(x + dx, y, z + dz), Vec3i(x + dx, y + 16, z + dz), -1.0f, MAJOR)
            }
            return lines
        }

        private fun loop(x: Int, y: Int, z: Int, width: Float, color: Int) = listOf(
            Line(Vec3i(x, y, z), Vec3i(x + 16, y, z), width, color),
            Line(Vec3i(x + 16, y, z), Vec3i(x + 16, y, z + 16), width, color),
            Line(Vec3i(x + 16, y, z + 16), Vec3i(x, y, z + 16), width, color),
            Line(Vec3i(x, y, z + 16), Vec3i(x, y, z), width, color),
        )

        override fun build(context: RenderContext): ChunkBorderRenderer {
            return ChunkBorderRenderer(context.requireSession(), context)
        }
    }
}
