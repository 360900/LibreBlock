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

import org.libreblock.data.chat.ChatText
import org.libreblock.data.chat.ChatTrust
import org.libreblock.data.chat.filter.PassFilter
import org.libreblock.data.chat.signature.lastSeen.LastSeenTracker
import org.libreblock.data.chat.signature.signer.MessageSigner3
import org.libreblock.data.chat.signature.signer.MessageSigningUtil
import org.libreblock.data.entities.entities.player.local.PlayerPrivateKey
import org.libreblock.data.entities.entities.player.local.ProfileKeyManager
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.chat.ChatMessageType
import org.libreblock.data.registries.chat.ChatParameter
import org.libreblock.data.registries.chat.TypeProperties
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.PlayerPublicKey
import org.libreblock.protocol.protocol.encryption.CryptManager
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.time.Duration
import java.time.Instant
import java.util.*
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Test vectors of spec protocol/secure-chat. */
class SecureChatVectorsTest {
    private val sender = UUID(0L, 1L)
    private val session = UUID(0L, 2L)
    private val zero = MessageSignature(ByteArray(256))

    private fun hex(hex: String) = hex.split(' ').filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()
    private fun repeat(hex: String, count: Int) = List(count) { hex }.joinToString(" ")
    private fun signature(last: Int) = MessageSignature(ByteArray(256).apply { this[255] = last.toByte() })
    private fun body(content: String = "hi", millis: Long = 1999L, salt: Long = 1L, lastSeen: List<MessageSignature> = emptyList()) = MessageBody(content, Instant.ofEpochMilli(millis), salt, LastSeenMessageList(lastSeen))
    private fun payload(body: MessageBody, index: Int = 0) = MessageSigningUtil.payload(MessageLink(index, sender, session), body)

    @Test
    fun `signing payload`() {
        val expected = hex("00 00 00 01 ${repeat("00", 15)} 01 ${repeat("00", 15)} 02 00 00 00 00 00 00 00 00 00 00 00 01 00 00 00 00 00 00 00 01 00 00 00 02 68 69 00 00 00 00")
        assertEquals(66, expected.size)
        assertContentEquals(expected, payload(body()))
    }

    @Test
    fun `payload seconds`() {
        assertContentEquals(hex("00 00 00 00 00 00 00 01"), payload(body(millis = 1000L)).copyOfRange(48, 56))
        assertContentEquals(hex("FF FF FF FF FF FF FF FF"), payload(body(millis = -1L)).copyOfRange(48, 56))
    }

    @Test
    fun `payload content`() {
        assertContentEquals(hex("00 00 00 02 C3 A9 00 00 00 00"), payload(body("é")).copyOfRange(56, 66))
        assertContentEquals(hex("00 00 00 01 3F 00 00 00 00"), payload(body("\uD800")).copyOfRange(56, 65))
        val lastSeen = payload(body(lastSeen = listOf(zero)))
        assertContentEquals(hex("00 00 00 01") + ByteArray(256), lastSeen.copyOfRange(lastSeen.size - 260, lastSeen.size))
    }

    @Test
    fun `chain end`() {
        val signer = MessageSigner3(session, Int.MAX_VALUE)
        val first = assertNotNull(signer.sign(KEYS.private, sender, body()))
        assertEquals(256, first.bytes.size)
        assertTrue(MessageSigningUtil.verify(KEYS.public, first, MessageLink(Int.MAX_VALUE, sender, session), body()))
        assertContentEquals(hex("7F FF FF FF"), payload(body(), Int.MAX_VALUE).copyOfRange(36, 40))
        assertNull(signer.sign(KEYS.private, sender, body()))
    }

    @Test
    fun `key signature payload`() {
        val key = PlayerPublicKey(Instant.ofEpochMilli(1000L), KEYS.public, byteArrayOf())
        val encoded = KEYS.public.encoded
        val payload = key.payload(sender)
        assertEquals(24 + encoded.size, payload.size)
        assertContentEquals(hex("${repeat("00", 15)} 01 00 00 00 00 00 00 03 E8") + encoded, payload)
    }

