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

package org.libreblock.gui.rendering.gui.test

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

/** Records the chars and rectangular quads drawn into it; positions are copied, the consumer is handed unsafe vectors. */
class RecordingGuiConsumer : GuiVertexConsumer {
    val chars = mutableListOf<Char>()
    val quads = mutableListOf<Quad>()

    override fun ensureSize(primitives: Int) = Unit

    override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit

    override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        quads += Quad(Vec2f(startX, startY), Vec2f(endX, endY), texture, Vec2f(uvStartX, uvStartY), tint, Vec2f(uvEndX, uvEndY), options)
    }

    override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
        quads += Quad(Vec2f(start.x, start.y), Vec2f(end.x, end.y), null, Vec2f.EMPTY, tint)
    }

    override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
        chars += Char(Vec2f(start.x, start.y), Vec2f(end.x, end.y), tint)
    }

    fun clear() {
        chars.clear()
        quads.clear()
    }

    class Char(val start: Vec2f, val end: Vec2f, val tint: RGBAColor) {
        override fun toString() = "Char($start..$end, $tint)"
    }

    class Quad(val start: Vec2f, val end: Vec2f, val texture: ShaderTexture?, val uvStart: Vec2f, val tint: RGBAColor, val uvEnd: Vec2f = Vec2f.EMPTY, val options: GUIVertexOptions? = null) {
        override fun toString() = "Quad($start..$end, $tint)"
    }
}
