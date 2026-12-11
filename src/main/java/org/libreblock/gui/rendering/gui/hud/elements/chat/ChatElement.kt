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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.commands.nodes.ChatNode
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.message.ChatMessage
import org.libreblock.data.chat.message.FormattedChatMessage
import org.libreblock.data.chat.message.PlayerSentMessage
import org.libreblock.data.chat.message.SignedChatMessage
import org.libreblock.data.chat.message.internal.InternalChatMessage
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.AbstractLayout
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.elements.input.node.NodeTextInputElement
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.Skippable
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.ChatTag
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
import org.libreblock.util.Initializable
import org.libreblock.util.delegate.RenderingDelegate.observeRendering
import kotlin.math.floor

/** Chat display and chat screen (spec ui/hud statements 61 to 66). */
class ChatElement(guiRenderer: GUIRenderer) : Element(guiRenderer), AbstractLayout<Element>, Initializable, LayoutedElement, Skippable {
    private val profile = context.environment.profiles.gui
    private val chatProfile = profile.chat
    private val input = NodeTextInputElement(guiRenderer, ChatNode("", allowCLI = true), maxLength = 256).apply { parent = this@ChatElement }
    private val internal = InternalChatElement(guiRenderer).apply { parent = this@ChatElement }
    private val log = ChatLog<ChatComponent, TextElement>(::split)
    private val history: MutableList<String> = mutableListOf()
    private var historyIndex = -1
    private var tick = 0L
    private var mouse: Vec2f? = null
    private var tooltip: Pair<ChatComponent, TextPopper>? = null
    private var restricted: ChatComponent? = null
    override var activeElement: Element? = null
    override var activeDragElement: Element? = null
    private var active = false
        set(value) {
            field = value
            log.focused = value
            historyIndex = history.size + 1
            forceApply()
        }
    override val skip // skips hud draw and draws it in gui stage
        get() = active || chatProfile.hidden
    override val activeWhenHidden: Boolean
        get() = true

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    private val scale get() = chatProfile.scale.coerceAtLeast(MIN_SCALE)
    private val entryHeight get() = HudSpec.chatLineHeight(chatProfile.lineSpacing)
    private val chatBottom get() = HudSpec.chatBottom(guiRenderer.scaledSize.y.toInt(), scale)
    private val maxWidth get() = HudSpec.chatMaxWidth(chatProfile.width.toInt(), scale)
    private val linesPerPage get() = (if (active) chatProfile.height else chatProfile.unfocusedHeight).toInt() / entryHeight

    init {
        for (property in arrayOf(chatProfile::width, chatProfile::scale, chatProfile::lineSpacing)) {
            property.observeRendering(this, context = context) { log.rebuild(); cacheUpToDate = false }
        }
        chatProfile::chatMode.observeRendering(this, context = context) { log.rebuild(visibility(it)); cacheUpToDate = false }
        log.rebuild(visibility(chatProfile.chatMode))
        forceSilentApply()
        input.onChangeCallback = {
            while (input._value.startsWith(' ')) {
                input._value.deleteCharAt(0)
                input._pointer--
                input.onChange()
            }
        }
    }

