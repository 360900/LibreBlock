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

package org.libreblock.gui.rendering.map

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.map.MapRecord
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.shader.pack.text.PackTextCorners
import org.libreblock.gui.rendering.shader.pack.text.PackTextQuads
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.builder.quad.QuadMeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct

class MapMeshBuilder(context: RenderContext) : QuadMeshBuilder(context, MapMeshStruct) {

    /** The quads for the text shader of a resource pack; null while there is none */
    fun pack() = if (context.packText == null) null else PackTextQuads.Builder(context, PackTextCorners.BOTTOM_GLYPH, PackTextCorners.BOTTOM_RECTANGLE, pages = true).build(data.toArray())

    fun addVertex(x: Float, y: Float, z: Float, u: Float, v: Float, texture: ShaderTexture, tint: RGBAColor) {
        data.add(
            x, y, z,
            u, v,
            texture.shaderId.buffer(),
            tint.rgba.buffer(),
        )
    }

    fun addQuad(vertices: Array<MapGeometry.QuadVertex>, texture: ShaderTexture, tint: RGBAColor = ChatColors.WHITE) {
        for (v in vertices) {
            val u = texture.transformU(v.u)
            val vt = texture.transformV(v.v)
            addVertex(v.x, v.y, v.z, u, vt, texture, tint)
        }
        addIndexQuad(front = false, reverse = true)
    }

    fun addRawQuad(
        x0: Float, y0: Float, x1: Float, y1: Float, z: Float,
        texture: ShaderTexture,
        u0: Float, v0: Float, u1: Float, v1: Float,
        tint: RGBAColor,
    ) {
        addVertex(x0, y1, z, u0, v1, texture, tint)
        addVertex(x1, y1, z, u1, v1, texture, tint)
        addVertex(x1, y0, z, u1, v0, texture, tint)
        addVertex(x0, y0, z, u0, v0, texture, tint)
        addIndexQuad(front = false, reverse = true)
    }

    fun addMapContent(
        record: MapRecord?,
        mapTexture: ShaderTexture?,
        atlas: MapDecorationsAtlas,
        frameOnly: Boolean,
        handBackground: Boolean,
    ) {
        if (handBackground) {
            val bg = if (record != null) atlas.backgroundCheckerboard else atlas.background
            addQuad(MapGeometry.HAND_BG_QUAD, bg, ChatColors.WHITE)
        }
        if (record == null || mapTexture == null) return

        addQuad(MapGeometry.MAP_QUAD, mapTexture, ChatColors.WHITE)
        val visible = MapGeometry.visibleDecorations(record, frameOnly)
        for ((index, pin) in visible.withIndex()) {
            val sprite = atlas.sprite(pin.type)
            addQuad(MapGeometry.decorationQuad(pin, index), sprite, ChatColors.WHITE)
        }

        val font = context.font
        val white = context.textures.whiteTexture
        for (pin in visible) {
            val name = pin.displayName ?: continue
            val info = TextRenderInfo(MAX_LABEL_SIZE)
            ChatComponentRenderer.render(TextOffset(), font, LABEL_PROPERTIES, info, null, null, name)
            val advance = info.size.x
            val layout = MapGeometry.decorationLabel(pin, advance)

            val bgX0 = layout.originX + layout.bgMinX * layout.scale
            val bgY0 = layout.originY + layout.bgMinY * layout.scale
            val bgX1 = layout.originX + layout.bgMaxX * layout.scale
            val bgY1 = layout.originY + layout.bgMaxY * layout.scale
            addRawQuad(
                bgX0, bgY0, bgX1, bgY1, layout.bgZ,
                white.texture,
                white.uvStart.x, white.uvStart.y, white.uvEnd.x, white.uvEnd.y,
                LABEL_BG_COLOR,
            )

            info.rewind()
            info.size.x = MAX_LABEL_SIZE.x
            val consumer = MapLabelCharConsumer(this, layout)
            ChatComponentRenderer.render(TextOffset(), font, LABEL_PROPERTIES, info, consumer, null, name)
        }
    }

    private class MapLabelCharConsumer(
        private val builder: MapMeshBuilder,
        private val layout: MapGeometry.LabelLayout,
    ) : CharVertexConsumer {
        private var z = layout.textZ

        /** The map faces along negative z. */
        override fun layer(z: Float) {
            this.z = layout.textZ - z
        }

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            builder.held.add(texture)
            val ox = layout.originX
            val oy = layout.originY
            val s = layout.scale

            builder.addVertex(ox + (start.x + bottomShift) * s, oy + end.y * s, z, uvStart.x, uvEnd.y, texture, tint)
            builder.addVertex(ox + (end.x + bottomShift) * s, oy + end.y * s, z, uvEnd.x, uvEnd.y, texture, tint)
            builder.addVertex(ox + (end.x + topShift) * s, oy + start.y * s, z, uvEnd.x, uvStart.y, texture, tint)
            builder.addVertex(ox + (start.x + topShift) * s, oy + start.y * s, z, uvStart.x, uvStart.y, texture, tint)
            builder.addIndexQuad(front = false, reverse = true)
        }

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            val ox = layout.originX
            val oy = layout.originY
            val s = layout.scale
            val white = builder.context.textures.whiteTexture
            builder.addRawQuad(
                ox + start.x * s, oy + start.y * s,
                ox + end.x * s, oy + end.y * s,
                z,
                white.texture,
                white.uvStart.x, white.uvStart.y, white.uvEnd.x, white.uvEnd.y,
                tint,
            )
        }
    }

    data class MapMeshStruct(
        val position: Vec3f,
        val uv: Vec2f,
        val texture: ShaderTexture,
        val tint: RGBAColor,
    ) {
        companion object : MeshStruct(MapMeshStruct::class)
    }

    companion object {
        val LABEL_PROPERTIES = TextRenderProperties(allowNewLine = false, shadow = false, charSpacing = CharSpacing(top = 0.0f, bottom = 0.0f))
        val MAX_LABEL_SIZE = Vec2f(4096.0f, LABEL_PROPERTIES.lineHeight)
        val LABEL_BG_COLOR = RGBAColor(0, 0, 0, 128)
    }
}
