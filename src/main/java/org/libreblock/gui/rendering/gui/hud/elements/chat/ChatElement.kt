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

package org.libreblock.gui.rendering.gui.hud.elements.chat

import org.libreblock.gui.rendering.gui.widgets.Composition
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.commands.CommandCheck
import org.libreblock.commands.arguments.CommandBoxSettings
import org.libreblock.commands.nodes.ChatNode
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.chat.ChatHistory
import org.libreblock.data.chat.ChatText
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.ChatTrust
import org.libreblock.data.chat.message.ChatErrorMessage
import org.libreblock.data.chat.message.ChatMessage
import org.libreblock.data.chat.message.ClientChatMessage
import org.libreblock.data.chat.message.FormattedChatMessage
import org.libreblock.data.chat.message.PlayerSentMessage
import org.libreblock.data.chat.message.SignedChatMessage
import org.libreblock.data.chat.message.internal.InternalChatMessage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.click.CopyToClipboardClickEvent
import org.libreblock.data.text.events.click.CustomClickEvent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.events.click.SendMessageClickEvent
import org.libreblock.data.text.events.click.SuggestChatClickEvent
import org.libreblock.data.text.events.hover.ItemHoverEvent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.font.types.font.FilteredFont
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.AbstractLayout
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.elements.input.node.NodeTextInputElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.item.ItemInfoPopper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatConfirmScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.Skippable
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.ChatTag
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.chat.ChatConfigurationEvent
import org.libreblock.modding.event.events.chat.ChatDeleteEvent
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
import org.libreblock.protocol.packets.c2s.play.chat.CustomClickActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.EntityActionC2SP
import org.libreblock.util.Initializable
import org.libreblock.util.delegate.RenderingDelegate.observeRendering
import org.libreblock.util.system.SystemUtil

/** Chat display and chat screen (spec ui/hud statements 61 to 66, ui/chat). */
class ChatElement(guiRenderer: GUIRenderer) : Element(guiRenderer), AbstractLayout<Element>, Initializable, LayoutedElement, Skippable, ObserverOwner, NarratableScreen {
    override val heldObservers = ObserverOwner.holder()
    private val profile = context.environment.profiles.gui
    private val chatProfile = profile.chat
    private val input = NodeTextInputElement(guiRenderer, ChatNode("", allowCLI = true), maxLength = ChatText.MAX_LENGTH, background = null, properties = TextRenderProperties(font = FilteredFont { guiRenderer.context.font }), auto = { chatProfile.autoSuggestions }).apply { parent = this@ChatElement }
    private val internal = InternalChatElement(guiRenderer).apply { parent = this@ChatElement }
    private val log = ChatLog<ChatComponent, Line>(::split)
    private val history = ChatHistory(ChatHistory.Commands.DEFAULT)
    private var laidOut: Vec2f? = null
    private val leaveBed = ButtonElement(guiRenderer, TextComponent("")) { leaveBed() }.apply { parent = this@ChatElement; size = Vec2f(200.0f, 20.0f) }
    private var tick = 0L
    private var mouse: Vec2f? = null
    private var tooltip: Pair<Any, Popper>? = null
    private var hand = false

    @Volatile
    private var queueLine: QueueLine? = null

    @Volatile
    private var restricted: QueueLine? = null
        get() {
            if (field.let { it != null && it.fonts != context.fontRevision }) field = restrictedPrompt()
            return field
        }
    private var draft: String? = null
    private var restored = false
    private var setting = false
    private var command = false
    private var bed = false
    private var covered = false
    private var escape = false
    private var submitted = false
    private var snapshot: Pair<ChatLog.Snapshot<ChatComponent>, List<String>>? = null
    override var activeElement: Element? = null
    override var activeDragElement: Element? = null
    private var active = false
        set(value) {
            field = value
            log.focused = value
            forceApply()
        }
    override val skip // skips hud draw and draws it in gui stage
        get() = active || chatProfile.hidden
    override val activeWhenHidden: Boolean
        get() = false

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    private val session get() = context.session
    private val scale get() = chatProfile.scale
    private val entryHeight get() = HudSpec.chatLineHeight(chatProfile.lineSpacing)
    private val chatBottom get() = HudSpec.chatBottom(guiRenderer.scaledSize.y.toInt(), scale)
    private val maxWidth get() = HudSpec.chatMaxWidth(chatProfile.width.toInt(), scale)
    private val linesPerPage get() = (if (active) chatProfile.height else chatProfile.unfocusedHeight).toInt() / entryHeight
    private val textOpacity get() = HudSpec.chatTextOpacity(chatProfile.opacity)