    @Test
    fun checksum() {
        assertEquals(1, LastSeenMessageList.EMPTY.checksum())
        assertEquals(-394403839, zero.hash())
        assertEquals(0xE87DE020.toInt(), 31 + zero.hash())
        assertEquals(0x20, LastSeenMessageList(listOf(zero)).checksum())
        assertEquals(-31, LastSeenMessageList(listOf(zero, zero)).checksum())
        assertEquals(-394403871, signature(0xE0).hash())
        assertEquals(0, (31 + signature(0xE0).hash()) and 0xFF)
        assertEquals(1, LastSeenMessageList(listOf(signature(0xE0))).checksum())
        assertEquals(0x21, LastSeenMessageList(listOf(signature(0x01))).checksum())
    }

    @Test
    fun `tracker update`() {
        val tracker = LastSeenTracker { throw AssertionError("no ack") }
        val a = zero
        val b = signature(1)
        val c = MessageSignature(ByteArray(256))
        tracker.track(a, true)
        tracker.track(b, false)
        tracker.track(c, true)
        val first = tracker.generate()
        assertEquals(3, first.offset)
        assertEquals(BitSet().apply { set(17); set(19) }, first.acknowledged)
        assertContentEquals(hex("00 00 0A"), first.acknowledged.toByteArray().copyOf(3))
        assertEquals(listOf(a, c), first.lastSeen.entries)
        assertEquals(-31, first.checksum)

        val second = tracker.generate()
        assertEquals(0, second.offset)
        assertEquals(first.acknowledged, second.acknowledged)
        assertEquals(first.lastSeen, second.lastSeen)
    }

    @Test
    fun `tracker repeated signature`() {
        val tracker = LastSeenTracker { throw AssertionError("no ack") }
        tracker.track(zero, true)
        tracker.track(zero, true)
        val update = tracker.generate()
        assertEquals(1, update.offset)
        assertEquals(BitSet().apply { set(19) }, update.acknowledged)
    }

    @Test
    fun `tracker ack threshold`() {
        val acks = mutableListOf<Int>()
        val tracker = LastSeenTracker { acks += it }
        repeat(64) { tracker.track(MessageSignature(ByteArray(256).apply { this[0] = 1; this[1] = it.toByte() }), true) }
        assertEquals(emptyList(), acks)
        tracker.track(signature(7), true)
        assertEquals(listOf(65), acks)
        assertEquals(0, tracker.offset)
    }

    @Test
    fun `tracker ignore`() {
        val tracker = LastSeenTracker { throw AssertionError("no ack") }
        tracker.track(zero, true)
        tracker.ignore(zero)
        val update = tracker.generate()
        assertEquals(1, update.offset)
        assertTrue(update.acknowledged.isEmpty)
        assertEquals(emptyList(), update.lastSeen.entries)
        assertEquals(1, update.checksum)

        val acknowledged = LastSeenTracker { throw AssertionError("no ack") }
        acknowledged.track(zero, true)
        acknowledged.generate()
        acknowledged.ignore(zero)
        assertEquals(listOf(zero), acknowledged.generate().lastSeen.entries)
    }

    @Test
    fun `signature cache`() {
        val a = signature(1)
        val b = signature(2)
        val s = signature(3)
        val t = signature(4)
        val cache = SignatureCache()
        cache.push(listOf(a, b), s)
        assertEquals(listOf(s, b, a), (0..2).map { cache[it] })
        cache.push(listOf(a), t)
        assertEquals(listOf(t, a, s, b), (0..3).map { cache[it] })

        assertEquals(a, cache.unpack(SignatureCache.PackedSignature(1, null)))
        assertEquals(zero, cache.unpack(SignatureCache.PackedSignature(-1, zero)))
        assertNull(cache.unpack(SignatureCache.PackedSignature(4, null)))
        assertFailsWith<IllegalArgumentException> { cache.unpack(SignatureCache.PackedSignature(128, null)) }
    }

