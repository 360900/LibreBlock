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

package org.libreblock.data.chat.signature

import org.libreblock.data.chat.signature.ChatDisconnectException.Companion.BAD_CHAT_INDEX
import org.libreblock.data.chat.signature.ChatDisconnectException.Companion.GENERIC_REASON
import org.libreblock.data.chat.signature.ChatDisconnectException.Companion.INVALID_PACKET
import org.libreblock.data.chat.signature.ChatSignatureProperties.TOAST_TIME
import org.libreblock.data.chat.signature.lastSeen.LastSeenTracker
import org.libreblock.data.chat.signature.signer.MessageSigner3
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.PlayerPrivateKey
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.modding.event.events.SystemToastEvent
import org.libreblock.protocol.ProtocolUtil.encodeNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.SessionDataC2SP
import org.libreblock.protocol.packets.c2s.play.chat.ChatCommandSignedC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP
import org.libreblock.protocol.packets.c2s.play.chat.MessageAcknowledgementC2SP
import org.libreblock.protocol.packets.c2s.play.chat.SignedChatMessageC2SP
import org.libreblock.protocol.packets.s2c.play.chat.SignedChatMessageS2CP
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.security.SecureRandom
import java.time.Instant
import java.util.*

class LocalChatSession(val sessionId: UUID, val pair: PlayerPrivateKey, index: Int = 0) {
    val signer = MessageSigner3(sessionId, index)

    fun sign(sender: UUID, body: MessageBody) = signer.sign(pair.private, sender, body)
}

/** A connection's secure chat state (spec protocol/secure-chat). */
class SecureChat(private val session: PlaySession) {
    private val random = SecureRandom()
    var keys: ProfileKeySet = ProfileKeySet.Services
    var clock: () -> Instant = Instant::now
    var local: LocalChatSession? = null
    var enforce = false
        private set
    private var index = 0
    var tracker = LastSeenTracker(::ack)
        private set
    var cache = SignatureCache()
        private set
    /** Kept across reconfiguration and transfer, unseen on a fresh connection. */
    var toastShown = false

    /** The insecure-server toast of this connection, for a toast layer created after login. */
    var toast: SystemToastEvent? = null
        private set

    private val integrated get() = SingleplayerSessions.manager(session) != null

    private fun ack(offset: Int) = session.connection.send(MessageAcknowledgementC2SP(offset))

    /** Statements 5, 9, 26 and 36. */
    @Synchronized
    fun login(onlineMode: Boolean, enforcesSecureChat: Boolean) {
        local = null
        index = 0
        tracker = LastSeenTracker(::ack)
        cache = SignatureCache()
        enforce = enforcesSecureChat && !keys.empty
        if (onlineMode || SingleplayerSessions.manager(session)?.published == true) session.player.keyManagement.startPending()
        if (enforce || toastShown || integrated) return
        toastShown = true
        val title = session.languageView.forceTranslate(minecraft("multiplayer.unsecureserver.toast.title"))
        Log.log(LogMessageType.CHAT_IN, LogLevels.INFO) { title }
        val toast = SystemToastEvent(session, title, session.languageView.forceTranslate(minecraft("multiplayer.unsecureserver.toast")), TOAST_TIME)
        this.toast = toast
        session.events.fire(toast)
    }

    /** Statements 6 and 7. */
    fun tick() {
        session.player.keyManagement.tick(local != null)?.let { use(it) }
    }

    private fun fail(error: Throwable) {
        session.error = error
        session.terminate()
    }

    /** Statement 8. */
    @Synchronized
    fun use(pair: PlayerPrivateKey) {
        if (session.player.uuid != session.account.uuid) return
        if (local?.pair == pair) return
        val local = LocalChatSession(UUID.randomUUID(), pair)
        this.local = local
        session.connection.send(SessionDataC2SP(local.sessionId, pair.playerKey))
    }

    private fun now() = Instant.ofEpochMilli(clock().toEpochMilli())

    private fun sign(body: MessageBody) = local?.sign(session.player.uuid, body)

    /** Statement 13. */
    fun sendChat(message: String) {
        val time = now()
        val salt = random.nextLong()
        val acknowledgement = tracker.generate()
        val signature = sign(MessageBody(message, time, salt, acknowledgement.lastSeen))
        session.connection.send(SignedChatMessageC2SP(message.encodeNetwork(), time, salt, signature?.bytes, acknowledgement))
    }

    /** Statements 15 and 16; [arguments] are (name, value) in parse order. */
    fun sendCommand(command: String, arguments: List<Pair<String, String>>) {
        if (arguments.isEmpty()) return session.connection.send(CommandC2SP(command))
        val time = now()
        val salt = random.nextLong()
        val acknowledgement = tracker.generate()
        val signatures: MutableMap<String, ByteArray> = linkedMapOf()
        for ((name, value) in arguments) {
            sign(MessageBody(value, time, salt, acknowledgement.lastSeen))?.let { signatures[name] = it.bytes }
        }
        val packet = try {
            ChatCommandSignedC2SP(command, time, salt, signatures, acknowledgement)
        } catch (error: IllegalArgumentException) {
            return fail(ChatDisconnectException(GENERIC_REASON, error.toString(), cause = error))
        }
        session.connection.send(packet)
    }

    /** Statement 20. */
    fun reconfigure() {
        session.chat.reconfigure()
        val offset = tracker.takeOffset()
        if (offset > 0) ack(offset)
    }

    /** Statement 27. */
    fun reset(entry: PlayerAdditional) {
        entry.chatSession = null
        entry.validator = MessageValidator.fallback(enforce)
    }

    /** Statement 27, minecraft:player_info_update action initialize chat. */
    fun initialize(entry: PlayerAdditional, profile: UUID, data: RemoteChatSession?) {
        if (keys.empty || data == null || !keys.verify(profile, data.key)) return reset(entry)
        entry.chatSession = data
        entry.validator = MessageValidator.KeyBased(data.key)
    }

    /** Statement 22. */
    fun receive(packet: SignedChatMessageS2CP) {
        val received = clock()
        if (packet.globalIndex != index++) throw ChatDisconnectException(BAD_CHAT_INDEX)
        val lastSeen = packet.lastSeen.map { cache.unpack(it) ?: throw ChatDisconnectException(INVALID_PACKET) }
        cache.push(lastSeen, packet.signature)
        val entry = session.tabList.uuid[packet.sender] ?: return error(packet)
        val link = entry.chatSession?.let { MessageLink(packet.index, packet.sender, it.sessionId) } ?: MessageLink.unsigned(packet.sender)
        val message = SignedMessage(link, packet.signature, MessageBody(packet.content, packet.sent, packet.salt, LastSeenMessageList(lastSeen)), packet.unsignedContent, packet.filter)
        val validated = entry.validator.validate(message, received) ?: return error(packet)
        session.chat.receive(packet, validated, received)
    }

    /** Statement 32. */
    private fun error(packet: SignedChatMessageS2CP) = session.chat.error(packet.type, packet.senderName, packet.targetName, packet.sender, packet.signature?.bytes)

    /** Statement 30, step 6. */
    fun track(signature: ByteArray?, shown: Boolean) {
        tracker.track(MessageSignature(signature ?: return), shown)
    }

    /** Statement 23. */
    fun delete(packed: SignatureCache.PackedSignature) {
        val signature = cache.unpack(packed) ?: throw ChatDisconnectException(INVALID_PACKET)
        tracker.ignore(signature)
        session.chat.delete(signature.bytes)
    }
}
