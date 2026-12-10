/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.protocol.encryption

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.NamedParameterSpec
import java.util.*
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

class LoginKeyExchange private constructor(
    val clientKey: PublicKey,
    private val salt: Long,
    private val protocolId: Int,
    private val authenticationRequested: Boolean,
    private val serverName: String,
    private val serverKey: PublicKey,
    private val clientName: String,
    private val streamAToB: SecretKey,
    private val streamBToA: SecretKey,
    private val authSignature: SecretKey,
    private val integritySignature: SecretKey,
) {

    fun integrityDigest(): ByteArray {
        val mac = Mac.getInstance(HMAC)
        mac.init(integritySignature)
        mac.update(ByteBuffer.allocate(4).putInt(protocolId).array())
        mac.update('+'.code.toByte())
        mac.update(ByteBuffer.allocate(8).putLong(salt).array())
        mac.update('+'.code.toByte())
        mac.update((if (authenticationRequested) 1 else 2).toByte())
        mac.update('+'.code.toByte())
        mac.update(serverName.toByteArray(StandardCharsets.UTF_8))
        mac.update('+'.code.toByte())
        mac.update(serverKey.encoded)
        mac.update('+'.code.toByte())
        mac.update(clientName.toByteArray(StandardCharsets.UTF_8))
        mac.update('+'.code.toByte())
        mac.update(clientKey.encoded)
        return mac.doFinal()
    }

    fun authenticationDigest(): String {
        val mac = Mac.getInstance(HMAC)
        mac.init(authSignature)
        mac.update(serverKey.encoded)
        mac.update('+'.code.toByte())
        mac.update(clientKey.encoded)
        return Base32.encode(Arrays.copyOf(mac.doFinal(), 25))
    }

    /** (server -> client, client -> server) initialisation vectors */
    fun ivs(): Pair<ByteArray, ByteArray> = ivs(integrityDigest())

    fun encryptKey(): SecretKey = streamBToA
    fun decryptKey(): SecretKey = streamAToB

    companion object {
        private const val HMAC = "HmacSHA256"
        private val SALT = ByteBuffer.allocate(24)
            .putLong(3195254534265565831L)
            .putLong(8302438179253405948L)
            .putLong(6794457759077931664L)
            .array()

        private const val GENERATOR_MULTIPLIER = 0x5DEECE66DL
        private const val GENERATOR_INCREMENT = 11L
        private const val GENERATOR_MASK = (1L shl 48) - 1

        fun ivs(digest: ByteArray): Pair<ByteArray, ByteArray> {
            var hash = 1
            for (byte in digest) hash = 31 * hash + byte
            var state = (hash.toLong() xor GENERATOR_MULTIPLIER) and GENERATOR_MASK
            val words = ByteArray(32)
            for (index in 0 until 8) {
                state = nextGeneratorState(state)
                val word = generatorWord(state)
                val offset = index * 4
                words[offset] = word.toByte()
                words[offset + 1] = (word ushr 8).toByte()
                words[offset + 2] = (word ushr 16).toByte()
                words[offset + 3] = (word ushr 24).toByte()
            }
            return words.copyOfRange(0, 16) to words.copyOfRange(16, 32)
        }

        fun generatorState(hash: Int): Long = (hash.toLong() xor GENERATOR_MULTIPLIER) and GENERATOR_MASK

        fun nextGeneratorState(state: Long): Long = (state * GENERATOR_MULTIPLIER + GENERATOR_INCREMENT) and GENERATOR_MASK

        fun generatorWord(state: Long): Int = (state ushr 16).toInt()

        fun create(clientName: String, protocolId: Int, salt: Long, serverName: String, serverKey: PublicKey, authenticationRequested: Boolean): LoginKeyExchange {
            val generator = KeyPairGenerator.getInstance("XDH")
            generator.initialize(NamedParameterSpec.X25519, SecureRandom())
            val keyPair = generator.generateKeyPair()
            return create(keyPair.private, keyPair.public, clientName, protocolId, salt, serverName, serverKey, authenticationRequested)
        }

        /** Derives the session keys of a fixed exchange, for a client key pair that was not generated here. */
        fun create(clientPrivate: PrivateKey, clientKey: PublicKey, clientName: String, protocolId: Int, salt: Long, serverName: String, serverKey: PublicKey, authenticationRequested: Boolean): LoginKeyExchange {
            val agreement = KeyAgreement.getInstance("XDH")
            agreement.init(clientPrivate, NamedParameterSpec.X25519)
            agreement.doPhase(serverKey, true)
            val sharedSecret = agreement.generateSecret()

            val hkdfSalt = ByteBuffer.allocate(32).putLong(salt).put(SALT).array()
            val connectionParams = "a=$serverName;b=$clientName;protocol=$protocolId"
            val authParams = "a=$serverName;b=$clientName"

            return LoginKeyExchange(
                clientKey = clientKey,
                salt = salt,
                protocolId = protocolId,
                authenticationRequested = authenticationRequested,
                serverName = serverName,
                serverKey = serverKey,
                clientName = clientName,
                streamAToB = hkdf(sharedSecret, hkdfSalt, "a_to_b;$connectionParams", 16),
                streamBToA = hkdf(sharedSecret, hkdfSalt, "b_to_a;$connectionParams", 16),
                authSignature = hkdf(sharedSecret, hkdfSalt, "authenticate;$authParams", 32),
                integritySignature = hkdf(sharedSecret, hkdfSalt, "verify;$authParams", 32),
            )
        }

        private fun hkdf(sharedSecret: ByteArray, salt: ByteArray, info: String, length: Int): SecretKey {
            val extract = Mac.getInstance(HMAC)
            extract.init(SecretKeySpec(salt, HMAC))
            val prk = extract.doFinal(sharedSecret)

            val expand = Mac.getInstance(HMAC)
            expand.init(SecretKeySpec(prk, HMAC))
            val output = ByteArray(length)
            var previous = ByteArray(0)
            var offset = 0
            var counter = 1
            while (offset < length) {
                expand.update(previous)
                expand.update(info.toByteArray(StandardCharsets.UTF_8))
                expand.update(counter.toByte())
                previous = expand.doFinal()
                val copy = minOf(previous.size, length - offset)
                System.arraycopy(previous, 0, output, offset, copy)
                offset += copy
                counter++
            }
            return SecretKeySpec(output, "AES")
        }
    }
}

object Base32 {
    private val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUV".toCharArray()

    fun encode(data: ByteArray): String {
        val builder = StringBuilder((data.size * 8 + 4) / 5)
        var buffer = 0
        var bits = 0
        for (byte in data) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                builder.append(ALPHABET[(buffer shr (bits - 5)) and 0x1F])
                bits -= 5
            }
            buffer = buffer and ((1 shl bits) - 1)
        }
        if (bits > 0) {
            builder.append(ALPHABET[(buffer shl (5 - bits)) and 0x1F])
        }
        return builder.toString()
    }
}
