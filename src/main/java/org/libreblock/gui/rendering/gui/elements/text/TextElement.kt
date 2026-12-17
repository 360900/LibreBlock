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

package org.libreblock.gui.rendering.gui.elements.text

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.exception.Broken
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.component.TextComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.LineRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments.Companion.getOffset
import org.libreblock.gui.rendering.gui.elements.text.background.TextBackground
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.ScrollingLabel
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.horizontal
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.offset
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.spaceSize
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.vertical

/**
 * A simple UI element that draws text on the screen
 * A background color is supported, if set
 */
open class TextElement(
    guiRenderer: GUIRenderer,
    text: ChatComponent,
    background: TextBackground? = TextBackground.DEFAULT,
    parent: Element? = null,
    properties: TextRenderProperties = TextRenderProperties.DEFAULT,
) : Element(guiRenderer, ChatComponentRenderer.calculatePrimitiveCount(text)), Labeled {
    private var activeElement: TextComponent? = null
    lateinit var info: TextRenderInfo
        private set

    var background: TextBackground? = background
        set(value) {
            if (field == value) {
                return
            }
            field = value
            forceApply()
        }
    var properties: TextRenderProperties = properties
        set(value) {
            if (field == value) {
                return
            }
            field = value
            forceApply()
        }

    override var size: Vec2f
        get() {
            refreshFonts()
            return super.size
        }
        set(value) {}

    override var text: Any = text
        set(value) {
            chatComponent = ChatComponent.of(value, translator = IntegratedLanguage.LANGUAGE /*guiRenderer.context.requireSession().language*/) // Should the server be allowed to send LibreBlock namespaced translation keys?
            field = value
        }

    constructor(
        guiRenderer: GUIRenderer,
        text: Any,
        background: TextBackground? = TextBackground.DEFAULT,
        parent: Element? = null,
        properties: TextRenderProperties = TextRenderProperties.DEFAULT
    ) : this(guiRenderer, ChatComponent.of(text), background, parent, properties)

    private var empty: Boolean = true
    private var layoutText: ChatComponent = EmptyComponent
    private var obfuscated = false
    private var objects = false
    private var fonts = -1
    var onInsert: ((String) -> Unit)? = null

    var _chatComponent: ChatComponent = unsafeNull()
        set(value) {
            if (value == field) {
                return
            }
            field = value
            empty = value is EmptyComponent || value.message.isEmpty()
            updatePrefSize(value)
        }

    override var chatComponent: ChatComponent
        get() = _chatComponent
        protected set(value) {
            _chatComponent = value
            forceApply()
        }

    init {
        this._parent = parent
        this._chatComponent = ChatComponent.of(text)
        forceSilentApply()
    }

    private fun updatePrefSize(text: ChatComponent) {
        val prefSize = if (empty) MVec2f.EMPTY else {
            val info = TextRenderInfo(Vec2f.MAX)
            ChatComponentRenderer.render(TextOffset(), context.font, properties, info, null, null, text)
            MVec2f(info.size)
        }
        _prefSize = prefSize.withBackgroundSize().unsafe
    }

    private fun layout(text: ChatComponent, maxSize: MVec2f): ChatComponent {
        val wrap = properties.wordWrap && properties.allowNewLine && maxSize.x < Float.MAX_VALUE
        val language = context.font.language()
        val rightToLeft = language?.rightToLeft ?: false
        val reorder = language != null && !language.preReload && (rightToLeft || TextLayout.requiresReordering(text.message))
        if (!wrap && !reorder) return text
        val width = if (wrap) maxSize.x / properties.scale else Float.MAX_VALUE
        if (wrap) maxSize.x = Float.MAX_VALUE
        val result = BaseComponent()
        for ((index, line) in TextLayout.split(text, width, context.font).withIndex()) {
            if (index > 0) result += TextComponent("\n")
            val pieces = line.text.parts.filterIsInstance<TextComponent>()
            for (piece in if (reorder) TextLayout.visualOrder(pieces, rightToLeft) else pieces) result += piece
        }
        return result
    }

    /** Lays the text out again when the fonts were rebuilt since the last layout, so no size or line is kept from the old glyphs */
    private fun refreshFonts() {
        if (fonts == context.fontRevision) return
        updatePrefSize(_chatComponent)
        forceSilentApply()
    }

    private fun updateText(text: ChatComponent) {
        fonts = context.fontRevision
        val maxSize = MVec2f(maxSize).withBackgroundSize(-1.0f)
        val layout = if (empty) text else layout(text, maxSize)
        val info = TextRenderInfo(maxSize.unsafe)
        if (!empty) {
            ChatComponentRenderer.renderVisual(TextOffset(), context.font, properties, info, null, null, layout)
            info.rewind()
        }
        layoutText = layout
        obfuscated = !empty && TextLayout.obfuscated(layout)
        objects = !empty && TextLayout.pieces(layout).any { it is ObjectComponent }
        _size = MVec2f(info.size).withBackgroundSize().unsafe
        this.info = info
    }

    override fun forceSilentApply() {
        updateText(this._chatComponent)
        this.cacheUpToDate = false
    }

    override fun onChildChange(child: Element) = Broken("A TextElement can not have a child!")

    private fun GuiVertexConsumer.renderBackground(background: TextBackground, properties: TextRenderProperties, info: TextRenderInfo, offset: Vec2f, options: GUIVertexOptions?) {
        val start = MVec2f()
        val end = MVec2f()

        val lineHeight = properties.lineHeight

        for ((index, line) in info.lines.withIndex()) {
            start.x = offset.x + properties.alignment.getOffset(info.size.x, line.width)
            start.y = offset.y + (index * lineHeight) + (maxOf(index - 1, 0) * properties.lineSpacing)

            end.x = start.x + line.width + background.size.horizontal
            end.y = start.y + lineHeight + background.size.vertical


            addQuad(start.unsafe, end.unsafe, context.textures.whiteTexture, background.color, options)
        }
    }

    override fun render(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        refreshFonts()
        super.render(offset, consumer, options)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (empty) return
        refreshFonts()
        if (obfuscated || (objects && TextLayout.pending(layoutText, context.font))) GuiAnimation.mark()
        val info = this.info
        val properties = this.properties
        val initialOffset = offset + margin.offset
        val textOffset = MVec2f(initialOffset)

        this.background?.let {
            consumer.renderBackground(it, properties, info, initialOffset, options)
            textOffset += it.size.offset
        }

        consumer.ensureSize(ChatComponentRenderer.calculatePrimitiveCount(layoutText))

        ChatComponentRenderer.renderVisual(TextOffset(textOffset.unsafe), context.font, properties, info, consumer, options, layoutText)
        info.rewind()
    }

    /** Draws the text as a scrolling label in the box ([left], [top]) to ([right], [bottom]) relative to [offset]: centred when it fits, else moving and clipped to the box (ui/widgets statement 29) */
    fun renderLabel(offset: Vec2f, left: Int, right: Int, top: Int, bottom: Int, consumer: GuiVertexConsumer, options: GUIVertexOptions?, centre: Int = (left + right) / 2) {
        val width = size.x.toInt()
        val position = offset + Vec2f(ScrollingLabel.textLeft(left, right, centre, width, ScrollingLabel.clock()).toFloat(), ScrollingLabel.textTop(top, bottom) - properties.charSpacing.top * properties.scale)
        if (width <= right - left) return render(position, consumer, options)
        GuiAnimation.mark()
        render(position, consumer.scissor(offset.x + left, offset.y + top, offset.x + right, offset.y + bottom), options)
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (action != MouseActions.PRESS || button != MouseButtons.LEFT) {
            return true
        }
        val pair = getTextComponentAt(position) ?: return false
        val insert = onInsert
        if (insert != null && guiRenderer.isKeyDown(ModifierKeys.SHIFT)) {
            pair.first.insertion?.let(insert)
            return true
        }
        pair.first.clickEvent?.onClick(guiRenderer, pair.second, button, action)
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        val pair = getTextComponentAt(position) ?: return false
        activeElement = pair.first
        pair.first.hoverEvent?.onMouseEnter(guiRenderer, pair.second, absolute)
        if (pair.first.clickEvent != null) {
            guiRenderer.requestCursor(CursorShapes.HAND)
        }
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        val pair = getTextComponentAt(position)

        if (activeElement != pair?.first) {
            val activeElement = activeElement
            this.activeElement = pair?.first
            if (pair?.first?.clickEvent == null) {
                context.window.resetCursor()
            } else {
                guiRenderer.requestCursor(CursorShapes.HAND)
            }
            val left = activeElement?.hoverEvent?.onMouseLeave(guiRenderer) ?: false
            val entered = pair?.first?.hoverEvent?.onMouseEnter(guiRenderer, pair.second, absolute) ?: false
            return left || entered
        }
        return pair?.first?.hoverEvent?.onMouseMove(guiRenderer, pair.second, absolute) ?: false
    }

    override fun onMouseLeave(): Boolean {
        val activeElement = activeElement ?: return false
        this.activeElement = null
        if (activeElement.clickEvent != null) {
            context.window.resetCursor()
        }
        activeElement.hoverEvent?.onMouseLeave(guiRenderer) ?: return false
        return true
    }

    override fun onHide() {
        activeElement?.hoverEvent?.onMouseLeave(guiRenderer) // ToDo: This should not be here (if if should be anywhere)
        activeElement = null
    }

    private fun TextRenderInfo.getLineAt(lineHeight: Float, lineSpacing: Float, offset: Float): Pair<LineRenderInfo, Float>? {
        var offset = offset

        for ((index, line) in lines.withIndex()) {
            if (offset in 0.0f..lineHeight) {
                return Pair(line, offset)
            }
            offset -= lineHeight
            if (index > 0) {
                offset -= lineSpacing
            }
        }

        return null
    }

    /** The style of the last glyph whose hit area contains [position], and [position] relative to the start of that style's piece */
    fun getTextComponentAt(position: Vec2f): Pair<TextComponent, Vec2f>? {
        val info = this.info
        val properties = this.properties
        val (line, y) = info.getLineAt(properties.lineHeight, properties.lineSpacing, position.y) ?: return null
        val scale = properties.scale
        val x = (position.x - properties.alignment.getOffset(info.size.x, line.width)) / scale
        val top = y / scale - properties.charSpacing.top
        val fonts = context.font
        var hit: Pair<TextComponent, Vec2f>? = null
        var pen = 0.0f
        for (piece in TextVisit.styledPieces(line.text)) {
            val start = pen
            val font = TextComponentRenderer.getFont(properties, piece, fonts)
            val shadow = TextComponentRenderer.getShadowColor(properties, piece, TextComponentRenderer.getColor(properties, piece)) != null
            val bold = FormattingCodes.BOLD in piece.formatting
            val italic = FormattingCodes.ITALIC in piece.formatting
            val obfuscated = FormattingCodes.OBFUSCATED in piece.formatting
            TextLayout.forEachCodePoint(TextLayout.glyphs(piece)) { _, _, codePoint ->
                val glyph = fonts.glyph(piece, codePoint, font)
                val drawn = if (obfuscated) fonts.obfuscate(font, codePoint, glyph) else glyph
                if (TextLayout.hit(drawn, pen, bold, italic, shadow, x, top)) hit = Pair(piece, Vec2f((x - start) * scale, y))
                pen += drawn.getAdvance(bold)
                true
            }
        }
        return hit
    }

    override fun toString(): String {
        return chatComponent.toString()
    }

    protected fun MVec2f.withBackgroundSize(sign: Float = 1.0f): MVec2f {
        val size = this
        val background = this@TextElement.background
        if (background != null && size.x > 0.0f && size.y > 0.0f) { // only add background if text is not empty
            size += background.size.spaceSize * sign
        }
        return size
    }
}
