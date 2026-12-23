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

import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer as WorldTranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder

/** A gizmo mesh split by opacity: opaque runs draw in the parent layer, translucent runs (alpha < 255) in a [TranslucentLayer]. */
class GizmoMesh private constructor(buffer: VertexBuffer, private val runs: List<Run>) : Mesh(buffer) {
    private class Run(val first: Int, val count: Int, val translucent: Boolean)

    val hasTranslucent = runs.any { it.translucent }

    fun drawSolid() {
        for (run in runs) if (!run.translucent) buffer.draw(run.first, run.count)
    }

    fun drawTranslucent() {
        for (run in runs) if (run.translucent) buffer.draw(run.first, run.count)
    }

    internal class TranslucentLayer(override val priority: Int) : RenderLayer {
        override val settings = RenderSettings(
            blending = true,
            faceCulling = false,
            depthMask = false,
            sourceRGB = BlendingFunctions.SOURCE_ALPHA,
            destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
            sourceAlpha = BlendingFunctions.ONE,
            destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
        )
        override val transparency get() = LayerTransparency.TRANSLUCENT
    }

    internal class Builder<T : QuadMeshBuilder>(private val builder: T) {
        private val runs = mutableListOf<Run>()
        private var start = 0
        private var translucent = false

        private fun finishRun() {
            val end = builder._index?.size ?: 0
            if (end > start) runs += Run(start, end - start, translucent)
            start = end
        }

        inline fun add(color: RGBAColor, emit: T.(RGBAColor) -> Unit) {
            val next = color.alpha < 255
            if (next != translucent) {
                finishRun()
                translucent = next
            }
            builder.emit(color)
        }

        fun bake(): GizmoMesh {
            finishRun()
            return GizmoMesh(builder.bake().buffer, runs)
        }
    }

    companion object {
        val PRIORITY get() = WorldTranslucentLayer.priority - 5
    }
}
