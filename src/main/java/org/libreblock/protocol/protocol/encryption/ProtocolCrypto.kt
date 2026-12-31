/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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

import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec

/** Keys, ciphers and hashes of the protocol. Stateless, so usable from any thread; the returned ciphers and signatures are not. */
object ProtocolCrypto {

    /** Fresh random secret for the session, 128 bits */
    fun createSessionSecret(): SecretKey = KeyGenerator.getInstance("AES").apply { init(128) }.generateKey()

    /** @param encoded X.509 (DER) */
    fun decodeRsaKey(encoded: ByteArray): PublicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(encoded))

    /** @param encoded X25519 or X448 key, X.509 (DER) */
    fun decodeXdhKey(encoded: ByteArray): PublicKey = KeyFactory.getInstance("XDH").generatePublic(X509EncodedKeySpec(encoded))

    /** Identifies the login at the session service: a signed hexadecimal number, so it may start with a minus and has no leading zeros */
    fun loginHash(serverId: String, secret: SecretKey, serverKey: PublicKey): String {
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update(serverId.toByteArray(Charsets.ISO_8859_1))
        digest.update(secret.encoded)
        digest.update(serverKey.encoded)
        return BigInteger(digest.digest()).toString(16)
    }

    /** For a few bytes only: the padding takes 11 bytes of the key's length */
    fun encryptRsa(key: PublicKey, data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher.doFinal(data)
    }

    /**
     * Stream cipher for one direction of a connection, to be used with [Cipher.update] only
     * @param mode [Cipher.ENCRYPT_MODE] or [Cipher.DECRYPT_MODE]
     */
    fun createStreamCipher(mode: Int, key: SecretKey, iv: ByteArray = key.encoded): Cipher {
        val cipher = Cipher.getInstance("AES/CFB8/NoPadding")
        cipher.init(mode, key, IvParameterSpec(iv))
        return cipher
    }

    /** SHA-256 with RSA, not initialized */
    fun createChatSignature(): Signature = Signature.getInstance("SHA256withRSA")
}
