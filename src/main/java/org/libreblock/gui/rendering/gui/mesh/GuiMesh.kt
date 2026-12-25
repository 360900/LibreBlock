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

package org.libreblock.gui.rendering.gui.mesh

import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.util.mesh.Mesh

/** A GUI mesh with quads of several [GuiBlend] modes, drawn run by run in order. */
open class GuiMesh(
    buffer: VertexBuffer,
    private val system: RenderSystem,
    val runs: List<Run>,
) : Mesh(buffer) {

    override fun draw() {
        for (run in runs) draw(run)
    }

    protected fun draw(run: Run) {
        if (run.blend != GuiBlend.NORMAL) run.blend.apply(system)
        buffer.draw(run.first, run.count)
        if (run.blend != GuiBlend.NORMAL) GuiBlend.NORMAL.apply(system)
    }

    /** [count] indices from [first] on */
    data class Run(val blend: GuiBlend, val first: Int, val count: Int)

    companion object {

        /** Runs of consecutive quads sharing a blend mode, read from the texture id of each quad's first vertex, or null when every quad blends normally. */
        inline fun runs(quads: Int, indicesPerQuad: Int, textureId: (quad: Int) -> Int): List<Run>? {
            var runs: MutableList<Run>? = null
            var start = 0
            var current = GuiBlend.NORMAL
            for (quad in 0..quads) {
                val blend = if (quad == quads) null else GuiBlend.of(textureId(quad))
                if (blend == current) continue
                if (blend != null && runs == null) {
                    runs = ArrayList()
                }
                if (quad > start) runs?.add(Run(current, start * indicesPerQuad, (quad - start) * indicesPerQuad))
                if (blend != null) current = blend
                start = quad
            }
            return runs
        }
    }
}
