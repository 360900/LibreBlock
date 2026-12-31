/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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

package org.libreblock.data.chat

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.SoundCategories
import org.libreblock.data.chat.ChatUtil.getMessageSender
import org.libreblock.data.chat.filter.FullFilter
import org.libreblock.data.chat.filter.SemiFilter
import org.libreblock.data.chat.message.ChatErrorMessage
import org.libreblock.data.chat.message.ChatMessage
import org.libreblock.data.chat.message.FormattedChatMessage
import org.libreblock.data.chat.message.SignedChatMessage
import org.libreblock.data.chat.message.SimpleChatMessage
import org.libreblock.data.chat.signature.SignedMessage
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.modding.event.events.chat.ChatConfigurationEvent
import org.libreblock.modding.event.events.chat.ChatDeleteEvent
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
import org.libreblock.protocol.packets.s2c.play.chat.SignedChatMessageS2CP
import org.libreblock.singleplayer.SingleplayerSessions
import java.time.Instant
import java.util.*

/** Chat message intake, the delay queue and chat narration of a session (spec ui/chat statements 1 to 15 and 37 to 43). */
class SessionChat(private val session: PlaySession) {
    private val profile get() = session.profiles.gui.chat
    val queue = ChatDelayQueue()
    val narrator = ChatNarrator({ profile.narrator }, { session.profiles.audio.volume.gain(SoundCategories.VOICE) })

    /** Players muted in the social interactions screen (ui/social-accessibility 1.8). */
    val hidden: MutableSet<UUID> get() = session.social.manager.muted

    /** Called with a released player message's signature and whether it was shown, for chat acknowledgement. */
    var acknowledge: (signature: ByteArray?, shown: Boolean) -> Unit = { signature, shown -> session.secureChat.track(signature, shown) }

    val delay get() = ChatDelayQueue.millis(profile.delay)
    private val integrated get() = SingleplayerSessions.manager(session) != null
    val receivesPlayer get() = profile.chatMode == ChatModes.EVERYTHING
    val receivesSystem get() = profile.chatMode != ChatModes.NOTHING

    private class Listener(val onMessage: (ChatMessage) -> Unit, val onDelete: (ByteArray) -> Unit)

    private val inboxLock = Any()
    private val inbox = ArrayDeque<Any>()
    private var listener: Listener? = null

    init {
        session::state.observe(this) {
            if (it == PlaySessionStates.DISCONNECTED || it == PlaySessionStates.ERROR) {
                queue.flush()
                synchronized(inboxLock) {
                    listener = null
                    inbox.clear()
                }
            }
        }
        session.events.listen<ChatMessageEvent> { onMessage(it.message) }
        session.events.listen<ChatDeleteEvent> { onDelete(it.signature) }
        session.events.listen<ChatConfigurationEvent> {
            if (it.phase == ChatConfigurationEvent.Phases.RESET) {
                synchronized(inboxLock) {
                    if (listener == null) inbox.clear()
                }
            }
        }
    }

    private fun onMessage(message: ChatMessage) {
        if (message.type.position == ChatTextPositions.HOTBAR) return
        synchronized(inboxLock) {
            val listener = this.listener
            if (listener != null) {
                listener.onMessage(message)
            } else {
                inbox.addLast(message)
                while (inbox.size > MAX_INBOX) inbox.removeFirst()
            }
        }
    }

    private fun onDelete(signature: ByteArray) {
        synchronized(inboxLock) {
            val listener = this.listener
            if (listener != null) {
                listener.onDelete(signature)
            } else {
                inbox.addLast(signature)
                while (inbox.size > MAX_INBOX) inbox.removeFirst()
            }
        }
    }

    fun attach(onMessage: (ChatMessage) -> Unit, onDelete: (ByteArray) -> Unit = {}) {
        synchronized(inboxLock) {
            this.listener = Listener(onMessage, onDelete)
            while (inbox.isNotEmpty()) {
                when (val entry = inbox.removeFirst()) {
                    is ChatMessage -> onMessage(entry)
                    is ByteArray -> onDelete(entry)
                }
            }
        }
    }

    fun detach() {
        synchronized(inboxLock) {
            listener = null
        }
    }

    /** Muted, or account blocked in online mode (ui/social-accessibility 1.9). */
    fun blocked(uuid: UUID): Boolean {
        val local = session.player.uuid
        return blocked(uuid, local, hidden) || (uuid != NIL && uuid != local && session.social.isAccountBlocked(uuid))
    }

    fun friendOnly(uuid: UUID) = friendOnly(uuid, session.player.uuid, false, null)

    private fun parameters(sender: ChatComponent, target: ChatComponent?, content: ChatComponent) = mapOf(ChatParameter.SENDER to sender, ChatParameter.TARGET to (target ?: TextComponent("")), ChatParameter.CONTENT to content)

    private fun display(message: ChatMessage) {
        session.events.fire(ChatMessageEvent(session, message))
    }

    /** Player chat on arrival, with the [message] its sender's validator returned (statement 3, protocol/secure-chat statement 30). */
    fun receive(packet: SignedChatMessageS2CP, message: SignedMessage, arrival: Instant) {
        val secureOnly = profile.onlyShowSecureChat
        val content = message.body.content
        val displayed = if (secureOnly) TextComponent(content) else message.unsigned ?: TextComponent(content)
        val signature = message.signature?.bytes
        queue.add(delay, signature) { release(packet, message, signature, displayed, secureOnly, arrival) }
    }

