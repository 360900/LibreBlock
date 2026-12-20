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

package org.libreblock.gui.rendering.font.renderer.component

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.bidi.BidiUtil
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshBuilder
import org.libreblock.gui.rendering.font.WorldCharConsumer
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer

interface ChatComponentRenderer<T : ChatComponent> {

    fun render(offset: TextOffset, fontManager: FontManager, properties: TextRenderProperties, info: TextRenderInfo, consumer: CharVertexConsumer?, options: GUIVertexOptions?, text: T): TextRenderResults

    fun calculatePrimitiveCount(text: T): Int

    companion object : ChatComponentRenderer<ChatComponent> {
        const val TEXT_BLOCK_RESOLUTION = 128

        /** A filled text rectangle (underline, strikethrough, background) drawn with the [white] glyph of the glyph pages; a plain quad before the first font build */
        fun CharVertexConsumer.addWhiteRectangle(start: Vec2f, end: Vec2f, color: RGBAColor, white: TextureGlyph?, options: GUIVertexOptions?) {
            if (white == null) addQuad(start, end, color, options) else addChar(start, end, white.texture, white.uvStart, white.uvEnd, 0.0f, 0.0f, color, options)
        }

        override fun render(offset: TextOffset, fontManager: FontManager, properties: TextRenderProperties, info: TextRenderInfo, consumer: CharVertexConsumer?, options: GUIVertexOptions?, text: ChatComponent): TextRenderResults {
            val language = fontManager.language()
            val visual = if (language != null && !language.preReload) BidiUtil.visual(text, language.rightToLeft) else if (text is BaseComponent) BaseComponent(TextVisit.styledPieces(text).toMutableList<ChatComponent>()) else text
            return renderVisual(offset, fontManager, properties, info, consumer, options, visual)
        }

        /** Renders text that is already in visual order */
        fun renderVisual(offset: TextOffset, fontManager: FontManager, properties: TextRenderProperties, info: TextRenderInfo, consumer: CharVertexConsumer?, options: GUIVertexOptions?, text: ChatComponent) = when (text) {
            is BaseComponent -> BaseComponentRenderer.render(offset, fontManager, properties, info, consumer, options, text)
            is TextComponent -> TextComponentRenderer.render(offset, fontManager, properties, info, consumer, options, text)
            is EmptyComponent -> TextRenderResults.OK
            else -> TODO("Don't know how to render ${text::class.java}")
        }

        fun render3d(context: RenderContext, position: Vec3f, properties: TextRenderProperties, rotation: Vec3f, maxSize: Vec2f, mesh: ChunkMeshBuilder, text: ChatComponent, light: Int): TextRenderInfo {
            val matrix = MMat4f().apply {
                translateAssign(position)
                rotateRadAssign(rotation)
                translateZAssign(-1.0f)
            }

            val primitives = calculatePrimitiveCount(text)
            mesh.ensureSize(primitives)

            val consumer = WorldCharConsumer(mesh, matrix.unsafe, light)
            return render3d(context, properties, maxSize, consumer, text, null)
        }

        fun render3d(context: RenderContext, properties: TextRenderProperties, maxSize: Vec2f, mesh: CharVertexConsumer, text: ChatComponent, background: RGBAColor? = RenderConstants.TEXT_BACKGROUND_COLOR) = render3d(context.font, properties, maxSize, mesh, text, background)

        fun render3d(fontManager: FontManager, properties: TextRenderProperties, maxSize: Vec2f, mesh: CharVertexConsumer, text: ChatComponent, background: RGBAColor? = RenderConstants.TEXT_BACKGROUND_COLOR): TextRenderInfo {
            val primitives = calculatePrimitiveCount(text)
            mesh.ensureSize(primitives)

            val info = TextRenderInfo(maxSize)
            render(TextOffset(), fontManager, properties, info, null, null, text)
            info.rewind()
            if (background != null) {
                val spacing = properties.charSpacing
                mesh.layer(FormattingProperties.LAYER_BACKGROUND)
                mesh.addWhiteRectangle(Vec2f(-properties.scale, (spacing.top - 1.0f) * properties.scale), Vec2f(info.size.x, info.size.y - (spacing.bottom - 1.0f) * properties.scale), background, fontManager.whiteGlyph, null)
            }
            val size = info.size.x
            info.size.x = maxSize.x // this allows font aligning

            render(TextOffset(), fontManager, properties, info, mesh, null, text)
            info.size.x = size

            return info
        }

        override fun calculatePrimitiveCount(text: ChatComponent) = when (text) {
            is BaseComponent -> BaseComponentRenderer.calculatePrimitiveCount(text)
            is TextComponent -> TextComponentRenderer.calculatePrimitiveCount(text)
            is EmptyComponent -> 0
            else -> TODO("Don't know how to render ${text::class.java}")
        }
    }
}
