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

import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.GUIShader
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.util.mesh.Mesh

/** Consecutive GUI quads drawn in order, split by blend mode and by texture array on software. */
open class GuiMesh(
    buffer: VertexBuffer,
    private val system: RenderSystem,
    val runs: List<Run>,
    private val gui: GUIRenderer? = null,
) : Mesh(buffer) {

    override fun draw() {
        for (run in runs) draw(run)
    }

    protected fun draw(run: Run) {
        val current = if (run.unit >= 0) system.shader.shader as? GUIShader else null
        if (current != null) {
            val shader = if (gui == null) current else if (run.special) gui.shader else gui.basicShader ?: gui.shader
            if (shader !== current) shader.use()
            if (shader.basic && gui != null) shader.fontArrays = gui.context.textures.font.units
            shader.textureUnit = run.unit
        }
        if (run.blend != GuiBlend.NORMAL) run.blend.apply(system)
        buffer.draw(run.first, run.count)
        if (run.blend != GuiBlend.NORMAL) GuiBlend.NORMAL.apply(system)
    }

    /** [count] indices from [first] on; [unit] is -1 for a mixed-array draw, [special] indicates glint or the End portal effect. */
    data class Run(val blend: GuiBlend, val unit: Int, val first: Int, val count: Int, val special: Boolean = false)

    companion object {

        internal fun special(id: Int) = id and (ShaderTextureIds.END_PORTAL or ShaderTextureIds.END_GATEWAY or ShaderTextureIds.GLINT_MASK) != 0

        internal inline fun runs(quads: Int, indicesPerQuad: Int, splitArrays: Boolean, splitSpecial: Boolean = false, textureId: (quad: Int) -> Int): List<Run> {
            if (quads == 0) return emptyList()
            val runs = ArrayList<Run>()
            var start = 0
            val first = textureId(0)
            var blend = GuiBlend.of(first)
            var unit = if (splitArrays) ShaderTextureIds.array(first) else -1
            var special = splitSpecial && special(first)
            for (quad in 1 until quads) {
                val id = textureId(quad)
                val nextBlend = GuiBlend.of(id)
                val nextUnit = if (splitArrays) ShaderTextureIds.array(id) else -1
                val nextSpecial = splitSpecial && special(id)
                if (blend == nextBlend && unit == nextUnit && special == nextSpecial) continue
                runs += Run(blend, unit, start * indicesPerQuad, (quad - start) * indicesPerQuad, special)
                blend = nextBlend
                unit = nextUnit
                special = nextSpecial
                start = quad
            }
            runs += Run(blend, unit, start * indicesPerQuad, (quads - start) * indicesPerQuad, special)
            return runs
        }
    }
}
