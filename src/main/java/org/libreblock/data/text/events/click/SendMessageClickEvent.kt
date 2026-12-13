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

package org.libreblock.data.text.events.click

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.json.JsonObject
import org.libreblock.commands.arguments.UnattendedCommandChecker
import org.libreblock.commands.arguments.UnattendedCommandOutcome
import org.libreblock.data.registries.factory.name.MultiNameFactory
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ConfirmCommandDialog
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP

class SendMessageClickEvent(
    val message: String,
) : ClickEvent {

    override fun onClick(guiRenderer: GUIRenderer, position: Vec2f, button: MouseButtons, action: MouseActions) {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) {
            return
        }
        run(guiRenderer, message)
    }

    override fun serialize(json: Boolean) = mapOf("action" to "run_command", "command" to message)

    override fun hashCode(): Int {
        return message.hashCode()
    }

    override fun equals(other: Any?): Boolean {
        if (other !is SendMessageClickEvent) return false
        return other.message == message
    }

    companion object : ClickEventFactory<SendMessageClickEvent>, MultiNameFactory<SendMessageClickEvent> {

        /** A clicked run_command (rendering/text statement 52, ui/chat statement 36): one leading '/' is removed and the command is checked against the server's tree before it is sent unsigned. */
        fun run(guiRenderer: GUIRenderer, command: String) {
            val session = guiRenderer.context.session ?: return
            val screen = guiRenderer.gui.elementOrder.isNotEmpty()
            when (val outcome = UnattendedCommandChecker.check(command, session.commandDispatcher, session.createCommandContext(), hasFollowUpScreen = screen)) {
                is UnattendedCommandOutcome.SendUnsigned -> session.connection.send(CommandC2SP(outcome.command))
                is UnattendedCommandOutcome.Confirm -> ConfirmCommandDialog(guiRenderer, outcome).show()
            }
        }

        override val name: String = "send_message"
        override val aliases: Set<String> = setOf("run_command")

        override fun build(json: JsonObject, restricted: Boolean): SendMessageClickEvent {
            return SendMessageClickEvent((json["command"] ?: json.data).toString())
        }
    }
}