    /** Player chat on release (statement 4). */
    private fun release(packet: SignedChatMessageS2CP, signed: SignedMessage, signature: ByteArray?, displayed: ChatComponent, secureOnly: Boolean, arrival: Instant): Boolean {
        val text = signed.body.content
        val decorated = packet.type.chat.decorate(session.languageView, parameters(packet.senderName, packet.targetName, displayed))
        val trust = ChatTrust.evaluate(integrated && packet.sender == session.player.uuid, signature != null, arrival, signed.body.timestamp, decorated, text, signed.unsigned)
        val shown = !(secureOnly && trust == ChatTrust.NOT_SECURE) && !blocked(packet.sender) && signed.filter !is FullFilter && !friendOnly(packet.sender) && receivesPlayer
        if (!shown) {
            acknowledge(signature, false)
            return false
        }
        val filter = signed.filter
        val content = if (filter is SemiFilter) ChatText.filtered(text, filter.bitset, session.languageView.forceTranslate(minecraft("chat.filtered"))) else displayed
        val message = SignedChatMessage(session, text, packet.type, session.getMessageSender(packet.sender), parameters(packet.senderName, packet.targetName, content), filter, signed.body.timestamp, arrival, signature, trust)
        display(message)
        val senderName = session.tabList.exclusive { session.tabList.uuid[packet.sender]?.name }
        session.social.signedMessage(packet.sender, senderName ?: ChatText.raw(packet.senderName))
        narrator.narrate(ChatNarrator.Kind.CHAT, ChatText.raw(message.narration))
        acknowledge(signature, true)
        return true
    }

    /** Disguised chat (statement 5). */
    fun disguised(type: ChatMessageType, sender: ChatComponent, target: ChatComponent?, text: ChatComponent) {
        queue.add(delay, null) {
            if (!receivesPlayer) return@add false
            val message = FormattedChatMessage(session, type, parameters(sender, target, text))
            display(message)
            narrator.narrate(ChatNarrator.Kind.CHAT, ChatText.raw(message.narration))
            true
        }
    }

    /** A chat validation error (statement 6). */
    fun error(type: ChatMessageType, sender: ChatComponent, target: ChatComponent?, uuid: UUID, signature: ByteArray?) {
        queue.add(delay, null) {
            if (signature != null) acknowledge(signature, false)
            if (blocked(uuid) || friendOnly(uuid) || !receivesPlayer) return@add false
            val text = session.languageView.forceTranslate(minecraft("chat.validation_error"), TextComponent("").color(ChatColors.RED).italic())
            val message = ChatErrorMessage(session, type, parameters(sender, target, text))
            display(message)
            narrator.narrate(ChatNarrator.Kind.SYSTEM_OR_CHAT, ChatText.raw(message.narration))
            true
        }
    }

    /** System chat without the overlay flag (statement 9). */
    fun system(text: ChatComponent) {
        val name = ChatText.guessName(ChatText.deformat(ChatText.raw(text)))
        val uuid = name?.let { session.tabList.exclusive { session.tabList.seen[it] } } ?: NIL
        if (profile.hideMatchedNames && blocked(uuid)) return
        if (uuid != NIL && friendOnly(uuid)) return
        if (!receivesSystem) return
        display(SimpleChatMessage(text, session.registries.messageType[DefaultMessageTypes.CHAT]!!))
        narrator.narrate(ChatNarrator.Kind.SYSTEM_OR_CHAT, ChatText.raw(text))
    }

    /** Client system messages (statement 10). */
    fun client(message: ChatMessage) {
        display(message)
        narrator.narrate(ChatNarrator.Kind.SYSTEM, ChatText.raw(message.text))
    }

    /** System chat with the overlay flag, or the action bar packet with [narrate] off; [now] speaks immediately on the interrupting system channel. */
    fun overlay(text: ChatComponent, narrate: Boolean, now: Boolean = false) {
        display(SimpleChatMessage(text, session.registries.messageType[DefaultMessageTypes.GAME]!!))
        if (!narrate) return
        if (now) narrator.narrateNow(ChatText.raw(text)) else narrator.narrate(ChatNarrator.Kind.SYSTEM, ChatText.raw(text))
    }

    /** Delete chat (statement 15). */
    fun delete(signature: ByteArray) {
        if (queue.remove(signature)) return
        session.events.fire(ChatDeleteEvent(session, signature))
    }

    /** Every client tick, before the HUD tick (statement 12). */
    fun tick(paused: Boolean) {
        try {
            queue.tick(delay, paused)
        } catch (error: Throwable) {
            session.error = PacketHandleException(error)
            session.connection.disconnect()
        }
    }

    /** Configuration starts from play (statement 40). */
    fun reconfigure() {
        queue.flush()
        session.events.fire(ChatConfigurationEvent(session, ChatConfigurationEvent.Phases.START))
    }

    companion object {
        val NIL = UUID(0L, 0L)
        const val MAX_INBOX = 200

        /** Muted; never the nil id or the own one. */
        fun blocked(uuid: UUID, local: UUID, hidden: Set<UUID>): Boolean {
            if (uuid == NIL || uuid == local) return false
            return uuid in hidden
        }

        /** Statement 8. */
        fun friendOnly(uuid: UUID, local: UUID, friendsOnly: Boolean, friends: Set<UUID>?): Boolean {
            if (!friendsOnly || uuid == local) return false
            return friends == null || uuid !in friends
        }
    }
}