    private fun signed(index: Int, salt: Long = 1L, millis: Long = 0L): SignedMessage {
        val body = body(salt = salt, millis = millis)
        val signature = MessageSigner3(session, index).sign(KEYS.private, sender, body)
        return SignedMessage(MessageLink(index, sender, session), signature, body, null, PassFilter)
    }

    @Test
    fun `key validator chain`() {
        val validator = MessageValidator.KeyBased(PlayerPublicKey(Instant.ofEpochMilli(Long.MAX_VALUE / 2), KEYS.public, byteArrayOf()))
        val now = Instant.ofEpochMilli(0L)
        val first = signed(0)
        assertSame(first, validator.validate(first, now))
        assertEquals(first, validator.validate(signed(0), now))
        assertNull(validator.validate(signed(0, salt = 2L), now))
        assertNull(validator.validate(signed(1), now))
        assertNull(validator.validate(first, now))
    }

    @Test
    fun `key validator gaps`() {
        val validator = MessageValidator.KeyBased(PlayerPublicKey(Instant.ofEpochMilli(Long.MAX_VALUE / 2), KEYS.public, byteArrayOf()))
        val now = Instant.ofEpochMilli(0L)
        assertNotNull(validator.validate(signed(2), now))
        assertNotNull(validator.validate(signed(5), now))
    }

    @Test
    fun `key validator expiry`() {
        val expiry = Instant.ofEpochMilli(1_000_000L)
        val grace = expiry.plus(Duration.ofHours(8))
        assertNotNull(MessageValidator.KeyBased(PlayerPublicKey(expiry, KEYS.public, byteArrayOf())).validate(signed(0), grace))
        assertNull(MessageValidator.KeyBased(PlayerPublicKey(expiry, KEYS.public, byteArrayOf())).validate(signed(0), grace.plusMillis(1L)))
        assertNull(MessageValidator.KeyBased(PlayerPublicKey(expiry, KEYS.public, byteArrayOf())).validate(signed(0).copy(signature = null), expiry))
    }

    @Test
    fun `accept unsigned validator`() {
        val now = Instant.ofEpochMilli(5L)
        val message = signed(3)
        val accepted = assertNotNull(MessageValidator.AcceptUnsigned.validate(message, now))
        assertNull(accepted.signature)
        assertEquals(MessageLink(0, sender, MessageLink.NIL), accepted.link)
        assertEquals(MessageBody("hi", now, 0L, LastSeenMessageList.EMPTY), accepted.body)
        assertNull(MessageValidator.RejectAll.validate(message, now))
    }

    private val chatType = ChatMessageType(minecraft("chat"), TypeProperties("chat.type.text", listOf(ChatParameter.SENDER, ChatParameter.CONTENT), emptyMap()), TypeProperties("chat.type.text.narrate", listOf(ChatParameter.SENDER, ChatParameter.CONTENT), emptyMap()), ChatTextPositions.CHAT)

    private fun trust(unsigned: ChatComponent?, content: String = "hi", age: Duration = Duration.ofMinutes(5), signed: Boolean = true): ChatTrust {
        val timestamp = Instant.ofEpochMilli(1_000_000L)
        val decorated = chatType.chat.decorate(TRANSLATOR, TextComponent("Steve"), null, unsigned ?: TextComponent(content))
        return ChatTrust.evaluate(false, signed, timestamp.plus(age), timestamp, decorated, content, unsigned)
    }

