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

package org.libreblock.gui.rendering.entities.feature.text

import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.shader.pack.text.PackText
import org.libreblock.gui.rendering.shader.pack.text.PackTextQuads
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.util.mesh.Mesh

/** A world text, which the depth-tested phases draw glyph page by glyph page. */
interface WorldText : FeatureDrawable {
    /** The shader ids of the glyph pages, in order of first use */
    val pages: List<Int>

    /** Whether the polygon offset display mode is used instead of the normal one */
    val polygonOffset: Boolean

    /** Draws only the quads of [page] */
    fun draw(page: Int)

    companion object {
        /** The draws of [texts]: submission order, but every quad of a glyph page and display mode comes at the first use of that pair. */
        fun merge(texts: List<WorldText>): List<Pair<WorldText, Int>> {
            val types = LinkedHashMap<Pair<Boolean, Int>, ArrayList<WorldText>>()
            for (text in texts) for (page in text.pages) types.getOrPut(Pair(text.polygonOffset, page)) { ArrayList() } += text
            return types.flatMap { (type, users) -> users.map { Pair(it, type.second) } }
        }
    }
}

/** A text mesh in emission order; [runs] are its consecutive quads on one glyph page. While the shader of a resource pack draws text it has its quads for that as [pack]. */
class WorldTextMesh(buffer: VertexBuffer, private val runs: List<Run>, private val pack: PackTextQuads? = null) : Mesh(buffer) {
    val pages = runs.map { it.page }.distinct()

    fun draw(page: Int) {
        for (run in runs) if (run.page == page) buffer.draw(run.first, run.count)
    }

    /** Draws the quads, only those of [page] if it is set, with the text shader of a resource pack under [matrix]; false if there is none and the caller has to draw them */
    fun draw(context: RenderContext, page: Int?, matrix: Mat4f, light: LightLevel, seeThrough: Boolean, tint: RGBColor? = null): Boolean {
        val pack = pack ?: return false
        return context.packText?.draw(listOf(pack), page, matrix, PackText.light(light), seeThrough, tint) == true
    }

    /** [count] indices from [first] on */
    data class Run(val page: Int, val first: Int, val count: Int)
}
