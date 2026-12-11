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

import org.libreblock.commands.nodes.SignedNode
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.dialog.AfterAction
import org.libreblock.data.dialog.DialogAction
import org.libreblock.data.dialog.DialogTemplate
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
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

object DialogActions {

    enum class CommandChecks {
        VALID,
        PARSE_ERRORS,
        PERMISSIONS_REQUIRED,
        SIGNATURE_REQUIRED,
        ;
    }

    fun check(session: PlaySession, command: String): CommandChecks {
        val root = session.commands ?: return CommandChecks.PARSE_ERRORS
        val stack = CommandStack(session)
        try {
            root.parse(CommandReader(command), stack)
        } catch (_: Throwable) {
            return CommandChecks.PARSE_ERRORS
        }
        val nodes = stack.nodes
        if (nodes.any { it is SignedNode && it.sign }) return CommandChecks.SIGNATURE_REQUIRED
        if (nodes.any { it.restricted }) return CommandChecks.PERMISSIONS_REQUIRED
        return CommandChecks.VALID
    }

    private fun configuration(session: PlaySession) = (session.connection as? NetworkConnection)?.state == ProtocolStates.CONFIGURATION

    /** Switches from [screen] to the screen its after action targets */
    fun target(screen: DialogScreen, after: AfterAction) {
        val gui = screen.guiRenderer.gui
        gui.rearrange { stack ->
            val element = DialogStack.element(stack, screen) ?: return@rearrange
            DialogStack.transition(stack, element, after) { gui.layout(WaitingForResponseScreen(screen.guiRenderer, screen.session)) }
        }
    }

    fun run(screen: DialogScreen, action: DialogAction?, after: AfterAction) {
        val session = screen.session
        when (action) {
            null -> target(screen, after)
            is DialogAction.Custom -> {
                session.connection.send(CustomClickActionC2SP(action.id, action.payload))
                target(screen, after)
            }

            is DialogAction.DynamicCustom -> {
                session.connection.send(CustomClickActionC2SP(action.id, DialogTemplate.payload(action.additions, screen.tags())))
                target(screen, after)
            }

            is DialogAction.RunCommand -> command(screen, action.command.removePrefix("/"), after)
            is DialogAction.DynamicRunCommand -> {
                val command = try {
                    DialogTemplate.command(action.template, screen.templates())
                } catch (error: IllegalStateException) {
                    session.error = PacketHandleException(error)
                    return
                }
                command(screen, command, after)
            }

            is DialogAction.ShowDialog -> {
                target(screen, after)
                DialogStack.show(screen.guiRenderer, session, action.dialog)
            }

            is DialogAction.OpenURL -> {
                val chat = screen.guiRenderer.environment.profiles.gui.chat
                when (ChatLayout.link(chat.webLinks, chat.promptLinks)) {
                    ChatLayout.LinkActions.NOTHING -> Unit
                    ChatLayout.LinkActions.OPEN -> SystemUtil.api?.openURL(action.url.toURL())
                    ChatLayout.LinkActions.CONFIRM -> {
                        target(screen, after)
                        URLConfirmationDialog(screen.guiRenderer, action.url.toURL()).show()
                    }
                }
            }

            is DialogAction.CopyToClipboard -> {
                SystemUtil.api?.setClipboard(action.value)
                target(screen, after)
            }

            is DialogAction.SuggestCommand -> target(screen, after)
            is DialogAction.ChangePage -> {
                Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Dialogs can not change book pages" }
                target(screen, after)
            }
        }
    }

    private fun command(screen: DialogScreen, command: String, after: AfterAction) {
        val session = screen.session
        if (configuration(session)) {
            Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Can not run a command during configuration: $command" }
            return
        }
        val run = {
            session.connection.send(CommandC2SP(command))
            target(screen, after)
        }
        when (check(session, command)) {
            CommandChecks.VALID -> run()
            CommandChecks.PARSE_ERRORS -> ConfirmCommandScreen.open(screen.guiRenderer, command, "multiplayer.confirm_command.parse_errors", copy = false, run)
            CommandChecks.PERMISSIONS_REQUIRED -> ConfirmCommandScreen.open(screen.guiRenderer, command, "multiplayer.confirm_command.permissions_required", copy = false, run)
            CommandChecks.SIGNATURE_REQUIRED -> ConfirmCommandScreen.open(screen.guiRenderer, command, "multiplayer.confirm_command.signature_required", copy = true) {
                SystemUtil.api?.setClipboard("/$command")
                target(screen, after)
            }
        }
    }
}
