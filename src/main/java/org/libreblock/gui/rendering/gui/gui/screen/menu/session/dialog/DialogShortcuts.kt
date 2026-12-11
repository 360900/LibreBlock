/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog

import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.dialog.Dialog
import org.libreblock.data.dialog.DialogButton
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** The dialogs reachable from the pause screen and the quick actions key */
object DialogShortcuts {
    private val QUICK_ACTIONS = libreblock("quick_actions")
    const val SERVER_LINKS_WIDTH = 310
    const val SERVER_LINKS_EXIT_WIDTH = 200

    data class Shortcut(val label: ChatComponent, val dialog: () -> Dialog?)

    private fun decode(session: PlaySession, tag: Any?): Dialog? = try {
        DialogCodec.decode(tag, session.registries, session.language, session.dialogs.lookup)
    } catch (error: Throwable) {
        Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not decode dialog: $error" }
        null
    }

    private fun registered(session: PlaySession, id: ResourceLocation, title: Any, choices: () -> List<Dialog>): Dialog? {
        session.dialogs[id]?.let { return decode(session, it) }
        val text = ChatComponent.of(title)
        return Dialog(id, text, text, emptyList(), emptyList(), choices(), true, 2)
    }

    private fun list(session: PlaySession, tagged: List<Any?>, id: ResourceLocation, title: Any): Dialog? {
        return registered(session, id, title) { tagged.mapNotNull { decode(session, it) } }
    }

    fun pause(session: PlaySession): Shortcut? {
        val tagged = session.dialogs.tag(DialogRegistry.PAUSE_SCREEN_ADDITIONS_TAG) ?: emptyList()
        return when {
            tagged.size == 1 -> decode(session, tagged.first())?.let { dialog -> Shortcut(dialog.externalTitle) { dialog } }
            tagged.size > 1 -> Shortcut(ChatComponent.of("menu.custom_options".i18n())) { list(session, tagged, DialogRegistry.CUSTOM_OPTIONS, "menu.custom_options".i18n()) }
            session.serverLinks.isNotEmpty() -> Shortcut(ChatComponent.of("menu.server_links".i18n())) { serverLinks(session) }
            else -> null
        }
    }

    /** The registered `minecraft:server_links` dialog, else the built-in one (spec ui/multiplayer-realms section 8.4). */
    fun serverLinks(session: PlaySession): Dialog? {
        session.dialogs[DialogRegistry.SERVER_LINKS]?.let { return decode(session, it) }
        val exit = DialogButton(ChatComponent.of("gui.back".i18n()), null, null, SERVER_LINKS_EXIT_WIDTH)
        return Dialog(DialogRegistry.SERVER_LINKS, ChatComponent.of("menu.server_links.title".i18n()), ChatComponent.of("menu.server_links".i18n()), emptyList(), listOf(exit), emptyList(), true, 1, cancel = exit, buttonWidth = SERVER_LINKS_WIDTH)
    }

    fun quickActions(session: PlaySession): Dialog? {
        val tagged = session.dialogs.tag(DialogRegistry.QUICK_ACTIONS_TAG) ?: return null
        return when {
            tagged.isEmpty() -> null
            tagged.size == 1 -> decode(session, tagged.first())
            else -> list(session, tagged, DialogRegistry.QUICK_ACTIONS, "menu.quick_actions".i18n())
        }
    }

    fun register(guiRenderer: GUIRenderer) {
        guiRenderer.context.input.bindings.register(QUICK_ACTIONS, KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_G))) {
            val session = guiRenderer.context.session ?: return@register
            if (guiRenderer.gui.screens.isNotEmpty() || guiRenderer.context.input.isKeyDown(KeyCodes.KEY_F3)) return@register
            val dialog = quickActions(session) ?: return@register
            DialogStack.show(guiRenderer, session, dialog)
        }
    }
}
