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

package org.libreblock.data.registries.misc.event.game.handler.player

import org.libreblock.client.Client
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.chat.message.ClientChatMessage
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.container.creative.CreativeTooltip
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.game.GameEventHandler
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.PopupScreen
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.protocol.network.session.play.PlaySession

/** The demo hint values of game event 5. */
object DemoEventHandler : GameEventHandler {
    override val identifier = minecraft("demo_event")
    private val MOVEMENT = listOf("key.forward", "key.left", "key.back", "key.right")

    override fun handle(data: Float, session: PlaySession) {
        if (data == 0.0f) {
            Client.active?.openScreen { open(it, session) }
            return
        }
        val key = when (data) {
            101f -> "demo.help.movement"
            102f -> "demo.help.jump"
            103f -> "demo.help.inventory"
            104f -> "demo.day.6"
            else -> return
        }
        hint(session, key)
    }

    private fun hint(session: PlaySession, key: String) =
        session.chat.client(ClientChatMessage(CreativeTooltip.translate(session, key), session.registries.messageType[DefaultMessageTypes.CHAT]!!))

    private fun key(session: PlaySession, id: String) = TextComponent(OptionKeys.BINDINGS[id]?.let { KeyDisplayNames.of(session, it) } ?: id)

    private fun open(guiRenderer: GUIRenderer, session: PlaySession) {
        fun tr(key: String, vararg data: Any?) = session.language.forceTranslate(minecraft(key), *data)
        val help = BaseComponent(
            tr("demo.help.movementShort", *MOVEMENT.map { key(session, it) }.toTypedArray()), TextComponent("\n"), tr("demo.help.movementMouse"),
            TextComponent("\n"), tr("demo.help.jump", key(session, "key.jump")), TextComponent("\n"), tr("demo.help.inventory", key(session, "key.inventory")),
            TextComponent("\n\n"), tr("demo.help.fullWrapped"),
        )
        lateinit var popup: Intro
        popup = Intro(guiRenderer, tr("demo.help.title"), help, tr("demo.help.later") to {
            if (RenderingOptions.cursorCatch) guiRenderer.context.window.cursorMode = CursorModes.DISABLED
            popup.close()
        })
        val gui = guiRenderer.gui
        if (gui.screens.firstOrNull() is Intro) {
            val replacement = gui.layout(popup)
            gui.rearrange { it[0] = replacement }
        } else {
            gui.push(popup)
        }
    }

    private class Intro(gui: GUIRenderer, title: ChatComponent, help: ChatComponent, later: Pair<ChatComponent, () -> Unit>) :
        PopupScreen(gui, null, title, help, listOf(later)) {
        init {
            canPop = false
        }
    }
}
