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

package org.libreblock.protocol.network.session.play.util

import org.libreblock.data.world.audio.PlayerSounds
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.nodes.ChatNode
import org.libreblock.commands.nodes.SessionNode.Companion.COMMAND_PREFIX
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.chat.ChatUtil
import org.libreblock.data.chat.message.SimpleChatMessage
import org.libreblock.data.chat.message.internal.DebugChatMessage
import org.libreblock.data.chat.message.internal.InternalChatMessage
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.entities.entities.player.compass.CompassPosition
import org.libreblock.data.entities.entities.player.local.ExperienceCondition
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.modding.event.events.chat.ChatMessageSendEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class SessionUtil(
    private val session: PlaySession,
) {
    val chunkReceiver = ChunkReceiver(session)

    fun sendDebugMessage(raw: Any) {
        session.chat.client(DebugChatMessage(ChatComponent.of(raw)))
    }

    fun sendSystem(message: ChatComponent) {
        session.chat.client(SimpleChatMessage(message, session.registries.messageType[DefaultMessageTypes.CHAT]!!))
    }

    fun sendInternal(raw: Any) {
        session.chat.client(InternalChatMessage(ChatComponent.of(raw)))
    }

    fun typeChat(message: String) {
        ChatNode.CHAT.execute(CommandReader(message), CommandStack(session))
    }

    fun sendChatMessage(message: String) {
        val trimmed = ChatUtil.trimChatMessage(message)
        ChatUtil.validateChatMessage(session, message)
        if (session.events.fire(ChatMessageSendEvent(session, trimmed))) {
            return
        }
        Log.log(LogMessageType.CHAT_OUT) { trimmed }
        session.secureChat.sendChat(trimmed)
    }

    fun sendCommandUnsigned(command: String) {
        val trimmed = ChatUtil.trimChatMessage(command).removePrefix(COMMAND_PREFIX.toString())
        ChatUtil.validateChatMessage(session, trimmed)
        session.connection.send(CommandC2SP(trimmed))
    }

    fun sendCommand(command: String, stack: CommandStack) {
        if (session.profiles.session.signature.sendCommandAsMessage) {
            return sendChatMessage(command)
        }
        val trimmed = ChatUtil.trimChatMessage(command).removePrefix(COMMAND_PREFIX.toString())
        ChatUtil.validateChatMessage(session, trimmed)
        val dispatcher: CommandDispatcher? = session.commandDispatcher
        if (dispatcher != null && dispatcher.root.children.isNotEmpty()) {
            val arguments = dispatcher.parse(trimmed, session.createCommandContext(), 0).collectMessageArguments(stopAtRootRedirect = true)
            return session.secureChat.sendCommand(trimmed, if (session.profiles.session.signature.signCommands) arguments else emptyList())
        }
        if (stack.size == 0) {
            session.connection.send(CommandC2SP(trimmed)) // TODO: remove
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Command $trimmed failed to parse!" }
            throw IllegalArgumentException("Empty command stack! Did the command fail to parse?")
        }
        session.secureChat.sendCommand(trimmed, if (session.profiles.session.signature.signCommands) stack.signableArguments() else emptyList())
    }

    /** Sends a command the player did not type, never signed; false when it needs a signature (spec protocol/secure-chat statement 17). */
    fun runCommand(command: String): Boolean {
        val stack = CommandStack(session)
        val valid = try {
            session.commands?.parse(CommandReader(command), stack) != null
        } catch (error: Throwable) {
            false
        }
        if (valid && stack.signableArguments().isNotEmpty()) return false
        session.connection.send(CommandC2SP(command))
        return true
    }

    fun prepareSpawn() {
        session.player.items.reset()
        session.player.listEntry = null
        session.player.physics.reset()
        session.player.sounds.removed = true
        session.player.sounds = PlayerSounds(session.player)
        session.world.particle?.removeAll()

        session.player.healthCondition = HealthCondition()
        session.player.experienceCondition = ExperienceCondition()
        session.player.experienceDisplayStart = HudSpec.EXPERIENCE_UNSET
        session.player.postEffects = emptyList()
        session.player.effects.clear()
        session.player.resetCombatStateForSpawn()
        session.camera.set(session.player)
    }

    fun resetWorld() {
        session.world.audio?.stopAll()
        session.world.entities.clear(session)
        session.world.clear()
        session.predictions.reset()
        session.player.compass = CompassPosition()
        session.debugSubscriber.clear()
    }

    fun respawn() {
        session.connection.send(ClientActionC2SP(ClientActionC2SP.ClientActions.PERFORM_RESPAWN))
    }
}
