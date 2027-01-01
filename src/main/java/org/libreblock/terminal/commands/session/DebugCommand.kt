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

package org.libreblock.terminal.commands.session

import org.libreblock.commands.nodes.ArgumentNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.parser.brigadier.bool.BooleanParser
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.stack.print.PrintTarget
import org.libreblock.data.chat.message.internal.DebugChatMessage
import org.libreblock.gui.rendering.system.opengl.buffer.OpenGlGpuBuffer
import org.libreblock.util.KUtil.format

object DebugCommand : SessionCommand {
    override var node = LiteralNode("debug")
        .addChild(LiteralNode("allowFly", executor = { it.fly() }, allowArguments = true).addChild(ArgumentNode("value", BooleanParser, executable = true)))
        .addChild(LiteralNode("network").addChild(
            LiteralNode("detach", executor = { it.session.connection.detach(); it.print.sendDebugMessage("Now you are alone on the wire...") }),
        ))
        .addChild(LiteralNode("cache").addChild(LiteralNode("biome", executor = { it.session.world.biomes.resetCache(); it.print.sendDebugMessage("Biome cache cleared!") })))
        .addChild(LiteralNode("stats", executor = { it.stats() }))


    private fun CommandStack.stats() {
        val world = session.world
        val (median, worst, frames) = session.debugSamples.frameWindow.drain()
        print.sendDebugMessage("stats chunks=${world.chunks.held} entities=${world.entities.size} gpu_buffers=${OpenGlGpuBuffer.LIVE.get()} frames=$frames frame_median_ms=$median frame_worst_ms=$worst")
    }

    private fun CommandStack.fly() {
        val session = joined
        val value: Boolean = this["value"] ?: !session.player.abilities.allowFly
        val abilities = session.player.abilities
        if (abilities.allowFly == value) {
            print.sendDebugMessage("Allow fly is already set to ${value.format()}§r!")
        } else {
            session.player.abilities = abilities.copy(allowFly = value)
            print.sendDebugMessage("Allow fly set to ${value.format()}§r!")
        }
    }


    private fun PrintTarget.sendDebugMessage(message: Any?) {
        this.print(DebugChatMessage(message.format(), prefix = DebugChatMessage.prefix(this)))
    }
}
