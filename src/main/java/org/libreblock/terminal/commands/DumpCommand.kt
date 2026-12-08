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

package org.libreblock.terminal.commands

import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.util.crash.freeze.FreezeDumpUtil

object DumpCommand : Command {
    override var node = LiteralNode("dump").addChild(
        LiteralNode("freeze", executor = { stack ->
            FreezeDumpUtil.catchAsync {
                if (it.path == null) {
                    stack.print.print("§4Failed to create freeze dump!")
                    stack.print.print(it.dump)
                } else {
                    stack.print.print(BaseComponent(TextComponent("Freeze dump created and saved at ").color(ChatColors.DARK_RED), TextComponent(it.path).color(ChatColors.YELLOW).clickEvent(OpenFileClickEvent(it.path))))
                }
            }
        }),
    )
}
