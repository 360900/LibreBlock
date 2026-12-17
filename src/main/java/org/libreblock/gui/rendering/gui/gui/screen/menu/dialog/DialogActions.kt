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
package org.libreblock.gui.rendering.gui.gui.screen.menu.dialog

import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.commands.CommandCheck
import org.libreblock.data.dialog.DialogAction
import org.libreblock.data.dialog.DialogAfterAction
import org.libreblock.data.dialog.DialogHolder
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.dialog.DialogNavigation
import org.libreblock.data.dialog.DialogNavigation.Target
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.CustomClickEvent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatLayout
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CustomClickActionC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.system.SystemUtil
import java.net.URI

/** Runs dialog actions and the after-action transitions (spec ui/dialogs statements 30 to 32). */
object DialogActions {

    fun run(screen: DialogScreen, action: DialogAction?, afterAction: DialogAfterAction) {
        val target = DialogNavigation.target(afterAction)
        if (action == null) return DialogScreens.switch(screen, target)
        val session = screen.session
        val resolved = try {
            DialogLogic.resolve(action, screen.values())
        } catch (error: IllegalStateException) {
            session?.error = PacketHandleException(error)
            return
        } catch (error: Throwable) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not run dialog action $action: $error" }
            return
        }
        when (resolved) {
            is DialogAction.OpenURL -> openURL(screen, resolved.url, target)
            is DialogAction.RunCommand -> runCommand(screen, session, DialogLogic.stripCommand(resolved.command), target)
            is DialogAction.SuggestCommand -> {
                if (target == Target.PREVIOUS) previous(screen)?.nullCast<ChatElement>()?.replace(resolved.command)
                if (target != Target.CURRENT) DialogScreens.switch(screen, target)
            }

            is DialogAction.CopyToClipboard -> {
                if (resolved.value.isNotEmpty()) SystemUtil.api?.setClipboard(resolved.value)
                if (target != Target.CURRENT) DialogScreens.switch(screen, target)
            }

            is DialogAction.ShowDialog -> {
                val dialog = try {
                    val holder = resolved.dialog
                    if (holder is DialogHolder.Inline) holder.dialog else session?.dialogs?.resolve(holder)
                } catch (error: Throwable) {
                    Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not decode dialog ${resolved.dialog}: $error" }
                    null
                } ?: return
                DialogScreens.replace(screen, dialog)
            }

            is DialogAction.Custom -> {
                if (resolved.id !in CustomClickEvent.INTERNAL) session?.connection?.send(CustomClickActionC2SP(resolved.id, resolved.payload))
                DialogScreens.switch(screen, target)
            }

            is DialogAction.ChangePage -> {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Unhandled dialog action: $resolved" }
                if (target != Target.CURRENT) DialogScreens.switch(screen, target)
            }

            else -> Unit
        }
    }

    private fun previous(screen: DialogScreen): Any? {
        val order = screen.guiRenderer.gui.elementOrder.toList()
        val index = order.indexOfFirst { it is LayoutedGUIElement<*> && it.layout === screen }
        return order.getOrNull(index + 1)?.let { (it as? LayoutedGUIElement<*>)?.layout ?: it }
    }

    private fun openURL(screen: DialogScreen, uri: URI, target: Target) {
        val guiRenderer = screen.guiRenderer
        val url = uri.toURL()
        val chat = guiRenderer.environment.profiles.gui.chat
        when (ChatLayout.link(chat.webLinks, chat.promptLinks)) {
            ChatLayout.LinkActions.NOTHING -> return
            ChatLayout.LinkActions.OPEN -> {
                SystemUtil.api?.openURL(url)
                return
            }

            ChatLayout.LinkActions.CONFIRM -> Unit
        }
        URLConfirmationDialog(guiRenderer, url) { DialogScreens.switch(screen, target) }.show()
    }

    private fun runCommand(screen: DialogScreen, session: PlaySession?, command: String, target: Target) {
        if (session == null) return
        if (session.connection.nullCast<NetworkConnection>()?.state == ProtocolStates.CONFIGURATION) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Dialog commands can not run during configuration: $command" }
            return
        }
        val send = {
            session.connection.send(CommandC2SP(command))
            DialogScreens.switch(screen, target)
        }
        val check = CommandCheck.check(session, command)
        if (check == CommandCheck.Results.NO_ISSUES) return send()
        val guiRenderer = screen.guiRenderer
        val key = when (check) {
            CommandCheck.Results.PARSE_ERRORS -> "multiplayer.confirm_command.parse_errors"
            CommandCheck.Results.SIGNATURE_REQUIRED -> "multiplayer.confirm_command.signature_required"
            else -> "multiplayer.confirm_command.permissions_required"
        }
        lateinit var confirm: DialogConfirmScreen
        val back = { DialogScreens.close(guiRenderer, confirm) }
        val accept: Pair<ChatComponent, () -> Unit> = when {
            check != CommandCheck.Results.SIGNATURE_REQUIRED -> DialogScreens.translate(guiRenderer, "multiplayer.confirm_command.run_command") to send
            DialogScreens.targetIsNone(screen, target) && session.createCommandContext().canSendCommands() -> DialogScreens.translate(guiRenderer, "multiplayer.confirm_command.suggest_command") to {
                DialogScreens.switch(screen, target)
                ChatElement.open(guiRenderer, "/$command")
            }

            else -> DialogScreens.translate(guiRenderer, "chat.copy") to {
                SystemUtil.api?.setClipboard("/$command")
                DialogScreens.switch(screen, target)
            }
        }
        confirm = DialogConfirmScreen(
            guiRenderer,
            DialogScreens.translate(guiRenderer, "multiplayer.confirm_command.title"),
            DialogScreens.translate(guiRenderer, key, TextComponent(command).color(ChatColors.YELLOW)),
            listOf(accept, DialogScreens.translate(guiRenderer, "gui.back") to back),
            onEscape = back,
        )
        DialogScreens.push(guiRenderer, confirm)
    }
}
