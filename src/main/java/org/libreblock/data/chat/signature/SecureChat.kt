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

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.client.server.ServerData
import org.libreblock.data.chat.signature.ChatDisconnectException.Companion.BAD_CHAT_INDEX
import org.libreblock.data.chat.signature.ChatDisconnectException.Companion.GENERIC_REASON
import org.libreblock.data.chat.signature.ChatDisconnectException.Companion.INVALID_PACKET
import org.libreblock.data.chat.signature.ChatSignatureProperties.TOAST_TIME
import org.libreblock.data.chat.signature.lastSeen.LastSeenTracker
import org.libreblock.data.chat.signature.signer.MessageSigner3
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.PlayerPrivateKey
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.modding.event.events.SystemToastEvent
import org.libreblock.protocol.ProtocolUtil.encodeNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.SessionDataC2SP
import org.libreblock.protocol.packets.c2s.play.chat.ChatCommandSignedC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP
import org.libreblock.protocol.packets.c2s.play.chat.MessageAcknowledgementC2SP
import org.libreblock.protocol.packets.c2s.play.chat.SignedChatMessageC2SP
import org.libreblock.protocol.packets.s2c.play.chat.SignedChatMessageS2CP
import org.libreblock.protocol.via.ViaTranslation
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

/** A connection's secure chat state; chat is signed only while the Sign Chat Messages option, the server entry or this connection's answer to [prompt] says so. */
class SecureChat(
    private val session: PlaySession,
    /** Asks the player whether to sign chat on this server; the answer comes back through [choose]. */
    private val prompt: () -> Unit,
    /** Stores a server entry after the player chose to always sign there. */
    private val save: (ServerData) -> Unit,
) {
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
    /** Kept across reconfiguration, unseen on a fresh connection. */
    var toastShown = false

    /** The insecure-server toast of this connection, for a toast layer created after login. */
    var toast: SystemToastEvent? = null
        private set

    @Volatile var choice: SigningChoices? = null
        private set

    private val held = ArrayDeque<() -> Unit>()

    @Volatile var sentUnsigned = false
        private set

    val signing: Boolean
        get() = session.profiles.gui.chat.signChat || session.server?.signChat == true || choice == SigningChoices.SIGN || choice == SigningChoices.SESSION

    val enforced get() = enforce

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
        session.player.keyManagement.forget()
        if (onlineMode) session.player.keyManagement.startPending()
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
        session.player.keyManagement.tick(local != null)
        settle()
    }

    /**
     * Starts the chat session once chat is signed here, then remembers an answer to always sign and releases the held messages.
     * Without a session and with no preparation left that could bring one, the held messages are dropped and the answer is forgotten.
     */
    private fun settle() {
        if (!signing) return
        // Signing may have been switched on after connecting.
        session.social.requestBlocked(session.account)
        val keys = session.player.keyManagement
        val release = synchronized(this) {
            keys.pair?.let { use(it) }
            if (local != null) {
                held.toList().also { held.clear() }
            } else {
                if (held.isEmpty() || keys.preparing) return
                held.clear()
                choice = null
                null
            }
        }
        if (release == null) return session.util.sendSystem(text("chat.signing.no_key"))
        val server = session.server
        if (choice == SigningChoices.SIGN && server != null && !server.signChat) {
            server.signChat = true
            save(server)
        }
        for (send in release) send()
    }

    /** Prepares a key pair when chat is signed here without a session and no pair is held or coming. */
    private fun request() {
        val keys = session.player.keyManagement
        if (local == null && keys.pair == null && !keys.preparing) keys.startPending()
    }

    private fun fail(error: Throwable) {
        session.error = error
        session.terminate()
    }

    /** Statement 8. */
    @Synchronized
    fun use(pair: PlayerPrivateKey) {
        if (!signing || session.player.uuid != session.account.uuid) return
        if (local?.pair == pair) return
        val local = LocalChatSession(UUID.randomUUID(), pair)
        this.local = local
        session.connection.send(SessionDataC2SP(local.sessionId, pair.playerKey))
    }

    private fun now() = Instant.ofEpochMilli(clock().toEpochMilli())

    private val signer get() = local?.takeIf { signing }

    private fun sign(body: MessageBody) = signer?.sign(session.player.uuid, body)

    /** False when [send] is held for the prompt or the chat session, or dropped because chat is off or no key pair came. */
    private fun allowed(send: () -> Unit): Boolean {
        if (integrated || !enforced) return true
        val action = synchronized(this) {
            when {
                signing -> {
                    if (local != null && held.isEmpty()) return true
                    held += send
                    if (local != null) return false
                    request()
                    ::settle
                }
                choice == SigningChoices.OFF -> ({ session.util.sendSystem(text("chat.signing.blocked")) })
                else -> {
                    held.clear()
                    held += send
                    prompt
                }
            }
        }
        action()
        return false
    }

    /**
     * Applies the player's answer to the prompt; null when it was closed without one, which drops the held message.
     * Signing starts the chat session (preparing a key pair when none is held) and sends the held message after it.
     */
    fun choose(choice: SigningChoices?) {
        if (choice == null || choice == SigningChoices.OFF) {
            synchronized(this) {
                held.clear()
                if (choice != null) this.choice = choice
            }
            if (choice != null) session.util.sendSystem(text("chat.signing.blocked"))
            return
        }
        this.choice = choice
        request()
        settle()
    }

    /** The kick [reason], with a note naming the option when chat or a command went out unsigned and the reason may be about that. */
    fun kickReason(reason: ChatComponent): ChatComponent {
        if (!sentUnsigned || unrelated(reason) || ViaTranslation.older(session.connection, ProtocolVersion.v1_19)) return reason
        return BaseComponent(reason, "\n\n", text("chat.signing.kicked"))
    }

    /** The game's own reasons name their cause; a server's own text may mean anything. */
    private fun unrelated(reason: ChatComponent): Boolean {
        val key = (reason as? BaseComponent)?.translationKey ?: return false
        return (key.startsWith("multiplayer.disconnect.") || key.startsWith("disconnect.")) && key !in SIGNING_REASONS
    }

    private fun text(key: String) = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(key))

    /** Statement 13. */
    fun sendChat(message: String) {
        if (!allowed { sendChat(message) }) return
        val time = now()
        val salt = random.nextLong()
        val acknowledgement = tracker.generate()
        val signature = sign(MessageBody(message, time, salt, acknowledgement.lastSeen))
        if (signature == null) sentUnsigned = true
        session.connection.send(SignedChatMessageC2SP(message.encodeNetwork(), time, salt, signature?.bytes, acknowledgement))
    }

    /** Statements 15 and 16; [arguments] are (name, value) in parse order. */
    fun sendCommand(command: String, arguments: List<Pair<String, String>>) {
        if (!allowed { sendCommand(command, arguments) }) return
        if (arguments.isEmpty()) return send(command)
        val time = now()
        val salt = random.nextLong()
        val acknowledgement = tracker.generate()
        val signatures: MutableList<Pair<String, ByteArray>> = mutableListOf()
        for ((name, value) in arguments) {
            sign(MessageBody(value, time, salt, acknowledgement.lastSeen))?.let { signatures += name to it.bytes }
        }
        val packet = try {
            ChatCommandSignedC2SP(command, time, salt, signatures, acknowledgement)
        } catch (error: IllegalArgumentException) {
            return fail(ChatDisconnectException(GENERIC_REASON, error.toString(), cause = error))
        }
        if (signatures.isEmpty()) sentUnsigned = true
        session.connection.send(packet)
    }

    /** Sends [command] with nothing to sign, as a clicked, dialog or lectern command; false when it was held for the prompt or the chat session, or dropped. */
    fun sendUnsignedCommand(command: String): Boolean {
        if (!allowed { sendUnsignedCommand(command) }) return false
        send(command)
        return true
    }

    /** A command packet carries no signature; it counts as unsigned when no chat session could have signed it. */
    private fun send(command: String) {
        if (signer == null) sentUnsigned = true
        session.connection.send(CommandC2SP(command))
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

    /** [data] if its key is signed for [profile], else null. Takes its time, so no lock is held meanwhile. */
    fun verified(profile: UUID, data: RemoteChatSession?) = data?.takeIf { !keys.empty && keys.verify(profile, it.key) }

    /** What minecraft:player_info_update does to initialize chat, with the [verified] session */
    fun initialize(entry: PlayerAdditional, data: RemoteChatSession?) {
        if (data == null) return reset(entry)
        entry.chatSession = data
        entry.validator = MessageValidator.KeyBased(data.key)
    }

    /** Statement 22. */
    fun receive(packet: SignedChatMessageS2CP) {
        val received = clock()
        if (packet.globalIndex != index++) throw ChatDisconnectException(BAD_CHAT_INDEX)
        val lastSeen = packet.lastSeen.map { cache.unpack(it) ?: throw ChatDisconnectException(INVALID_PACKET) }
        cache.push(lastSeen, packet.signature)
        val (link, validator) = session.tabList.exclusive {
            val entry = session.tabList.uuid[packet.sender] ?: return@exclusive null
            val link = entry.chatSession?.let { MessageLink(packet.index, packet.sender, it.sessionId) } ?: MessageLink.unsigned(packet.sender)
            link to entry.validator
        } ?: return error(packet)
        val message = SignedMessage(link, packet.signature, MessageBody(packet.content, packet.sent, packet.salt, LastSeenMessageList(lastSeen)), packet.unsignedContent, packet.filter)
        val validated = validator.validate(message, received) ?: return error(packet)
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

    private companion object {
        val SIGNING_REASONS = setOf("multiplayer.disconnect.unsigned_chat", "multiplayer.disconnect.chat_validation_failed", "multiplayer.disconnect.generic", "disconnect.genericReason")
    }
}

/** The answers of the signing prompt. */
enum class SigningChoices {
    /** Sign on this server, remembered in its server list entry. */
    SIGN,

    /** Sign on this server until disconnecting. */
    SESSION,

    /** Stay connected without sending chat or commands. */
    OFF,
}
