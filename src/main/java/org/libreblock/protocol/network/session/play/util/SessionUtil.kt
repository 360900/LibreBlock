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
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.commands.nodes.ChatNode
import org.libreblock.commands.nodes.SessionNode.Companion.COMMAND_PREFIX
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.chat.ChatUtil
import org.libreblock.data.chat.message.internal.DebugChatMessage
import org.libreblock.data.chat.message.internal.InternalChatMessage
import org.libreblock.data.chat.signature.Acknowledgement
import org.libreblock.data.chat.signature.signer.MessageSigner
import org.libreblock.data.chat.signature.signer.MessageSigner3
import org.libreblock.data.entities.entities.player.compass.CompassPosition
import org.libreblock.data.entities.entities.player.local.ExperienceCondition
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.entities.entities.player.local.PlayerPrivateKey
import org.libreblock.data.entities.entities.player.local.SignatureKeyManagement
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.modding.event.events.chat.ChatMessageSendEvent
import org.libreblock.protocol.ProtocolUtil.encodeNetwork
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.chat.ChatCommandSignedC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP
import org.libreblock.protocol.packets.c2s.play.chat.SignedChatMessageC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.security.SecureRandom
import java.time.Instant

class SessionUtil(
    private val session: PlaySession,
) {
    val signer: MessageSigner = MessageSigner3(session.sessionId)
    val chunkReceiver = ChunkReceiver(session)
    var chunksLoadStarted = false
    private val random = SecureRandom()

    fun sendDebugMessage(raw: Any) {
        session.chat.client(DebugChatMessage(ChatComponent.of(raw)))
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

        val keyManagement = session.player.keyManagement
        keyManagement.acquire()
        try {
            val key = keyManagement.key
            if (key == null) {
                session.connection.send(SignedChatMessageC2SP(message.encodeNetwork(), time = Instant.now(), salt = 0, signature = null, acknowledgement = Acknowledgement.EMPTY))
                return
            }
            sendSignedMessage(key, trimmed)
        } finally {
            keyManagement.release()
        }
    }

    private fun sendSignedMessage(privateKey: PlayerPrivateKey, message: String) {
        val time = Instant.now()
        SignatureKeyManagement.verify(privateKey, time)
        val salt = random.nextLong()
        val uuid = session.player.uuid

        val acknowledgement = Acknowledgement.EMPTY

        val signature: ByteArray? = if (session.connection.nullCast<NetworkConnection>()?.client?.encrypted == true) {
            signer.signMessage(privateKey.private, message, null, salt, uuid, time, acknowledgement.lastSeen)
        } else {
            null
        }

        session.connection.send(SignedChatMessageC2SP(message.encodeNetwork(), time = time, salt = salt, signature = signature, acknowledgement = acknowledgement))
    }

    fun sendCommand(command: String, stack: CommandStack) {
        if (session.profiles.session.signature.sendCommandAsMessage) {
            return sendChatMessage(command)
        }
        val trimmed = ChatUtil.trimChatMessage(command).removePrefix(COMMAND_PREFIX.toString())
        ChatUtil.validateChatMessage(session, trimmed)
        val time = Instant.now()
        if (stack.size == 0) {
            session.connection.send(CommandC2SP(trimmed)) // TODO: remove
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Command $trimmed failed to parse!" }
            throw IllegalArgumentException("Empty command stack! Did the command fail to parse?")
        }
        val salt = SecureRandom().nextLong()
        val acknowledgement = Acknowledgement.EMPTY

        var signature: Map<String, ByteArray> = emptyMap()

        val keyManagement = session.player.keyManagement
        keyManagement.acquire()
        try {
            val privateKey = keyManagement.key
            privateKey?.let { SignatureKeyManagement.verify(privateKey, time) }
            if (privateKey != null && (session.connection is NetworkConnection && session.connection.client!!.encrypted) && session.profiles.session.signature.signCommands) {
                signature = stack.sign(signer, privateKey.private, salt, time)
            }

            if (signature.isEmpty()) {
                session.connection.send(CommandC2SP(trimmed))
            } else {
                session.connection.send(ChatCommandSignedC2SP(trimmed, time, salt, signature, acknowledgement))
            }
        } finally {
            keyManagement.release()
        }
    }

    fun prepareSpawn() {
        chunksLoadStarted = false
        session.player.items.reset()
        session.player.physics.reset()
        session.player.sounds.removed = true
        session.player.sounds = PlayerSounds(session.player)
        session.world.particle?.removeAll()

        session.player.healthCondition = HealthCondition()
        session.player.experienceCondition = ExperienceCondition()
        session.player.experienceDisplayStart = HudSpec.EXPERIENCE_UNSET
        session.player.postEffects = emptyList()
        session.camera.set(session.player)
    }

    fun resetWorld() {
        session.world.audio?.stopAll()
        chunkReceiver.reset()
        session.world.entities.clear(session)
        session.world.clear()
        session.player.compass = CompassPosition()
        session.debugSubscriber.clear()
    }

    fun respawn() {
        session.connection.send(ClientActionC2SP(ClientActionC2SP.ClientActions.PERFORM_RESPAWN))
    }
}
