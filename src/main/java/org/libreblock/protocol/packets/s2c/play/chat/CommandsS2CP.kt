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
package org.libreblock.protocol.packets.s2c.play.chat

import de.bixilon.kutil.bit.BitByte.isBitMask
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.exception.Broken
import org.libreblock.commands.nodes.CommandNode
import org.libreblock.commands.nodes.NamedNode
import org.libreblock.commands.nodes.SessionNode
import org.libreblock.commands.nodes.builder.ArgumentNodes
import org.libreblock.commands.nodes.builder.CommandNodeBuilder
import org.libreblock.commands.parser.factory.ArgumentParserFactories
import org.libreblock.commands.parser.libreblock.dummy.DummyParser
import org.libreblock.commands.suggestion.factory.SuggestionFactories
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class CommandsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val nodes = buffer.readArray { buffer.readCommandNode() }.build()
    val rootNode = buffer.readVarInt().let { if (nodes.isEmpty()) null else nodes[it] }.nullCast<SessionNode?>()


    override fun handle(session: PlaySession) {
        session.commands = rootNode
    }

    private fun Array<CommandNodeBuilder>.build(): Array<CommandNode> {
        val nodes: Array<CommandNode?> = arrayOfNulls(this.size)
        for ((index, builder) in this.withIndex()) {
            val node = builder.build(true)
            nodes[index] = node
        }

        for ((index, builder) in this.withIndex()) {
            val node = nodes[index] ?: Broken()
            builder.redirectNode?.let { node.redirect = nodes[it] }

            builder.children?.let {
                for ((childIndex, child) in it.withIndex()) {
                    node.addChild(nodes.getOrNull(child) ?: throw IllegalArgumentException("Invalid child: $child for $childIndex"))
                }
            }
        }

        return nodes.unsafeCast()
    }


    fun PlayInByteBuffer.readCommandNode(): CommandNodeBuilder {
        val builder = CommandNodeBuilder()
        val flags = readUnsignedByte()
        val type = ArgumentNodes.VALUES[flags and 0x03]
        builder.type = type
        builder.children = readVarIntArray()
        builder.redirectNode = if (flags.isBitMask(0x08)) readVarInt() else null
        builder.executable = flags.isBitMask(0x04)
        if (NamedNode::class.java.isAssignableFrom(type.klass.java)) {
            builder.name = readString()
        }
        if (type == ArgumentNodes.ARGUMENT) {
            val parserName = if (versionId >= ProtocolVersions.V_22W12A) session.registries.argumentType[readVarInt()] else readResourceLocation()
            val parser = ArgumentParserFactories[parserName]
            if (parser == null) {
                Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Can not find parser: $parserName" }
                builder.parser = DummyParser
            } else {
                builder.parser = parser.read(this)
            }

            if (flags.isBitMask(0x10)) {
                val suggestionName = readResourceLocation()
                val suggestionType = SuggestionFactories[suggestionName]
                if (suggestionType == null) {
                    Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Can not find suggestion type: $suggestionName" }
                } else {
                    builder.suggestionType = suggestionType.build(this.session, this)
                }
            }
        }

        return builder
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Commands (nodes=$nodes, rootNode=$rootNode)" }
    }
}
