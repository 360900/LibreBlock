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

package org.libreblock.terminal.commands.rendering

import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.stack.CommandStack
import org.libreblock.data.chat.message.internal.DebugChatMessage
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderLoader.reloadShaders
import org.libreblock.gui.rendering.Rendering
import org.libreblock.terminal.commands.CommandException

object ReloadCommand : RenderingCommand {
    override var node = LiteralNode("reload", setOf("rl"))
        .addChild(LiteralNode("shaders", executor = { it.reload("Shaders") { reloadShaders() } }))
        .addChild(LiteralNode("textures", executor = { it.reload("Textures") { textures.reload() } }))

    private fun CommandStack.reload(name: String, reload: RenderContext.() -> Unit) {
        val context = Rendering.current ?: throw CommandException("Rendering is not loaded!")
        context.queue += {
            context.reload()
            print.print(DebugChatMessage(ChatComponent.of("$name reloaded!"), prefix = DebugChatMessage.prefix(print)))
        }
    }
}