    @Test
    fun `trust levels`() {
        assertEquals(ChatTrust.SECURE, trust(null))
        assertEquals(ChatTrust.NOT_SECURE, trust(null, age = Duration.ofMinutes(7).plusMillis(1L)))
        assertEquals(ChatTrust.SECURE, trust(null, age = Duration.ofMinutes(7)))
        assertEquals(ChatTrust.NOT_SECURE, trust(null, signed = false))
        assertEquals(ChatTrust.MODIFIED, trust(TextComponent("hello")))
        assertEquals(ChatTrust.SECURE, trust(TextComponent("x"), content = "Steve"))
        assertEquals(ChatTrust.MODIFIED, trust(TextComponent("hi", font = minecraft("uniform"))))
        assertEquals(ChatTrust.SECURE, trust(TextComponent("hi", font = minecraft("default"))))
        assertEquals(ChatTrust.SECURE, ChatTrust.evaluate(true, false, Instant.MAX, Instant.EPOCH, TextComponent("x"), "hi", null))
        assertEquals("not_secure", ChatTrust.NOT_SECURE.name.lowercase())
    }

    private fun decoration(key: String, vararg parameters: ChatParameter, style: Map<String, Any> = emptyMap()) = TypeProperties(key, parameters.toList(), style)

    @Test
    fun decoration() {
        val outgoing = decoration("commands.message.display.outgoing", ChatParameter.TARGET, ChatParameter.CONTENT, style = mapOf("color" to "gray", "italic" to true))
        val line = outgoing.decorate(TRANSLATOR, TextComponent("Alex"), TextComponent("Steve"), TextComponent("yo"))
        assertEquals("You whisper to Steve: yo", line.message)
        for (segment in ChatTrust.segments(line).filterIsInstance<TextComponent>()) {
            assertEquals(ChatColors.GRAY, segment.color)
            assertTrue(FormattingCodes.ITALIC in segment.formatting)
        }
        assertEquals("You whisper to : yo", outgoing.decorate(TRANSLATOR, TextComponent("Alex"), null, TextComponent("yo")).message)

        val team = decoration("chat.type.team.text", ChatParameter.TARGET, ChatParameter.SENDER, ChatParameter.CONTENT)
        assertEquals("[Red] <Alex> go", team.decorate(TRANSLATOR, TextComponent("Alex"), TextComponent("[Red]"), TextComponent("go")).message)

        assertEquals("Steve says hi", chatType.narration?.decorate(TRANSLATOR, TextComponent("Steve"), null, TextComponent("hi"))?.message)
    }

    @Test
    fun `partially filtered`() {
        val filtered = ChatText.filtered("abcd", BitSet().apply { set(1); set(2) }, TRANSLATOR.forceTranslate(minecraft("chat.filtered")))
        val segments = ChatTrust.segments(filtered).filterIsInstance<TextComponent>().toList()
        assertEquals(listOf("a", "##", "d"), segments.map { it.message })
        assertEquals(ChatColors.DARK_GRAY, segments[1].color)
        assertEquals("chat.filtered", (segments[1].hoverEvent as TextHoverEvent).text.message)
        assertNull(segments[0].hoverEvent)
        assertFailsWith<IndexOutOfBoundsException> { ChatText.filtered("ab", BitSet().apply { set(2) }, TextComponent("chat.filtered")) }
    }

    private class Clock(var now: Instant) : () -> Instant {
        override fun invoke() = now
    }

    private fun pair(refreshAfter: Instant) = PlayerPrivateKey(KEYS.private, PlayerPublicKey(Instant.ofEpochMilli(Long.MAX_VALUE / 2), KEYS.public, byteArrayOf(1)), refreshAfter)

    @Test
    fun `key refresh timing`() {
        val start = Instant.ofEpochMilli(10_000_000L)
        val clock = Clock(start)
        var fetched = 0
        val manager = ProfileKeyManager({ fetched++; response(start.plus(Duration.ofMinutes(30))) }, null, clock, DIRECT)
        manager.prepare()
        assertEquals(1, fetched)
        clock.now = start.plus(Duration.ofMinutes(59))
        assertFalse(manager.refreshDue())
        clock.now = start.plus(Duration.ofMinutes(61))
        assertTrue(manager.refreshDue())
        manager.prepare()
        assertEquals(2, fetched)

        clock.now = start
        val later = ProfileKeyManager({ response(start.plus(Duration.ofHours(2))) }, null, clock, DIRECT)
        later.prepare()
        clock.now = start.plus(Duration.ofMinutes(61))
        assertFalse(later.refreshDue())
    }