    private fun properties() = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = true, scale = scale)

    private fun split(entry: ChatLog.Entry<ChatComponent>): List<TextElement> {
        val properties = properties()
        val width = floor(chatProfile.width / scale).toInt() - (entry.tag?.splitReduction ?: 0)
        val full = TextElement(guiRenderer, entry.message, background = null, properties = properties)
        full.prefMaxSize = Vec2f(width * scale, -1.0f)
        full.forceSilentApply()
        return full.info.lines.map { TextElement(guiRenderer, it.text, background = null, properties = properties) }
    }

    override fun postInit() {
        context.events.listen<ChatMessageEvent> {
            val message = it.message
            if (message.type.position == ChatTextPositions.HOTBAR) return@listen
            if (message is InternalChatMessage && !chatProfile.internal.hidden) return@listen // message will be displayed in internal chat
            log.add(message.text, source(message), tag(message), tick)
            cacheUpToDate = false
        }

        context.input.bindings.register(libreblock("open_chat"), KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_T))) { guiRenderer.gui.open(ChatElement) }

        context.input.bindings.register(libreblock("open_command_chat"), KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_SLASH))) {
            guiRenderer.gui.open(ChatElement)
            this.input.value = "/"
        }

        context.input.bindings.register(libreblock("debug_clear_chat"), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_D))) {
            log.clear()
            cacheUpToDate = false
        }

        internal.postInit()
    }

    private fun source(message: ChatMessage) = when (message) {
        is InternalChatMessage -> ChatLog.Source.CLIENT_SYSTEM
        is PlayerSentMessage, is FormattedChatMessage -> ChatLog.Source.PLAYER
        else -> ChatLog.Source.SERVER_SYSTEM
    }

    private fun tag(message: ChatMessage): ChatTag? = when {
        message is SignedChatMessage -> when {
            message.sender.uuid == context.session?.account?.uuid -> null
            message.error != null -> ChatTag.NOT_SECURE
            message.parameters[ChatParameter.CONTENT]?.message.let { it != null && it != message.message } -> ChatTag.MODIFIED
            else -> null
        }

        message is PlayerSentMessage -> ChatTag.NOT_SECURE
        message is FormattedChatMessage -> ChatTag.SYSTEM
        else -> ChatTag.SINGLE_PLAYER_SYSTEM
    }

    private fun tooltip(entry: ChatLog.Entry<ChatComponent>): ChatComponent? {
        val tag = entry.tag ?: return null
        val language = context.session?.language ?: return null
        val text = language.forceTranslate(minecraft(tag.tooltip))
        if (tag != ChatTag.MODIFIED) return text
        return BaseComponent(text, "\n", TextComponent(entry.message.message).color(ChatColors.GRAY))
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
        if (!chatProfile.hidden || active) renderLines(offset, consumer, options)

        if (active) {
            input.render(offset + Vec2f(4.0f, height - 12.0f), consumer, options)
        }
    }

    private fun renderLines(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val scale = scale
        val canvas = HudCanvas(guiRenderer, offset + Vec2f(4.0f * scale, 0.0f), consumer, options, scale)
        val bottom = chatBottom
        val entry = entryHeight
        val textOffset = HudSpec.chatTextOffset(chatProfile.lineSpacing)
        val textOpacity = HudSpec.chatTextOpacity(chatProfile.opacity)
        val backgroundOpacity = chatProfile.textBackgroundOpacity
        val maxWidth = maxWidth
        val mouse = if (active) mouse?.let { Vec2f(it.x / scale - 4.0f, it.y / scale) } else null
        var tooltip: ChatComponent? = null

        val visible = synchronized(log) { (0 until linesPerPage).mapNotNull { log.lines.getOrNull(log.scroll + it) } }
        var count = 0
        var hovered = false
        for (index in visible.indices.reversed()) {
            val line = visible[index]
            val alpha = if (active) 1.0f else HudSpec.chatFade(tick - line.entry.tick)
            if (alpha <= 0.00001f) continue
            count++
            val entryBottom = bottom - index * entry
            val entryTop = entryBottom - entry
            val textTop = entryBottom - textOffset
            val textWidth = (line.content.size.x / scale).toInt()
            canvas.fill(-4, entryTop, maxWidth + 8, entryBottom, HudSpec.chatChannel(alpha * backgroundOpacity) shl 24)
            canvas.element(line.content, 0.0f, textTop.toFloat(), alpha * textOpacity)
            val tag = line.entry.tag ?: continue
            canvas.fill(-4, entryTop, -2, entryBottom, HudCanvas.alpha(floor(alpha * textOpacity * 255.0f).toInt(), tag.indicator))
            if (mouse == null) continue

            if (mouse.x >= 0 && mouse.x < textWidth && mouse.y >= entryTop && mouse.y < entryBottom) hovered = true
            val iconX = textWidth + 4
            val iconY = textTop - 1
            val inIcon = tag.icon != null && mouse.x >= iconX && mouse.x < iconX + 9 && mouse.y >= iconY && mouse.y < textTop + 9
            if (tag.icon != null && (inIcon || line.last && hovered)) canvas.sprite(tag.icon, iconX, iconY, 9, 9)
            if (inIcon || mouse.x >= -4 && mouse.x < -2 && mouse.y >= entryTop && mouse.y < entryBottom) tooltip = tooltip(line.entry)
            if (line.last) hovered = false
        }
        updateTooltip(tooltip)

        if (!active) return
        if (log.lines.size > 0) {
            val scrollbar = HudSpec.chatScrollbar(bottom, log.scroll, count, log.lines.size, entry)
            if (log.lines.size * entry != count * entry) {
                val colors = HudSpec.chatScrollbarColors(log.scroll, count * entry, log.lines.size, bottom, log.newMessages)
                canvas.fill(maxWidth + 4, scrollbar.top, maxWidth + 6, scrollbar.bottom, colors.color)
                canvas.fill(maxWidth + 5, scrollbar.top, maxWidth + 6, scrollbar.bottom, colors.edge)
            }
        }
        val restricted = restricted ?: return
        val above = bottom - (count + 1) * entry
        canvas.fill(-2, above, maxWidth + 8, above + entry, HudSpec.chatChannel(backgroundOpacity) shl 24)
        canvas.text(restricted, 0, above + entry - textOffset - 1, HudCanvas.alpha(HudSpec.chatChannel(textOpacity)))
    }

    private fun updateTooltip(text: ChatComponent?) {
        if (text == tooltip?.first) return
        tooltip?.second?.hide()
        tooltip = null
        val mouse = mouse ?: return
        text ?: return
        tooltip = Pair(text, TextPopper(guiRenderer, mouse, text).apply { prefMaxSize = Vec2f(TOOLTIP_WIDTH, -1.0f); show() })
    }

    /** The restricted prompt (statement 64), chosen when the chat screen is laid out. */
    private fun restrictedPrompt(): ChatComponent? {
        if (chatProfile.chatMode == ChatModes.EVERYTHING) return null
        val language = context.session?.language ?: return null
        val text = language.forceTranslate(minecraft("chat_screen.restricted")).message
        val prompt = { it: String -> TextComponent(it).color(ChatColors.RED).underline() }
        val width = { it: String -> HudCanvas.width(guiRenderer, TextComponent(it)) }
        val clipped = HudSpec.clipPrompt(text, maxWidth, width(ELLIPSIS), width) ?: return prompt(text)
        return BaseComponent(prompt(clipped), TextComponent(ELLIPSIS))
    }

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        if (active) {
            input.prefMaxSize = Vec2f(size.x - 4.0f, 12.0f)
            input.forceSilentApply()
            restricted = restrictedPrompt()
        }
        internal.forceSilentApply()
        cacheUpToDate = false
    }

    override fun onOpen() {
        active = true
        input.onOpen()
        if (!chatProfile.internal.hidden) internal.onOpen()
    }

    override fun onClose() {
        active = false
        log.resetScroll()
        updateTooltip(null)
        mouse = null
        input.value = ""
        input.onClose()
        internal.onClose()
    }

    override fun onCharPress(char: Int): Boolean {
        input.onCharPress(if (char == '§'.code) '&'.code else char)
        return true
    }

    private fun submit() {
        val value = input.value
        if (value.isBlank()) {
            return guiRenderer.gui.pop()
        }
        input.submit()
        input.value = ""
        if (history.lastOrNull() != value) {
            history += value
            while (history.size > ChatLog.MAX) history.removeAt(0)
        }
        historyIndex = history.size
        guiRenderer.gui.pop()
    }

    private fun scroll(delta: Int) {
        log.scroll(delta, linesPerPage)
        cacheUpToDate = false
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (input.onKey(key, type)) {
            return true
        }
        if (type != KeyChangeTypes.RELEASE) {
            when (key) {
                KeyCodes.KEY_ENTER -> submit()
                KeyCodes.KEY_PAGE_UP -> scroll(1)
                KeyCodes.KEY_PAGE_DOWN -> scroll(-1)
                KeyCodes.KEY_UP -> {
                    val size = history.size
                    if (historyIndex > size) {
                        historyIndex = size
                    }
                    if (historyIndex <= 0) {
                        return true
                    }
                    historyIndex--
                    input.value = history[historyIndex]
                }

                KeyCodes.KEY_DOWN -> {
                    val size = history.size
                    historyIndex++
                    if (historyIndex > size) {
                        return true
                    }
                    if (historyIndex == size) {
                        input.value = ""
                        return true
                    }
                    input.value = history[historyIndex]
                }

                else -> return super<AbstractLayout>.onKey(key, type)
            }
        }

        return true
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (!active) return false
        scroll(HudSpec.chatWheel(scrollOffset.y.toDouble(), guiRenderer.isKeyDown(ModifierKeys.SHIFT)))
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        mouse = position
        cacheUpToDate = false
        return super<AbstractLayout>.onMouseMove(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        mouse = null
        updateTooltip(null)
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
        if (position.x >= 4.0f && position.y >= height - 12.0f) return Pair(input, position - Vec2f(4.0f, height - 12.0f))

        val scale = scale
        val x = position.x / scale - 4.0f
        val y = position.y / scale
        val bottom = chatBottom
        if (x < 0.0f || y >= bottom) return null
        val index = ((bottom - y) / entryHeight).toInt()
        if (index >= linesPerPage) return null
        val line = synchronized(log) { log.lines.getOrNull(log.scroll + index) } ?: return null
        val textTop = bottom - index * entryHeight - HudSpec.chatTextOffset(chatProfile.lineSpacing)
        if (x * scale > line.content.size.x) return null
        return Pair(line.content, Vec2f(x * scale, (y - textTop) * scale))
    }

    override fun onChildChange(child: Element) {
        forceSilentApply()
        super.onChildChange(child)
    }

    override fun tick() {
        super.tick()
        tick++
        if (!active) cacheUpToDate = false
        internal.tick()
        input.tick()
    }

    companion object : HUDBuilder<LayoutedGUIElement<ChatElement>>, GUIBuilder<LayoutedGUIElement<ChatElement>> {
        override val identifier = libreblock("chat_hud")
        const val CHAT_INPUT_MARGIN = 2.0f
        private const val MIN_SCALE = 0.01f
        private const val TOOLTIP_WIDTH = 210.0f
        private const val ELLIPSIS = "..."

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
