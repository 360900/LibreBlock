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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextMeshBuilder
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextShader
import org.libreblock.gui.rendering.entities.feature.text.WorldTextMesh
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.util.mesh.Mesh

/** The billboard text meshes of debug labels, one per distinct text, rebuilt when the fonts change. */
class LabelTexts(private val context: RenderContext) {
    private val texts = HashMap<String, Text>()
    private var fonts = -1

    class Text(val mesh: Mesh, val width: Float)

    operator fun get(text: String) = texts[text]

    /** Builds the missing meshes before the frame's glyph upload, so glyphs a label draws for the first time are on their page when it draws. */
    fun prepare(labels: Iterable<String>) {
        if (fonts != context.fontRevision) unload()
        fonts = context.fontRevision
        for (label in labels) texts.getOrPut(label) {
            val builder = BillboardTextMeshBuilder(context)
            val info = ChatComponentRenderer.render3d(context, BillboardTextFeature.PROPERTIES, BillboardTextFeature.MAX_SIZE, builder, ChatComponent.of(label), null)
            Text(builder.bake().apply { load() }, info.size.x)
        }
    }

    fun unload() {
        texts.values.forEach { it.mesh.unload() }
        texts.clear()
    }

    companion object {
        /** Draws a label [mesh] in [color] with [shader], which is in use, or with the text shader of a resource pack */
        fun draw(context: RenderContext, shader: BillboardTextShader, mesh: Mesh, matrix: Mat4f, color: RGBColor) {
            if ((mesh as? WorldTextMesh)?.draw(context, null, matrix, LightLevel.MAX, shader.fogged == 0, color) == true) return
            shader.tint = color
            shader.matrix = matrix
            mesh.draw()
        }
    }
}
