/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.ChatSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.TextWidgets
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
import kotlin.math.max
import kotlin.math.min

/** The chat restrictions screen without its account reasons (spec ui/world-options-remote part C); shows the abilities captured when it opened. */
class ChatRestrictionsScreen(guiRenderer: GUIRenderer, mode: ChatModes) : SpecScreen(guiRenderer) {
    val abilities = Abilities.of(mode)
    private val glyphs = GlyphWidths { guiRenderer.context.font.default[it]?.advance?.toInt() ?: 0 }
    private val boldGlyphs = GlyphWidths { glyphs.width(it) + 1 }
    val restrictions: List<Pair<FocusableText, ButtonElement>> = abilities.restriction?.let { restriction ->
        val text = add(FocusableText(guiRenderer, TextWidgets.multiLine(tr(restriction.key).message, boldGlyphs, TEXT_WIDTH).map { TextComponent(it, color = ChatColors.RED).bold() }))
        listOf(text to button(tr(Restriction.ACTION), ACTION_WIDTH) { chatSettings() })
    } ?: emptyList()
    val permissions = add(FocusableText(guiRenderer, Permission.entries.flatMap { permission ->
        val allowed = permission !in abilities.denied
        TextWidgets.multiLine(tr(permission.key(allowed)).message, glyphs, TEXT_WIDTH).map { TextComponent(it, color = if (allowed) ChatColors.GREEN else ChatColors.RED) }
    }))
    val link = button(tr("options.online.xboxSettings")) {}.apply { disabled = true }
    val done = button(tr("gui.done")) { close() }
    private var scroll = 0

    override val narrationTitle get() = tr("restrictions_screen.title").plain

    enum class Restriction(val key: String) {
        CHAT_AND_COMMANDS("chat_restriction.chat_and_commands_disabled_by_options"),
        CHAT("chat_restriction.chat_disabled_by_options"),
        ;

        companion object {
            const val ACTION = "chat_restriction.chat_disabled_by_options.action"
        }
    }

    enum class Permission {
        SEND_MESSAGES, SEND_COMMANDS, RECEIVE_SYSTEM_MESSAGES, RECEIVE_PLAYER_MESSAGES;

        fun key(allowed: Boolean) = "restrictions_screen.permission.${name.lowercase()}.${if (allowed) "allowed" else "denied"}"
    }

    /** Statement 22: the Chat option gives at most one restriction. */
    class Abilities(val restriction: Restriction?, val denied: Set<Permission>) {
        companion object {
            fun of(mode: ChatModes) = when (mode) {
                ChatModes.NOTHING -> Abilities(Restriction.CHAT_AND_COMMANDS, Permission.entries.toSet())
                ChatModes.COMMANDS_ONLY -> Abilities(Restriction.CHAT, setOf(Permission.SEND_MESSAGES, Permission.RECEIVE_PLAYER_MESSAGES))
                ChatModes.EVERYTHING -> Abilities(null, emptySet())
            }
        }
    }

    /** Statement 24: Chat Settings takes this screen's place, so closing it returns to this screen's parent. */
    private fun chatSettings() {
        val own = guiRenderer.gui.find(this) ?: return
        val next = guiRenderer.gui.layout(ChatSettingsMenu(guiRenderer))
        guiRenderer.gui.rearrange { it[it.indexOf(own)] = next }
    }

    private fun bodyHeight() = restrictions.sumOf { (text, button) -> text.size.y.toInt() + button.size.y.toInt() } + (if (restrictions.isEmpty()) 0 else SPACER) + permissions.size.y.toInt()

    private fun scrollHeight(height: Int) = min(bodyHeight(), max(0, height - 2 * ScreenSpec.HEADER))

    override fun layout(width: Int, height: Int) {
        val area = scrollHeight(height)
        scroll = scroll.coerceIn(0, bodyHeight() - area)
        val x = (width - SCROLL_WIDTH) / 2
        val top = min(ScreenSpec.HEADER + ScreenSpec.CONTENT_MARGIN, height - ScreenSpec.FOOTER - area)
        val left = x + RESERVE
        val clip = Rect(x, top, SCROLL_WIDTH, area)
        var y = top - scroll
        for ((text, button) in restrictions) {
            move(text, left, y, clip = clip)
            y += text.size.y.toInt()
            move(button, left + (BODY_WIDTH - ACTION_WIDTH) / 2, y, clip = clip)
            y += button.size.y.toInt() + SPACER
        }
        move(permissions, left, y, clip = clip)
        val footer = ScreenSpec.HeaderFooter(width, height)
        val buttons = footer.centerX(2 * ScreenSpec.BUTTON_WIDTH + SPACING)
        move(link, buttons, footer.footerButtonY)
        move(done, buttons + ScreenSpec.BUTTON_WIDTH + SPACING, footer.footerButtonY)
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        scroll = (scroll - scrollOffset.y * WHEEL_STEP).toInt().coerceIn(0, max(0, bodyHeight() - scrollHeight(height)))
        forceSilentApply()
        return true
    }

    override fun drawForeground(canvas: HudCanvas) {
        val title = tr("restrictions_screen.title")
        canvas.text(title, ScreenSpec.centeredLeft(width / 2, canvas.width(title)), ScreenSpec.HeaderFooter(width, height).titleY)
    }

    /** A focusable text widget (ui/widgets statement 90): centred lines, no border unless focused, black fill only when focused. */
    class FocusableText(guiRenderer: GUIRenderer, val lines: List<ChatComponent>) : Element(guiRenderer) {
        private var focused = false
        override val canFocus get() = true

        init {
            _size = Vec2f(BODY_WIDTH, ScreenSpec.FONT_HEIGHT * lines.size + 2 * PADDING)
        }

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
        }

        override fun forceSilentApply() {
            cacheUpToDate = false
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            val width = size.x.toInt()
            val height = size.y.toInt()
            if (focused) {
                canvas.fill(1, 0, width, height, 0xFF000000.toInt())
                canvas.fill(0, 0, width, 1, HudCanvas.WHITE)
                canvas.fill(0, height - 1, width, height, HudCanvas.WHITE)
                canvas.fill(0, 0, 1, height, HudCanvas.WHITE)
                canvas.fill(width - 1, 0, width, height, HudCanvas.WHITE)
            }
            for ((index, line) in lines.withIndex()) canvas.text(line, PADDING + (width - 2 * PADDING - canvas.width(line)) / 2, PADDING + index * ScreenSpec.FONT_HEIGHT)
        }
    }

    companion object {
        const val BODY_WIDTH = 250
        const val PADDING = 4
        const val TEXT_WIDTH = BODY_WIDTH - 2 * PADDING
        const val RESERVE = 10
        const val SCROLL_WIDTH = BODY_WIDTH + 2 * RESERVE
        const val ACTION_WIDTH = 200
        const val SPACER = 10
        const val SPACING = 8
        const val WHEEL_STEP = 10

        /** Statement 9 and 21: the abilities at this moment. */
        fun open(guiRenderer: GUIRenderer) {
            guiRenderer.gui.push(ChatRestrictionsScreen(guiRenderer, guiRenderer.context.environment.profiles.gui.chat.chatMode))
        }
    }
}