    init {
        for (property in arrayOf(chatProfile::width, chatProfile::height, chatProfile::unfocusedHeight, chatProfile::scale, chatProfile::opacity, chatProfile::textBackgroundOpacity)) {
            property.observeRendering(this, context = context) { refresh(true) }
        }
        chatProfile::delay.observeRendering(this, context = context) { if (it <= 0.0) session?.chat?.tick(context.paused) }
        chatProfile::chatMode.observeRendering(this, context = context) { log.rebuild(visibility(it)); cacheUpToDate = false }
        log.rebuild(visibility(chatProfile.chatMode))
        forceSilentApply()
        input.onChangeCallback = { if (!setting) edited() }
    }

    private fun refresh(resetScroll: Boolean) {
        log.perPage = linesPerPage
        log.refresh(resetScroll)
        cacheUpToDate = false
    }

    private fun properties(scale: Float = this.scale) = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = true, scale = scale)

    /** The drawn bounds of [pieces] in the unscaled chat-local space hits are tested in, drawn as chat draws its lines. */
    private fun measure(pieces: List<TextComponent>) = TextLayout.bounds(BaseComponent(pieces.toMutableList<ChatComponent>()), context.font, properties(1.0f))

    /** The queue line for [size] queued messages, made again when the size or the fonts change. */
    private fun queueLine(size: Int): QueueLine {
        val fonts = context.fontRevision
        queueLine?.takeIf { it.size == size && it.fonts == fonts }?.let { return it }
        val text = queueText(size)
        val pieces = visual(ChatWrapper.flatten(text))
        return QueueLine(size, fonts, text, pieces, measure(pieces)).also { queueLine = it }
    }

    /** The restricted prompt, chosen when the chat screen is laid out; clipped prompts show the full text on hover. */
    private fun restrictedPrompt(): QueueLine? {
        val key = ChatLayout.restrictedPrompt(chatProfile.chatMode) ?: return null
        val style = TextComponent("").color(ChatColors.RED).underline()
        var text = translate(key, style)
        if (TextLayout.width(text, context.font) > maxWidth) text = TextLayout.ellipsis(translate(key, style.hoverEvent(TextHoverEvent(TextComponent(text.plain)))), maxWidth.toFloat(), context.font)
        val pieces = visual(ChatWrapper.flatten(text))
        return QueueLine(0, context.fontRevision, text, pieces, measure(pieces))
    }

    private fun advance(codePoint: Int, style: TextComponent) = TextLayout.wrapAdvance(context.font, style, codePoint)

    private fun split(entry: ChatLog.Entry<ChatComponent>): List<Line> {
        val text = if (chatProfile.chatColors) entry.message else ChatText.withoutColors(entry.message)
        val properties = properties()
        return ChatWrapper.wrap(text, ChatLayout.wrapWidth(chatProfile.width, scale, entry.tag), ::advance).map {
            val content = visual(it.content)
            val element = TextElement.visual(guiRenderer, content, properties)
            element.prefMaxSize = Vec2f.MAX // wrapped already, by the options and not by the window
            Line(it.display { content }, element, it.indent)
        }
    }

    /** Statement 17e: [pieces] in the display order of the current language (rendering/text statement 38), as the text element draws them. */
    private fun visual(pieces: List<TextComponent>): List<TextComponent> {
        val language = context.font.language() ?: return pieces
        if (language.preReload) return pieces
        return TextLayout.visualOrder(pieces, language.rightToLeft)
    }

    private fun receive(message: ChatMessage) {
        if (message.type.position == ChatTextPositions.HOTBAR) return
        if (message is InternalChatMessage && !chatProfile.internal.hidden) {
            internal.receive(message)
            return
        }
        log.perPage = linesPerPage
        log.add(message.text, source(message), tag(message), tick, message.signature, (message as? SignedChatMessage)?.message, (message as? SignedChatMessage)?.trust)
        cacheUpToDate = false
    }

    private fun delete(signature: ByteArray) {
        log.delete(signature, tick, marker())
        cacheUpToDate = false
    }

    override fun postInit() {
        val chat = session?.chat
        if (chat != null) {
            chat.attach(::receive, ::delete)
        } else {
            context.events.listen<ChatMessageEvent> { receive(it.message) }
            context.events.listen<ChatDeleteEvent> { delete(it.signature) }
        }
        context.events.listen<ChatConfigurationEvent> { configure(it.phase) }

        context.input.bindings.registerCheck(
            ContainerGUIManager.CHAT to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_T)),
            COMMAND to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_SLASH)),
        )
        internal.postInit()
    }

    fun openFromKeys() {
        val bindings = context.input.bindings
        while (bindings.consumePress(ContainerGUIManager.CHAT)) open(false)
        if (guiRenderer.gui.elementOrder.isEmpty() && !context.overlayActive && bindings.consumePress(COMMAND)) open(true)
    }

    private fun open(command: Boolean) {
        this.command = command
        guiRenderer.gui.open(ChatElement)
    }

    /** Disconnect or the debug clear key (statement 39). */
    fun clear(resetHistory: Boolean = false) {
        session?.chat?.queue?.flush()
        log.clear()
        if (resetHistory) history.reset()
        cacheUpToDate = false
    }

    /** Statement 40. */
    private fun configure(phase: ChatConfigurationEvent.Phases) {
        when (phase) {
            ChatConfigurationEvent.Phases.START -> {
                snapshot = Pair(log.snapshot(), history.entries.toList())
                clear(true)
            }

            ChatConfigurationEvent.Phases.RESET -> snapshot = null
            ChatConfigurationEvent.Phases.RESUME -> {
                val (messages, entries) = snapshot ?: return
                snapshot = null
                log.perPage = linesPerPage
                log.restore(messages)
                history.entries.clear()
                history.entries += entries
            }
        }
        cacheUpToDate = false
    }

    private fun marker() = translate("chat.deleted_marker", TextComponent("").color(ChatColors.GRAY).italic())

    private fun translate(key: String, parent: TextComponent? = null, vararg data: Any?): ChatComponent {
        val language = session?.language ?: return TextComponent(key)
        return language.forceTranslate(minecraft(key), parent, false, null, *data)
    }

    private fun source(message: ChatMessage) = when (message) {
        is InternalChatMessage, is ClientChatMessage -> ChatLog.Source.CLIENT_SYSTEM
        is PlayerSentMessage, is FormattedChatMessage -> ChatLog.Source.PLAYER
        else -> ChatLog.Source.SERVER_SYSTEM
    }

    private fun tag(message: ChatMessage): ChatTag? = when (message) {
        is SignedChatMessage -> when (message.trust) {
            ChatTrust.SECURE -> null
            ChatTrust.MODIFIED -> ChatTag.MODIFIED
            ChatTrust.NOT_SECURE -> ChatTag.NOT_SECURE
        }

        is ChatErrorMessage -> ChatTag.ERROR
        is PlayerSentMessage -> ChatTag.NOT_SECURE
        is FormattedChatMessage -> ChatTag.SYSTEM
        else -> ChatTag.SINGLE_PLAYER_SYSTEM
    }

    private fun tagTooltip(entry: ChatLog.Entry<ChatComponent>): ChatComponent? {
        val tag = entry.tag ?: return null
        val text = translate(tag.tooltip)
        if (tag != ChatTag.MODIFIED) return text
        return BaseComponent(text, "\n", TextComponent(entry.tagText ?: "").color(ChatColors.GRAY))
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val width = guiRenderer.scaledSize.x.toInt()
        val height = guiRenderer.scaledSize.y.toInt()
        if (active) {
            HudCanvas(guiRenderer, offset, consumer, options).fill(2, height - 14, width - 2, height - 2, HudSpec.chatInputBackground(chatProfile.backgroundForChatOnly, chatProfile.textBackgroundOpacity))
        }
        if (!chatProfile.internal.hidden) {
            internal.render(offset + Vec2f(width - internal.size.x, height - 40 - internal.size.y), consumer, options)
        }
        if ((!chatProfile.hidden || active) && scale > 0.0f) renderLines(offset, consumer, options)

        if (active) {
            input.render(offset + Vec2f(INPUT_LEFT.toFloat(), height - 12.0f), consumer, options)
            if (bed) leaveBed.render(offset + bedButton(), consumer, options)
            input.renderSuggestions(HudCanvas(guiRenderer, offset, consumer, options), INPUT_LEFT)
        }
    }

    private fun bedButton() = Vec2f(guiRenderer.scaledSize.x.toInt() / 2 - 100, guiRenderer.scaledSize.y.toInt() - 40)

    private fun queueText(size: Int): ChatComponent {
        val style = TextComponent("").clickEvent(CustomClickEvent(EXPAND_QUEUE, null)).hoverEvent(TextHoverEvent(translate("chat.queue.tooltip")))
        return translate("chat.queue", style, size)
    }

    /** Drawing order of statement 20; alphas of statement 21. */
    private fun renderLines(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val scale = scale
        val canvas = HudCanvas(guiRenderer, offset + Vec2f(4.0f * scale, 0.0f), consumer, options, scale)
        val bottom = chatBottom
        val entry = entryHeight
        val textOffset = HudSpec.chatTextOffset(chatProfile.lineSpacing)
        val textOpacity = textOpacity
        val backgroundOpacity = chatProfile.textBackgroundOpacity
        val maxWidth = maxWidth
        val mouse = if (active) mouse?.let { Vec2f(it.x / scale - 4.0f, it.y / scale) } else null
        var tagTooltip: ChatComponent? = null
        var hovered: TextComponent? = null
        var pointed: TextComponent? = null
        val shift = guiRenderer.isKeyDown(ModifierKeys.SHIFT)
        fun hover(pieces: List<TextComponent>, bounds: () -> TextLayout.Bounds, textTop: Int): Boolean {
            var hit = false
            if (mouse != null) hits(pieces, bounds(), mouse.x, mouse.y - textTop) { hit = true; if (it.hoverEvent != null) hovered = it; if (ChatLayout.clickable(it, shift)) pointed = it }
            return hit
        }

        val page = synchronized(log) { (0 until linesPerPage).mapNotNull { index -> log.lines.getOrNull(log.scroll + index)?.let { Pair(index, it) } } }
        val visible = page.mapNotNull { (index, line) -> (if (active) 1.0f else ChatLayout.fade(tick - line.entry.tick)).takeIf { it > ChatLayout.VISIBLE }?.let { Triple(index, line, it) } }.reversed()
        val restricted = if (active) restricted else null
        val above = bottom - (visible.size + 1) * entry
        val queue = session?.chat?.queue?.size ?: 0
        val showQueue = queue > 0 && (log.lines.isNotEmpty() || restricted != null)

        for ((index, _, alpha) in visible) {
            val entryBottom = bottom - index * entry
            canvas.fill(-4, entryBottom - entry, maxWidth + 8, entryBottom, ChatLayout.alpha(alpha, backgroundOpacity) shl 24)
        }
        if (showQueue) canvas.fill(-2, bottom, maxWidth + 4, bottom + 9, ChatLayout.alpha(1.0f, backgroundOpacity) shl 24)
        if (restricted != null) canvas.fill(-2, above, maxWidth + 8, above + entry, ChatLayout.alpha(1.0f, backgroundOpacity) shl 24)

        var hoveringMessage = false
        for ((index, line, alpha) in visible) {
            val entryBottom = bottom - index * entry
            val entryTop = entryBottom - entry
            val textTop = entryBottom - textOffset
            val textAlpha = ChatLayout.alpha(alpha, textOpacity)
            val measured = measured(line.content)
            val indent = measured.indent
            if (textAlpha > 0) canvas.element(line.content.element, indent, textTop.toFloat(), textAlpha / 255.0f)
            val hit = if (mouse != null && line.content.reachesText(mouse.y, textTop)) hover(line.content.pieces, measured::bounds, textTop) else false
            val tag = line.entry.tag ?: continue
            canvas.fill(-4, entryTop, -2, entryBottom, HudCanvas.alpha(textAlpha, tag.indicator))
            if (mouse == null) continue
            if (hit) hoveringMessage = true

            val textWidth = (line.content.element.size.x / scale + indent).toInt()
            val iconX = textWidth + 4
            val iconY = textTop - 1
            val inIcon = tag.icon != null && mouse.x >= iconX && mouse.x < iconX + 9 && mouse.y >= iconY && mouse.y < textTop + 9
            if (tag.icon != null && (inIcon || line.last && hoveringMessage)) canvas.sprite(tag.icon, iconX, iconY, 9, 9)
            if (tagTooltip == null && (inIcon || mouse.x >= -4 && mouse.x < -2 && mouse.y >= entryTop && mouse.y < entryBottom)) tagTooltip = tagTooltip(line.entry)
            if (line.last) hoveringMessage = false
        }
        if (showQueue) {
            val queueLine = queueLine(queue)
            canvas.text(queueLine.text, 0, bottom + 1, HudCanvas.alpha(ChatLayout.queueAlpha(textOpacity)))
            hover(queueLine.pieces, { queueLine.bounds }, bottom + 1)
        }
        if (restricted != null) {
            val top = above + entry - textOffset - 1
            canvas.text(restricted.text, 0, top, HudCanvas.alpha(ChatLayout.alpha(1.0f, textOpacity)))
            hover(restricted.pieces, { restricted.bounds }, top)
        }
        val suggestion = if (active) this.mouse?.let { input.rowAt(it, INPUT_LEFT) } else null
        updateCursor(pointed, suggestion != null)
        val hover = ChatLayout.hoverTooltip(hovered?.hoverEvent, ContainerGUIManager.advancedTooltips, session?.language)
        when {
            suggestion != null -> updateTooltip(input.suggestions.active?.tooltip, ChatLayout.tooltipWidth(guiRenderer.scaledSize.x.toInt()))
            tagTooltip != null -> updateTooltip(tagTooltip, TAG_TOOLTIP_WIDTH)
            else -> updateTooltip(hover, ChatLayout.tooltipWidth(guiRenderer.scaledSize.x.toInt()))
        }

        if (!active) return
        val count = visible.size
        if (log.lines.size > 0 && log.lines.size * entry != count * entry) {
            val scrollbar = HudSpec.chatScrollbar(bottom, log.scroll, count, log.lines.size, entry)
            val colors = HudSpec.chatScrollbarColors(log.scroll, count * entry, log.lines.size, bottom, log.newMessages)
            canvas.fill(maxWidth + 4, scrollbar.top, maxWidth + 6, scrollbar.bottom, colors.color)
            canvas.fill(maxWidth + 5, scrollbar.top, maxWidth + 6, scrollbar.bottom, colors.edge)
        }
    }

    /** The pieces of the glyphs hit at ([x], [y]) in chat-local coordinates, [y] from the text top. */
    private fun hits(pieces: List<TextComponent>, bounds: TextLayout.Bounds, x: Float, y: Float, action: (TextComponent) -> Unit) = ChatLayout.hits(pieces, x, y, bounds, { piece, codePoint ->
        val font = context.font.resolve(piece.font)
        val glyph = context.font.glyph(piece, codePoint, font)
        if (FormattingCodes.OBFUSCATED in piece.formatting) context.font.obfuscate(piece, font, codePoint, glyph) else glyph
    }, action)

    private fun measured(line: Line) = line.measured(context.fontRevision) { fonts ->
        Measured(fonts, if (line.indented) advance(' '.code, line.pieces.first()) else 0.0f) {
            val settled = line.pieces.none { it is ObjectComponent } || !TextLayout.pending(BaseComponent(line.pieces.toMutableList<ChatComponent>()), context.font)
            Pair(measure(line.pieces), settled)
        }
    }

    /** Whether glyphs of this line can be hit at [y] with the line top at [textTop], in chat-local pixels. */
    private fun Line.reachesText(y: Float, textTop: Int): Boolean {
        val info = element.info
        val properties = element.properties
        val local = y - textTop
        for ((index, line) in info.lines.withIndex()) {
            if (line.reaches(local - index * properties.rowHeight / properties.scale - properties.charSpacing.top)) return true
        }
        return false
    }

    /** The style of the last hit glyph a click acts on. */
    private fun clickedStyle(position: Vec2f, shift: Boolean): TextComponent? {
        val scale = scale
        if (scale <= 0.0f) return null
        val x = position.x / scale - 4.0f
        val y = position.y / scale
        val bottom = chatBottom
        val entry = entryHeight
        val textOffset = HudSpec.chatTextOffset(chatProfile.lineSpacing)
        var style: TextComponent? = null
        val accept = { it: TextComponent -> if (ChatLayout.clickable(it, shift)) style = it }
        val page = synchronized(log) { (0 until linesPerPage).mapNotNull { log.lines.getOrNull(log.scroll + it) } }
        for (index in page.indices.reversed()) {
            val line = page[index].content
            val textTop = bottom - index * entry - textOffset
            if (!line.reachesText(y, textTop)) continue
            hits(line.pieces, measured(line).bounds(), x, y - textTop, accept)
        }
        val queue = session?.chat?.queue?.size ?: 0
        if (queue > 0 && (page.isNotEmpty() || restricted != null)) queueLine(queue).let { hits(it.pieces, it.bounds, x, y - bottom - 1, accept) }
        return style
    }

    /** Statement 31; the suggestion list asks for the hand too (ui/screens statement 57). */
    private fun updateCursor(style: TextComponent?, list: Boolean = false) {
        val hand = list || style != null && (style.clickEvent != null || guiRenderer.isKeyDown(ModifierKeys.SHIFT) && style.insertion != null)
        if (hand == this.hand) return
        this.hand = hand
        guiRenderer.requestCursor(this, if (hand) CursorShapes.HAND else null)
    }

    /** Shows [content], a text or the item of a show_item event (statement 30), as the tooltip. */
    private fun updateTooltip(content: Any?, width: Int = 0) {
        if (content == tooltip?.first) return
        tooltip?.second?.hide()
        tooltip = null
        val mouse = mouse ?: return
        val popper = when (content) {
            is ChatComponent -> TextPopper(guiRenderer, mouse, content, width)
            is ItemHoverEvent -> ItemInfoPopper(guiRenderer, mouse, session?.let { content.stack(it) } ?: return, wrap = false)
            else -> return
        }
        tooltip = Pair(content, popper.apply { show() })
    }

    override val narrationTitle get() = translate("chat_screen.title").plain
    override val narrateNavigation get() = false
    override val narratesOnResize get() = true

    override fun narratables() = emptyList<NarratableEntry>()

    /** Screen narration: the title, the usage with the restricted prompt when shown and, while the input is not empty, the message one level deeper. */
    override fun narrateTitle(output: NarrationOutput) {
        val prompt = restricted?.let { ChatLayout.restrictedPrompt(chatProfile.chatMode) }?.let { translate("$it.narration").plain }
        val usage = translate("chat_screen.usage").plain.let { if (prompt == null) it else WidgetNarration.join(it, prompt) }
        WidgetNarration.chatScreen(output, narrationTitle, usage, input.value.takeIf { it.isNotEmpty() }?.let { translate("chat_screen.message", null, it).plain })
    }

    override fun forceSilentApply() {
        if (active && laidOut != guiRenderer.scaledSize) {
            history.layout()
            restricted = restrictedPrompt()
            laidOut = guiRenderer.scaledSize
        }
        _size = guiRenderer.scaledSize
        if (active) {
            input.prefMaxSize = Vec2f(size.x - 4.0f, 12.0f)
            input.forceSilentApply()
        }
        log.perPage = linesPerPage
        internal.forceSilentApply()
        cacheUpToDate = false
    }

    /** Sets the input; without [auto] the new text does not bring up the suggestion list on its own (statement 27). */
    private fun setInput(text: String, restored: Boolean = false, auto: Boolean = true) {
        setting = true
        input.suppressed = !auto
        input.value = text
        input.suppressed = false
        setting = false
        this.restored = restored
        input.draft = restored
    }

    /** The first edit ends the draft styling (statement 24). */
    private fun edited() {
        restored = false
        input.draft = false
    }

    override fun onOpen() {
        input.textInput(true)
        restricted = restrictedPrompt()
        if (covered) {
            covered = false
            active = true
            return
        }
        escape = false
        submitted = false
        val draft = draft?.takeIf { !command || it.startsWith('/') }
        setInput(draft ?: if (command) "/" else "", draft != null, START)
        command = false
        history.layout()
        if (bed) leaveBed.textElement.text = translate("multiplayer.stopSleeping")
        active = true
        canPop = !bed
        input.onOpen()
        if (!chatProfile.internal.hidden) internal.onOpen()
    }

    override fun onHide() {
        covered = true
        active = false
        log.resetScroll()
        updateTooltip(null)
        updateCursor(null)
    }

    /** Statement 28. */
    override fun onClose() {
        draft = ChatHistory.draft(draft, input.value, submitted, escape, chatProfile.saveDrafts, restored)
        covered = false
        active = false
        bed = false
        canPop = true
        log.resetScroll()
        updateTooltip(null)
        updateCursor(null)
        mouse = null
        setInput("")
        input.onComposition(null)
        input.onClose()
        internal.onClose()
    }

    /** The draft that a replaced chat screen leaves, for the next connection of a transfer. */
    var keptDraft: String?
        get() = if (active || covered) ChatHistory.draft(draft, input.value, false, false, chatProfile.saveDrafts, restored) else draft
        set(value) {
            draft = value
        }

    /** Sets the chat screen again (statement 36): saves the draft as a replaced screen does and reopens in message mode with the scroll reset. */
    private fun reopen() {
        draft = ChatHistory.draft(draft, input.value, false, false, chatProfile.saveDrafts, restored)
        log.resetScroll()
        setInput(draft ?: "", draft != null, START)
        history.layout()
        cacheUpToDate = false
    }

    override fun onCharPress(char: Int): Boolean {
        input.onCharPress(char)
        return true
    }

    override fun onComposition(composition: Composition?) = input.onComposition(composition)

    /** Replaces the typed text, as a dialog suggest command action does (spec ui/dialogs statement 32). */
    fun replace(text: String) = setInput(text)

    /** Statement 26. */
    private fun submit() {
        val raw = input.value
        if (session == null) return
        val messages = chatProfile.chatMode == ChatModes.EVERYTHING
        val commands = chatProfile.chatMode != ChatModes.NOTHING
        if (raw.startsWith('/')) {
            if (!commands || !messages && input.needsMessages(raw)) return
        } else if (raw.isNotBlank() && !messages) return
        val text = ChatText.normalize(raw)
        if (text.isNotEmpty()) {
            history.add(text)
            if (bed) history.layout()
            setInput(text)
            input.submit()
        }
        submitted = true
        if (bed) {
            setInput("")
            log.resetScroll()
            submitted = false
        } else {
            guiRenderer.gui.pop()
        }
    }

    /** The Escape close action. */
    fun escape() {
        if (bed) leaveBed() else escape = true
    }

    private fun leaveBed() {
        val session = session ?: return
        session.connection.send(EntityActionC2SP(session.player.id, EntityActionC2SP.EntityActions.LEAVE_BED))
    }

    private fun scroll(delta: Int) {
        log.scroll(delta, linesPerPage)
        cacheUpToDate = false
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE && key == KeyCodes.KEY_ESCAPE) {
            if (input.hideSuggestions()) {
                guiRenderer.gui.escapeTaken = true
                cacheUpToDate = false
                return true
            }
            escape()
            return false
        }
        if (type != KeyChangeTypes.RELEASE && key == KeyCodes.KEY_BACKSPACE && restored) {
            setInput("")
            return true
        }
        if (input.onKey(key, type)) {
            cacheUpToDate = false
            return true
        }
        // a release or key the chat does not use reaches the F3 keys
        if (type == KeyChangeTypes.RELEASE) return false
        when (key) {
            KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER -> submit()
            KeyCodes.KEY_PAGE_UP -> scroll(ChatLayout.pageStep(linesPerPage))
            KeyCodes.KEY_PAGE_DOWN -> scroll(-ChatLayout.pageStep(linesPerPage))
            KeyCodes.KEY_UP -> history.move(-1, input.value)?.let { setInput(it, auto = history.position == history.entries.size) }
            KeyCodes.KEY_DOWN -> history.move(1, input.value)?.let { setInput(it, auto = history.position == history.entries.size) }
            else -> return super<AbstractLayout>.onKey(key, type)
        }
        return true
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (!active) return false
        if (input.rowAt(position, INPUT_LEFT) != null) {
            input.suggestions.wheel(scrollOffset.y.toDouble())
            cacheUpToDate = false
            return true
        }
        scroll(HudSpec.chatWheel(scrollOffset.y.toDouble(), guiRenderer.isKeyDown(ModifierKeys.SHIFT)))
        return true
    }

    /** Statement 32. */
    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (active && button == MouseButtons.LEFT && action == MouseActions.PRESS) {
            input.rowAt(position, INPUT_LEFT)?.let { row ->
                input.suggestions.click(row)?.let { input.insertSuggestion(it) }
                cacheUpToDate = false
                return true
            }
            val target = getAt(position)
            if (target?.first === input) return input.onMouseAction(target.second, button, action, count)
            val shift = guiRenderer.isKeyDown(ModifierKeys.SHIFT)
            val click = ChatLayout.click(clickedStyle(position, shift), shift)
            click.insertion?.let { insert(it) }
            click.event?.let {
                click(it)
                return true
            }
        }
        return super<AbstractLayout>.onMouseAction(position, button, action, count)
    }

    private fun insert(text: String) {
        input.insert(text.filter { it != '§' && it.code >= 32 && it.code != 127 })
        input.forceApply()
    }

    /** Statement 33. */
    private fun click(event: ClickEvent) {
        val session = session ?: return
        when (event) {
            is CustomClickEvent -> when (event.id) {
                EXPAND_QUEUE -> session.chat.queue.expand()
                in CustomClickEvent.INTERNAL -> Unit
                else -> session.connection.send(CustomClickActionC2SP(event.id, event.payload))
            }

            is OpenURLClickEvent -> when (ChatLayout.link(chatProfile.webLinks, chatProfile.promptLinks)) {
                ChatLayout.LinkActions.NOTHING -> Unit
                ChatLayout.LinkActions.CONFIRM -> confirmLink(event.url)
                ChatLayout.LinkActions.OPEN -> SystemUtil.api?.openURL(event.url)
            }

            is OpenFileClickEvent -> SystemUtil.api?.openFile(event.file)
            is SendMessageClickEvent -> runCommand(event.message.removePrefix("/"))
            is SuggestChatClickEvent -> setInput(event.message.take(ChatText.MAX_LENGTH))
            is CopyToClipboardClickEvent -> CopyToClipboardClickEvent.copy(event.text)
            else -> event.onClick(guiRenderer, Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS)
        }
        cacheUpToDate = false
    }

    /** Statement 35. */
    private fun confirmLink(url: String) {
        val back = { guiRenderer.gui.pop() }
        val title = translate("chat.link.confirm")
        val warning = translate("chat.link.warning")
        ChatConfirmScreen(guiRenderer, title, TextComponent(url), warning, ChatConfirmScreen.LINK_BUTTON_WIDTH, listOf(
            translate("gui.yes") to { SystemUtil.api?.openURL(url); back() },
            translate("chat.copy") to { SystemUtil.api?.setClipboard(url); back() },
            translate("gui.no") to back,
        )).show()
    }

    /** Statement 36. */
    private fun runCommand(command: String) {
        val session = session ?: return
        val back = { guiRenderer.gui.pop() }
        val send = { session.secureChat.sendUnsignedCommand(command) }
        val result = CommandCheck.check(session, command)
        // A clicked command always comes from the chat screen, so there is a screen to return to and chat.copy is the accept button.
        val (message, accept) = ChatLayout.commandConfirmation(result) ?: run {
            send()
            return reopen()
        }
        val action: () -> Unit = if (result != CommandCheck.Results.SIGNATURE_REQUIRED) {
            { send(); back() }
        } else {
            { SystemUtil.api?.setClipboard("/$command"); back() }
        }
        ChatConfirmScreen(guiRenderer, translate("multiplayer.confirm_command.title"), translate(message, null, TextComponent(command).color(ChatColors.YELLOW)), null, ChatConfirmScreen.COMMAND_BUTTON_WIDTH, listOf(translate(accept) to action, translate("gui.back") to back)).show()
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = onMouseMove(position, absolute)

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        mouse = position
        cacheUpToDate = false
        if (active && input.isCapturingMouse) return input.onMouseMove(position - Vec2f(INPUT_LEFT.toFloat(), guiRenderer.scaledSize.y - 12.0f), absolute)
        if (active) input.rowAt(position, INPUT_LEFT)?.let { input.suggestions.hover(it) }
        return super<AbstractLayout>.onMouseMove(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        mouse = null
        updateTooltip(null)
        updateCursor(null)
        cacheUpToDate = false
        return super<AbstractLayout>.onMouseLeave()
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val height = guiRenderer.scaledSize.y
        if (!chatProfile.internal.hidden) {
            val internalOffset = Vec2f(size.x - internal.size.x, height - 40 - internal.size.y)
            val local = position - internalOffset
            if (local.x in 0.0f..internal.size.x && local.y in 0.0f..internal.size.y) return Pair(internal, local)
        }
        if (bed) {
            val local = position - bedButton()
            if (local.x >= 0.0f && local.y >= 0.0f && local.x < leaveBed.size.x && local.y < leaveBed.size.y) return Pair(leaveBed, local)
        }
        if (position.x >= INPUT_LEFT && position.y >= height - 12.0f) return Pair(input, position - Vec2f(INPUT_LEFT.toFloat(), height - 12.0f))
        return null
    }

    override fun onChildChange(child: Element) {
        forceSilentApply()
        super.onChildChange(child)
    }

    /** Statement 24: the in-bed chat opens while the player sleeps and becomes a normal chat or closes on waking. */
    private fun tickBed() {
        val player = session?.player
        val sleeping = player?.isSleeping == true
        if (sleeping && !player.isDeadOrDying && !active && guiRenderer.gui.elementOrder.isEmpty()) {
            bed = true
            open(false)
        } else if (!sleeping && bed && active) {
            bed = false
            canPop = true
            log.resetScroll()
            history.layout()
            if (input.value.isEmpty() || restored) guiRenderer.gui.pop()
        }
    }

    override fun tick() {
        val paused = context.paused
        session?.chat?.tick(paused)
        if (paused) return
        super.tick()
        tick++
        if (log.pendingDeletions > 0) log.tick(tick, marker())
        if (!active) cacheUpToDate = false
        tickBed()
        internal.tick()
        input.tick()
    }

    /** A wrapped line: [pieces] in display order for hit testing, starting with the space of a continuation line when it is [indented]; [element] draws the text after it. */
    class Line(val pieces: List<TextComponent>, val element: TextElement, val indented: Boolean) {
        @Volatile
        private var measured: Measured? = null

        /** What drawing and hit testing share, made by [measure] once per font revision [fonts]. */
        fun measured(fonts: Int, measure: (Int) -> Measured) = measured?.takeIf { it.fonts == fonts } ?: measure(fonts).also { measured = it }
    }

    /** A [Line] in the fonts of revision [fonts]: the width of its [indent] and the drawn bounds of its pieces, which [measure] finds and tells whether they stay. */
    class Measured(val fonts: Int, val indent: Float, private val measure: () -> Pair<TextLayout.Bounds, Boolean>) {
        @Volatile
        private var bounds: TextLayout.Bounds? = null

        /** Measured when something can be hit for the first time, and at every call while sprites load. */
        fun bounds(): TextLayout.Bounds {
            bounds?.let { return it }
            val (bounds, settled) = measure()
            if (settled) this.bounds = bounds
            return bounds
        }
    }

    /** The queue notice for [size] queued messages laid out with the fonts of revision [fonts]: [pieces] in display order and their drawn [bounds]. */
    private class QueueLine(val size: Int, val fonts: Int, val text: ChatComponent, val pieces: List<TextComponent>, val bounds: TextLayout.Bounds)

    companion object : HUDBuilder<LayoutedGUIElement<ChatElement>>, GUIBuilder<LayoutedGUIElement<ChatElement>> {
        override val identifier = libreblock("chat_hud")
        private val COMMAND = libreblock("open_command_chat")
        val EXPAND_QUEUE = minecraft("internal/expand_chat_queue")
        const val CHAT_INPUT_MARGIN = 2.0f
        private const val TAG_TOOLTIP_WIDTH = 210
        private const val INPUT_LEFT = 4

        /** The text a chat screen opens with brings up no list (command/arguments rule 31). */
        private val START = CommandBoxSettings.CHAT_SCREEN.suggestionsShownAtStart

        fun open(guiRenderer: GUIRenderer, text: String) {
            guiRenderer.gui.open(ChatElement)
            guiRenderer.gui[ChatElement].layout.setInput(text, auto = START)
        }

        /**
         * Opens the chat in command mode and inserts [command] at the cursor, after the `/` or a restored command draft.
         * A chat that is still open (also covered by another screen or kept for after one) has its input replaced by the command instead.
         */
        fun suggest(guiRenderer: GUIRenderer, command: String) {
            val chat = guiRenderer.gui[ChatElement].layout
            if (chat.active || chat.covered) return open(guiRenderer, "/$command")
            chat.open(true)
            chat.insert(command)
        }

        fun visibility(mode: ChatModes) = when (mode) {
            ChatModes.EVERYTHING -> ChatLog.Visibility.FULL
            ChatModes.COMMANDS_ONLY -> ChatLog.Visibility.SYSTEM
            ChatModes.NOTHING -> ChatLog.Visibility.HIDDEN
        }

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<ChatElement> {
            return LayoutedGUIElement(ChatElement(guiRenderer))
        }
    }
}
