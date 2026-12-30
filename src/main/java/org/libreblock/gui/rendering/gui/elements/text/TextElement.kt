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
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer.Companion.addWhiteRectangle
import org.libreblock.gui.rendering.font.renderer.component.TextComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.LineRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments.Companion.getLineOffset
import org.libreblock.gui.rendering.gui.elements.text.background.TextBackground
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatLayout
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.ScrollingLabel
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.horizontal
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.offset
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.spaceSize
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.vertical
import kotlin.math.ceil

/**
 * A simple UI element that draws text on the screen
 * A background color is supported, if set
 */
open class TextElement private constructor(
    guiRenderer: GUIRenderer,
    source: Source,
    background: TextBackground?,
    parent: Element?,
    properties: TextRenderProperties,
) : Element(guiRenderer, ChatComponentRenderer.calculatePrimitiveCount(source.component)), Labeled {
    private var activeElement: TextComponent? = null
    private lateinit var _info: TextRenderInfo

    /** The lines of the laid out text, laid out again first when the fonts or the language changed */
    val info: TextRenderInfo
        get() {
            refreshFonts()
            return _info
        }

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

    /** Maximum lines drawn, clipping further lines and ending the last kept one with `...` in the root style; 0 draws every line. */
    var maxLines: Int = 0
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

    /** The width rounded up, as texts are placed by */
    val textWidth: Int get() = ceil(size.x).toInt()

    override var text: Any = source.component
        set(value) {
            val source = Source.of(value, IntegratedLanguage.LANGUAGE /*guiRenderer.context.requireSession().language*/) // Should the server be allowed to send LibreBlock namespaced translation keys?
            show(source.component, source.raw)
            field = value
        }

    constructor(
        guiRenderer: GUIRenderer,
        text: ChatComponent,
        background: TextBackground? = TextBackground.DEFAULT,
        parent: Element? = null,
        properties: TextRenderProperties = TextRenderProperties.DEFAULT,
    ) : this(guiRenderer, Source(text, null), background, parent, properties)

    constructor(
        guiRenderer: GUIRenderer,
        text: Any,
        background: TextBackground? = TextBackground.DEFAULT,
        parent: Element? = null,
        properties: TextRenderProperties = TextRenderProperties.DEFAULT
    ) : this(guiRenderer, Source.of(text, null), background, parent, properties)

    private var component: ChatComponent = source.component

    /** The plain string the shown text was set from, drawn with raw-string shaping instead of component reordering; null when a component was set */
    private var raw: String? = source.raw

    /** Whether the shown component is in display order already and drawn as it is, whatever the language */
    private var visual = source.visual

    private var empty: Boolean = isEmpty(source.component)
    private var shape: Shape? = null
    private var layoutText: ChatComponent = EmptyComponent

    /** The drawn bounds of [layoutText] at the origin, measured when a hit test needs them after a layout */
    @Volatile
    private var drawnBounds: TextLayout.Bounds? = null
    private var obfuscated = false
    private var objects = false
    private var fonts = -1
    var onInsert: ((String) -> Unit)? = null

    /** The shown component; setting it measures the new text for [prefSize] and leaves the layout to the next apply */
    var _chatComponent: ChatComponent
        get() = component
        set(value) {
            if (change(value, null)) shape()
        }

    override var chatComponent: ChatComponent
        get() = component
        protected set(value) = show(value, null)

    init {
        this._parent = parent
        forceSilentApply()
    }

    /** Shows [component], drawn from the plain string [raw] when it was set from one, and lays it out */
    protected open fun show(component: ChatComponent, raw: String?) {
        change(component, raw)
        forceApply()
    }

    /** Takes [component] and [raw] as the shown text, false when they are shown already */
    private fun change(component: ChatComponent, raw: String?): Boolean {
        if (component == this.component && raw == this.raw) return false
        this.component = component
        this.raw = raw
        visual = false
        empty = isEmpty(component)
        shape = null
        return true
    }

    /** The text in drawing order and its unbounded size, made once per text, font or language direction change; measuring it sets [prefSize] */
    private fun shape(): Shape {
        val fonts = context.fontRevision
        val language = context.font.language()?.takeUnless { it.preReload }
        shape?.takeIf { it.fonts == fonts && it.rightToLeft == language?.rightToLeft && it.properties == properties }?.let { return it }
        val raw = raw
        val shaped = if (raw != null && language != null) TextLayout.raw(raw, language.rightToLeft) else null
        val text = shaped ?: component
        val reorder = shaped == null && language != null && !visual
        val info = TextRenderInfo(Vec2f.MAX)
        if (!empty) {
            if (reorder) ChatComponentRenderer.render(TextOffset(), context.font, properties, info, null, null, text) else ChatComponentRenderer.renderVisual(TextOffset(), context.font, properties, info, null, null, text)
            info.rewind()
        }
        _prefSize = (if (empty) MVec2f.EMPTY else MVec2f(info.size)).withBackgroundSize().unsafe
        return Shape(text, reorder, info, properties, fonts, language?.rightToLeft).also { shape = it }
    }

    private fun layout(shape: Shape, maxSize: MVec2f): ChatComponent {
        val text = shape.text
        val clamp = maxLines > 0
        val wrap = properties.wordWrap && properties.allowNewLine && maxSize.x < Float.MAX_VALUE
        if (!wrap && !shape.reorder && !clamp) return text
        val width = if (wrap) maxSize.x / properties.scale else Float.MAX_VALUE
        if (wrap) maxSize.x = Float.MAX_VALUE
        val rightToLeft = context.font.language()?.rightToLeft ?: false
        val lines = if (clamp) TextLayout.clampLines(text, width, maxLines, context.font) else if (properties.allowNewLine) TextLayout.split(text, width, context.font).map { it.text } else listOf(text)
        val result = BaseComponent()
        for ((index, line) in lines.withIndex()) {
            if (index > 0) result += TextComponent("\n").apply { continuation = true }
            val pieces = TextVisit.styledPieces(line)
            for (piece in if (shape.reorder) TextLayout.visualOrder(pieces, rightToLeft) else pieces) result += piece
        }
        return result
    }

    /** Lays the text out again when the fonts were rebuilt since the last layout, so no size or line is kept from the old glyphs */
    private fun refreshFonts() {
        if (fonts == context.fontRevision) return
        forceSilentApply()
    }

    private fun updateText() {
        val shape = shape()
        fonts = shape.fonts
        val maxSize = MVec2f(maxSize).withBackgroundSize(-1.0f)
        val size = shape.info.size
        val layout: ChatComponent
        val info: TextRenderInfo
        if (empty) {
            layout = shape.text
            info = TextRenderInfo(maxSize.unsafe)
        } else if (!shape.reorder && shape.properties == properties && maxLines <= 0 && size.x <= maxSize.x && size.y <= maxSize.y) {
            // the unbounded measure fits, so it is the layout: no line breaks and nothing cut off
            layout = shape.text
            info = shape.info
        } else {
            layout = layout(shape, maxSize)
            info = TextRenderInfo(maxSize.unsafe)
            ChatComponentRenderer.renderVisual(TextOffset(), context.font, properties, info, null, null, layout)
            info.rewind()
        }
        layoutText = layout
        obfuscated = !empty && TextLayout.obfuscated(layout)
        objects = !empty && TextLayout.pieces(layout).any { it is ObjectComponent }
        _size = MVec2f(info.size).withBackgroundSize().unsafe
        this._info = info
        drawnBounds = null
    }

    override fun forceSilentApply() {
        updateText()
        this.cacheUpToDate = false
    }

    override fun onChildChange(child: Element) = Broken("A TextElement can not have a child!")

    private fun GuiVertexConsumer.renderBackground(background: TextBackground, properties: TextRenderProperties, info: TextRenderInfo, offset: Vec2f, options: GUIVertexOptions?) {
        val start = MVec2f()
        val end = MVec2f()

        val lineHeight = properties.lineHeight
        val white = context.font.whiteGlyph

        for ((index, line) in info.lines.withIndex()) {
            start.x = offset.x + properties.alignment.getLineOffset(info.size.x, line.width)
            start.y = offset.y + index * properties.rowHeight

            end.x = start.x + line.width + background.size.horizontal
            end.y = start.y + lineHeight + background.size.vertical


            if (white == null) addQuad(start.unsafe, end.unsafe, context.textures.whiteTexture, background.color, options) else addWhiteRectangle(start.unsafe, end.unsafe, background.color, white, options)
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
        }
        textOffset += textStart()

        consumer.ensureSize(ChatComponentRenderer.calculatePrimitiveCount(layoutText))

        ChatComponentRenderer.renderVisual(TextOffset(textOffset.unsafe), context.font, properties, info, consumer, options, layoutText)
        info.rewind()
    }

    /** Draws the text as a scrolling label in the box ([left], [top]) to ([right], [bottom]) relative to [offset]: centred when it fits, else moving and clipped to the box (ui/widgets statement 29) */
    fun renderLabel(offset: Vec2f, left: Int, right: Int, top: Int, bottom: Int, consumer: GuiVertexConsumer, options: GUIVertexOptions?, centre: Int = (left + right) / 2) {
        val width = textWidth
        val position = offset + Vec2f(ScrollingLabel.textLeft(left, right, centre, width, ScrollingLabel.clock()).toFloat(), ScrollingLabel.textTop(top, bottom) - properties.charSpacing.top * properties.scale)
        if (width <= right - left) return render(position, consumer, options)
        GuiAnimation.mark()
        render(position, consumer.scissor(offset.x + left, offset.y + top, offset.x + right, offset.y + bottom), options)
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (action != MouseActions.PRESS || button != MouseButtons.LEFT) {
            return true
        }
        val insert = onInsert
        val shift = insert != null && guiRenderer.isKeyDown(ModifierKeys.SHIFT)
        val pair = getTextComponentAt(position) { ChatLayout.clickable(it, shift) } ?: return getTextComponentAt(position) != null
        if (insert != null && shift) {
            pair.first.insertion?.let(insert)
            return true
        }
        pair.first.clickEvent?.onClick(guiRenderer, pair.second, button, action)
        return true
    }

    /** The last hit style with a hover event, else the last hit style */
    private fun hoveredAt(position: Vec2f) = getTextComponentAt(position) { it.hoverEvent != null } ?: getTextComponentAt(position)

    protected open val showsClickCursor get() = true

    private fun updateCursor(position: Vec2f) = guiRenderer.requestClickableText(this, showsClickCursor && getTextComponentAt(position) { it.clickEvent != null } != null)

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        val pair = hoveredAt(position) ?: return false
        activeElement = pair.first
        pair.first.hoverEvent?.onMouseEnter(guiRenderer, pair.second, absolute)
        updateCursor(position)
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        val pair = hoveredAt(position)
        updateCursor(position)

        if (activeElement != pair?.first) {
            val activeElement = activeElement
            this.activeElement = pair?.first
            val left = activeElement?.hoverEvent?.onMouseLeave(guiRenderer) ?: false
            val entered = pair?.first?.hoverEvent?.onMouseEnter(guiRenderer, pair.second, absolute) ?: false
            return left || entered
        }
        return pair?.first?.hoverEvent?.onMouseMove(guiRenderer, pair.second, absolute) ?: false
    }

    override fun onMouseLeave(): Boolean {
        val activeElement = activeElement ?: return false
        this.activeElement = null
        guiRenderer.requestClickableText(this, false)
        activeElement.hoverEvent?.onMouseLeave(guiRenderer) ?: return false
        return true
    }

    override fun onHide() {
        activeElement?.hoverEvent?.onMouseLeave(guiRenderer) // ToDo: This should not be here (if if should be anywhere)
        activeElement = null
        guiRenderer.requestClickableText(this, false)
    }

    /** The last style [accept] takes of the glyphs whose hit area contains [position] inside the drawn bounds, and [position] relative to the start of that style's piece */
    fun getTextComponentAt(position: Vec2f, accept: (TextComponent) -> Boolean = { true }): Pair<TextComponent, Vec2f>? {
        val info = this.info
        val properties = this.properties
        val text = position - textStart()
        if (empty) return null
        var hit: Pair<TextComponent, Vec2f>? = null
        var drawn = false
        // glyphs can reach over their line, so the lines around are tested as well
        for ((index, line) in info.lines.withIndex()) {
            val y = text.y - index * properties.rowHeight
            if (!line.reaches(y / properties.scale - properties.charSpacing.top)) continue
            hit = line.hit(info, Vec2f(text.x, y), accept) ?: continue
            drawn = drawn || line.covers(info, Vec2f(text.x, y))
        }
        return hit?.takeIf { drawn || text in drawnBounds(info) }
    }

    /** Whether [position], from the start of the line, is inside what the line alone draws, which spares the look at all others; not asked once their bounds are known */
    private fun LineRenderInfo.covers(info: TextRenderInfo, position: Vec2f): Boolean {
        if (drawnBounds != null) return false
        val properties = this@TextElement.properties
        return TextLayout.bounds(text, context.font, properties).covers(Vec2f(position.x - properties.alignment.getLineOffset(info.size.x, width), position.y))
    }

    /** Where the text starts in the element, behind the padding of its background */
    private fun textStart() = background?.size?.offset ?: Vec2f.EMPTY

    private fun LineRenderInfo.hit(info: TextRenderInfo, position: Vec2f, accept: (TextComponent) -> Boolean): Pair<TextComponent, Vec2f>? {
        val properties = this@TextElement.properties
        val scale = properties.scale
        val x = (position.x - properties.alignment.getLineOffset(info.size.x, width)) / scale
        val top = position.y / scale - properties.charSpacing.top
        val fonts = context.font
        var hit: Pair<TextComponent, Vec2f>? = null
        var pen = 0.0f
        for (piece in TextVisit.styledPieces(text)) {
            val start = pen
            val accepted = accept(piece)
            val font = TextComponentRenderer.getFont(properties, piece, fonts)
            val shadow = TextComponentRenderer.getShadowColor(properties, piece, TextComponentRenderer.getColor(properties, piece)) != null
            val bold = FormattingCodes.BOLD in piece.formatting
            val italic = FormattingCodes.ITALIC in piece.formatting
            val obfuscated = FormattingCodes.OBFUSCATED in piece.formatting
            TextLayout.forEachCodePoint(TextLayout.glyphs(piece)) { _, _, codePoint ->
                val glyph = fonts.glyph(piece, codePoint, font)
                val drawn = if (obfuscated) fonts.obfuscate(piece, font, codePoint, glyph) else glyph
                if (accepted && TextLayout.hit(drawn, pen, bold, italic, shadow, x, top)) hit = Pair(piece, Vec2f((x - start) * scale, position.y))
                pen += drawn.getAdvance(bold)
                true
            }
        }
        return hit
    }

    /** The cached drawn bounds of the current layout, measured into a fresh copy of [info]'s limits so the drawn [info] is left alone */
    private fun drawnBounds(info: TextRenderInfo): TextLayout.Bounds {
        drawnBounds?.let { return it }
        val settled = !objects || !TextLayout.pending(layoutText, context.font) // sprites that still load are not drawn yet
        return TextLayout.bounds(layoutText, context.font, properties, info.maxSize).also { if (settled) drawnBounds = it }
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

    /** The shown text drawn in order, whether its pieces are reordered per line, and its unbounded render made with [properties] under the font revision [fonts] and a loaded language's direction [rightToLeft] (null before the first load) */
    private class Shape(val text: ChatComponent, val reorder: Boolean, val info: TextRenderInfo, val properties: TextRenderProperties, val fonts: Int, val rightToLeft: Boolean?)

    /** A text to show: its component, when it was set from a plain string that string, and whether it is in display order already */
    private class Source(val component: ChatComponent, val raw: String?, val visual: Boolean = false) {

        companion object {

            /** [value] as a component; a string is kept as the raw plain text string */
            fun of(value: Any, translator: Translator?): Source {
                if (value !is String) return Source(ChatComponent.of(value, translator), null)
                return Source(ChatComponent.of(value, translator, ignoreJson = true), value)
            }
        }
    }

    companion object {

        /** An element without a background that draws [pieces] in their order, which a later language does not change */
        fun visual(guiRenderer: GUIRenderer, pieces: List<TextComponent>, properties: TextRenderProperties) =
            TextElement(guiRenderer, Source(BaseComponent(pieces.toMutableList<ChatComponent>()), null, visual = true), null, null, properties)

        private fun isEmpty(text: ChatComponent) = text is EmptyComponent || text.message.isEmpty()
    }
}
