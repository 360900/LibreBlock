/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.chat

import de.bixilon.kutil.bit.BitByte.isBitMask
import org.libreblock.commands.arguments.*
import org.libreblock.commands.nodes.CommandNode
import org.libreblock.commands.nodes.SessionNode
import org.libreblock.commands.nodes.builder.ArgumentNodes
import org.libreblock.commands.nodes.builder.CommandNodeBuilder
import org.libreblock.commands.parser.ArgumentParser
import org.libreblock.commands.parser.brigadier._double.DoubleParser
import org.libreblock.commands.parser.brigadier._float.FloatParser
import org.libreblock.commands.parser.brigadier._int.IntParser
import org.libreblock.commands.parser.brigadier._long.LongParser
import org.libreblock.commands.parser.brigadier.bool.BooleanParser
import org.libreblock.commands.parser.brigadier.string.StringParser
import org.libreblock.commands.parser.factory.LootContextParser
import org.libreblock.commands.parser.libreblock.dummy.DummyParser
import org.libreblock.commands.parser.minecraft.component.ChatComponentParser
import org.libreblock.commands.parser.minecraft.message.MessageParser
import org.libreblock.commands.parser.minecraft.resource.ResourceParser
import org.libreblock.commands.parser.minecraft.resource.location.ResourceLocationParser
import org.libreblock.commands.parser.minecraft.resource.tag.ResourceOrTagParser
import org.libreblock.commands.parser.minecraft.score.holder.ScoreHolderParser
import org.libreblock.commands.parser.minecraft.target.TargetParser
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class CommandsS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val nodes: List<CommandNodeBuilder>
    val rootNodeIndex: Int

    init {
        val count = buffer.readVarInt()
        check(count >= 0) { "Negative command node count: $count" }
        nodes = List(count) { buffer.readCommandNode() }
        rootNodeIndex = buffer.readVarInt()
        validateRedirects()
        validateChildren()
    }

    override fun handle(session: PlaySession) {
        session.commands = build()
        session.commandDispatcher = CommandDispatcher(build26())
    }

    fun build26(): CommandNode26.Root {
        val root = nodes.getOrNull(rootNodeIndex)
        if (root == null || root.type != ArgumentNodes.ROOT) throw IllegalArgumentException("Command root node $rootNodeIndex is not a root")
        return build26(rootNodeIndex, arrayOfNulls(nodes.size)) as CommandNode26.Root
    }

    private fun build26(index: Int, built: Array<CommandNode26?>): CommandNode26 {
        built.getOrNull(index)?.let { return it }
        val builder = nodes.getOrNull(index) ?: throw IllegalArgumentException("Command node index $index outside the node list")

        val redirect = if (builder.type == ArgumentNodes.ROOT) null else builder.redirectNode?.let { build26(it, built) }
        val node: CommandNode26 = when (builder.type) {
            ArgumentNodes.ROOT -> CommandNode26.Root()
            ArgumentNodes.LITERAL -> CommandNode26.Literal(
                name = builder.name ?: "",
                executable = builder.executable,
                restricted = builder.restricted,
                redirect = redirect,
            )
            ArgumentNodes.ARGUMENT -> CommandNode26.Argument(
                name = builder.name ?: "",
                type = builder.argumentType26 ?: WordArgumentType,
                executable = builder.executable,
                restricted = builder.restricted,
                redirect = redirect,
                customSuggestion = builder.customSuggestion,
            )
            else -> throw IllegalStateException("Type not set")
        }
        built[index] = node

        for (childIndex in builder.children ?: IntArray(0)) {
            val child = build26(childIndex, built)
            if (nodes.getOrNull(childIndex)?.type != ArgumentNodes.ROOT) node.addChild(child)
        }
        return node
    }

    private fun build(): SessionNode {
        val root = nodes.getOrNull(rootNodeIndex)
        if (root == null || root.type != ArgumentNodes.ROOT) throw IllegalArgumentException("Command root node $rootNodeIndex is not a root")
        return build(rootNodeIndex, arrayOfNulls(nodes.size)) as SessionNode
    }

    private fun build(index: Int, built: Array<CommandNode?>): CommandNode {
        built.getOrNull(index)?.let { return it }
        val builder = nodes.getOrNull(index) ?: throw IllegalArgumentException("Command node index $index outside the node list")

        val redirect = if (builder.type == ArgumentNodes.ROOT) null else builder.redirectNode?.let { build(it, built) }
        val node = builder.build(true)
        node.redirect = redirect
        built[index] = node

        for (childIndex in builder.children ?: IntArray(0)) {
            val child = build(childIndex, built)
            if (nodes.getOrNull(childIndex)?.type != ArgumentNodes.ROOT) node.addChild(child)
        }

        return node
    }

    /** Clears every pending node whose redirect is not pending; a round that clears nothing is a cycle. */
    private fun validateRedirects() {
        val pending = BooleanArray(nodes.size) { true }
        settle(pending) { index -> nodes[index].redirectNode?.let { pending.getOrNull(it) } == true }
    }

    private fun validateChildren() {
        val pending = BooleanArray(nodes.size) { true }
        settle(pending) { index -> nodes[index].children?.any { pending.getOrNull(it) == true } == true }
    }

    private fun settle(pending: BooleanArray, waits: (Int) -> Boolean) {
        var remaining = pending.count { it }
        while (remaining > 0) {
            var cleared = 0
            for (index in pending.indices) {
                if (!pending[index] || waits(index)) continue
                pending[index] = false
                cleared++
            }
            check(cleared > 0) { "Command node cycle" }
            remaining -= cleared
        }
    }

    fun PlayInByteBuffer.readCommandNode(): CommandNodeBuilder {
        val builder = CommandNodeBuilder()
        val flags = readUnsignedByte()
        builder.type = when (flags and 0x03) {
            0, 3 -> ArgumentNodes.ROOT
            1 -> ArgumentNodes.LITERAL
            2 -> ArgumentNodes.ARGUMENT
            else -> throw IllegalArgumentException("Unknown command node kind ${flags and 0x03}")
        }
        builder.children = readChildren()
        builder.redirectNode = if (flags.isBitMask(0x08)) readVarInt() else null
        builder.executable = flags.isBitMask(0x04)
        builder.restricted = flags.isBitMask(0x20)

        when (builder.type) {
            ArgumentNodes.LITERAL -> builder.name = readString()
            ArgumentNodes.ARGUMENT -> {
                builder.name = readString()
                val typeId = session.registries.argumentType[readVarInt()]
                val argType = MinecraftArgumentTypes.read(typeId, this)
                builder.argumentType26 = argType
                builder.parser = legacyParserFor(argType, this)
                if (flags.isBitMask(0x10)) builder.customSuggestion = readSuggestionType()
            }

            else -> Unit
        }

        return builder
    }

    private fun legacyParserFor(argType: CommandArgumentType<*>, buffer: PlayInByteBuffer): ArgumentParser<*> = when (argType) {
        is BoolArgumentType -> BooleanParser
        is IntegerArgumentType -> IntParser(argType.min, argType.max)
        is LongArgumentType -> LongParser(argType.min, argType.max)
        is FloatArgumentType -> FloatParser(argType.min, argType.max)
        is DoubleArgumentType -> DoubleParser(argType.min, argType.max)
        is GreedyStringArgumentType -> StringParser(StringParser.StringModes.GREEDY)
        is QuotedStringArgumentType -> StringParser(StringParser.StringModes.QUOTED)
        is WordArgumentType -> StringParser(StringParser.StringModes.SINGLE)
        is EntityArgumentType -> TargetParser(argType.single, argType.playersOnly)
        is ScoreHolderArgumentType -> ScoreHolderParser(argType.multiple)
        is MessageArgumentType -> MessageParser
        is ComponentArgumentType -> ChatComponentParser
        is ResourceLocationArgumentType -> ResourceLocationParser
        is ResourceArgumentType -> ResourceParser(argType.registry, buffer.session.registries[argType.registry])
        is ResourceOrTagArgumentType -> ResourceOrTagParser(
            buffer.session.registries[argType.registry],
            buffer.session.tags[argType.registry] ?: buffer.session.legacyTags[argType.registry],
        )
        is SlotSourceArgumentType -> LootContextParser(slots = true)
        is InlineOrReferenceArgumentType -> LootContextParser()
        else -> DummyParser
    }

    private fun PlayInByteBuffer.readChildren(): IntArray {
        val available = remaining // the count's own bytes included
        val count = readVarInt()
        check(count in 0..available) { "Command child count $count above the $available bytes left" }
        return IntArray(count) { readVarInt() }
    }

    private fun PlayInByteBuffer.readSuggestionType(): CustomSuggestionSpec {
        return when (readVarInt()) {
            0 -> CustomSuggestionSpec.AskServer
            1 -> CustomSuggestionSpec.AvailableSounds
            2 -> CustomSuggestionSpec.SummonableEntities
            3 -> CustomSuggestionSpec.PostEffects
            4 -> CustomSuggestionSpec.Literal(readArray { readString() }.toList())
            else -> throw IllegalArgumentException("Unknown command suggestion type")
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Commands (nodes=$nodes, rootNode=$rootNodeIndex)" }
    }
}
