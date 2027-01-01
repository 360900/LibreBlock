/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.input.key

import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.chat.message.ClientChatMessage
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.format

object DebugKeyBindings {
    val DEBUG_POLYGON = libreblock("debug_polygon")
    val CURSOR_MODE = libreblock("cursor_mode")

    val PAUSE_INCOMING = libreblock("network_pause_incoming")
    val PAUSE_OUTGOING = libreblock("network_pause_outgoing")

    fun register(context: RenderContext) {
        val bindings = context.input.bindings

        bindings.registerOverlay(context)
        bindings.registerRendering(context)
    }

    /** The F3 modifier, the overlay toggle and the crash hold key act with or without a world (ui/controls). */
    private fun BindingsManager.registerOverlay(context: RenderContext) {
        context.input.onDebugOverlayToggle = { context.debug.overlayVisible = !context.debug.overlayVisible }
        register(BindingsManager.DEBUG_MODIFIER, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3))) {}
        register(BindingsManager.DEBUG_OVERLAY, KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_F3))) {}
        // the hold marks F3 itself; the chord is no debug action, so its presses and repeats refresh nothing
        register(BindingsManager.DEBUG_CRASH, KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.CHANGE to setOf(KeyCodes.KEY_C)), debugAction = { false }) {}
    }

    fun registerPlay(context: RenderContext) {
        val bindings = context.input.bindings

        bindings.registerNetwork(context.requireSession())
    }

    /** LibreBlock's own feedback about a switch or mode: the text [key] with the coloured name of its new [value]. */
    fun state(key: String, value: Any): ChatComponent {
        val shown = value.format()
        val name = IntegratedLanguage.ownText("debug.value.${shown.message}").message
        return IntegratedLanguage.ownText(key, TextComponent(name, color = (shown as TextComponent).color))
    }

    /** Debug feedback: a chat line with the bold [debug.prefix] in yellow, or red for warnings */
    fun PlaySession.debugFeedback(key: String, warning: Boolean = false, vararg data: Any?) {
        val prefix = TextComponent(language.forceTranslate(minecraft("debug.prefix")).message, color = if (warning) ChatColors.RED else ChatColors.YELLOW).bold()
        val type = registries.messageType[DefaultMessageTypes.CHAT] ?: return
        chat.client(ClientChatMessage(BaseComponent(prefix, " ", language.forceTranslate(minecraft(key), data = data)), type))
    }

    /** F3+V (ui/controls statement 60): the `debug.version.header` feedback, then each of [lines] as a plain chat line */
    fun PlaySession.debugVersion(lines: List<String>) {
        debugFeedback("debug.version.header")
        val type = registries.messageType[DefaultMessageTypes.CHAT] ?: return
        for (line in lines) chat.client(ClientChatMessage(TextComponent(line), type))
    }

    private fun BindingsManager.registerNetwork(session: PlaySession) {
        register(PAUSE_INCOMING, KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
            KeyActions.STICKY to setOf(KeyCodes.KEY_I),
            ignoreConsumer = true,
        )) {
            val connection = session.connection.nullCast<NetworkConnection>() ?: return@register
            session.util.sendDebugMessage(state("debug.key.pause_incoming", it))
            connection.client!!.receiver.paused = it
        }

        register(PAUSE_OUTGOING, KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
            KeyActions.STICKY to setOf(KeyCodes.KEY_O),
            ignoreConsumer = true,
        )) {
            val connection = session.connection.nullCast<NetworkConnection>() ?: return@register
            session.util.sendDebugMessage(state("debug.key.pause_outgoing", it))
            connection.client!!.sender.paused = it
        }
    }

    private fun BindingsManager.registerRendering(context: RenderContext) {
        register(DEBUG_POLYGON, KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
            KeyActions.STICKY to setOf(KeyCodes.KEY_P),
        )) {
            val world = context.framebuffer.world
            world.toggleWireframe()
            context.session?.util?.sendDebugMessage(state("debug.key.polygon_mode", world.polygonMode))
        }


        register(CURSOR_MODE, KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
            KeyActions.PRESS to setOf(KeyCodes.KEY_M),
            ignoreConsumer = true,
        ), pressed = true) {
            val next = context.input.handler.toggleCursor()
            context.session?.util?.sendDebugMessage(state("debug.key.cursor_mode", next))
        }
    }
}