    @Test
    fun `key fetch results`() {
        val clock = Clock(Instant.ofEpochMilli(10_000_000L))
        var response: () -> Map<String, Any>? = { response(clock.now) }
        val file = kotlin.io.path.createTempFile("profilekey", ".json").toFile()
        val manager = ProfileKeyManager({ response() }, file, clock, DIRECT)
        val held = assertNotNull(manager.prepare().get())
        assertFalse(file.exists())
        clock.now = clock.now.plus(Duration.ofHours(2))

        response = { throw IllegalStateException("missing key") }
        assertSame(held, manager.prepare().get())
        response = { response(clock.now).filterKeys { it != "keyPair" } }
        assertSame(held, manager.prepare().get())
        response = { response(clock.now) + ("publicKeySignatureV2" to "") }
        assertSame(held, manager.prepare().get())

        response = { null }
        assertNull(manager.prepare().get())
        assertNull(manager.pair)
    }

    @Test
    fun `key text`() {
        val encoded = KEYS.public.encoded
        val base64 = Base64.getMimeEncoder(76, "\n".toByteArray()).encodeToString(encoded)
        assertEquals(KEYS.public, CryptManager.getPlayerPublicKey("-----BEGIN RSA PUBLIC KEY-----\n$base64\n-----END RSA PUBLIC KEY-----\n"))
        assertEquals(KEYS.public, CryptManager.getPlayerPublicKey(base64))
        assertEquals(KEYS.private, CryptManager.getPlayerPrivateKey("-----BEGIN RSA PRIVATE KEY-----\n" + Base64.getEncoder().encodeToString(KEYS.private.encoded) + "\n-----END RSA PRIVATE KEY-----"))
        assertFailsWith<IllegalArgumentException> { CryptManager.getPlayerPublicKey("-----BEGIN RSA PUBLIC KEY-----\n$base64") }
    }

    @Test
    fun `pair equality`() {
        val refresh = Instant.ofEpochMilli(5L)
        assertEquals(pair(refresh), pair(refresh))
        assertFalse(pair(refresh) == pair(refresh.plusMillis(1L)))
    }

    companion object {
        val KEYS: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        private val DIRECT = Executor { it.run() }

        private fun response(refreshAfter: Instant) = mapOf<String, Any>(
            "keyPair" to mapOf("privateKey" to "-----BEGIN RSA PRIVATE KEY-----\n" + Base64.getEncoder().encodeToString(KEYS.private.encoded) + "\n-----END RSA PRIVATE KEY-----\n", "publicKey" to "-----BEGIN RSA PUBLIC KEY-----\n" + Base64.getEncoder().encodeToString(KEYS.public.encoded) + "\n-----END RSA PUBLIC KEY-----\n"),
            "publicKeySignatureV2" to Base64.getEncoder().encodeToString(byteArrayOf(1, 2, 3)),
            "expiresAt" to refreshAfter.plus(Duration.ofDays(1)).toString(),
            "refreshedAfter" to refreshAfter.toString(),
        )

        private val TEMPLATES = mapOf(
            "chat.type.text" to "<%s> %s",
            "chat.type.text.narrate" to "%s says %s",
            "chat.type.team.text" to "%s <%s> %s",
            "commands.message.display.outgoing" to "You whisper to %s: %s",
            "chat.validation_error" to "Chat validation error",
            "chat.filtered" to "chat.filtered",
        )

        val TRANSLATOR = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? {
                val template = TEMPLATES[key?.path] ?: return null
                return PlaceholderUtil.format(template, parent, restricted, *data)
            }
        }
    }
}
