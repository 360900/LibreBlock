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
package org.libreblock.protocol.protocol.encryption

import java.nio.charset.StandardCharsets
import java.security.*
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.*
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec

object CryptManager {
    private val MIME_ENCODER = Base64.getMimeEncoder(76, "\n".toByteArray(StandardCharsets.UTF_8))
    // little thanks to https://skmedix.github.io/ForgeJavaDocs/javadoc/forge/1.7.10-10.13.4.1614/net/minecraft/util/CryptManager.html

    fun createNewSharedKey(): SecretKey {
        val key = KeyGenerator.getInstance("AES")
        key.init(128)
        return key.generateKey()
    }

    fun getServerHash(serverId: String, publicKey: PublicKey, secretKey: SecretKey): ByteArray {
        return digestOperation(serverId.toByteArray(StandardCharsets.ISO_8859_1), secretKey.encoded, publicKey.encoded)
    }

    private fun digestOperation(vararg bytes: ByteArray?): ByteArray {
        val digest = MessageDigest.getInstance("SHA-1")
        for (b in bytes) {
            digest.update(b)
        }
        return digest.digest()
    }

    fun decodePublicKey(key: ByteArray): PublicKey {
        val keySpec = X509EncodedKeySpec(key)
        val keyFactory = KeyFactory.getInstance("RSA")
        return keyFactory.generatePublic(keySpec)
    }

    fun decodeX25519PublicKey(key: ByteArray): PublicKey {
        return KeyFactory.getInstance("XDH").generatePublic(X509EncodedKeySpec(key))
    }

    fun encryptData(key: Key, data: ByteArray): ByteArray {
        return cipherOperation(Cipher.ENCRYPT_MODE, key, data)
    }

    private fun cipherOperation(opMode: Int, key: Key, data: ByteArray): ByteArray {
        return createTheCipherInstance(opMode, key.algorithm, key).doFinal(data)
    }

    private fun createTheCipherInstance(opMode: Int, transformation: String, key: Key): Cipher {
        val cipher = Cipher.getInstance(transformation)
        cipher.init(opMode, key)
        return cipher
    }

    fun createNetCipherInstance(opMode: Int, key: Key): Cipher {
        val cipher = Cipher.getInstance("AES/CFB8/NoPadding")
        cipher.init(opMode, key, IvParameterSpec(key.encoded))
        return cipher
    }

    fun createNetCipherInstance(opMode: Int, key: Key, iv: ByteArray): Cipher {
        val cipher = Cipher.getInstance("AES/CFB8/NoPadding")
        cipher.init(opMode, key, IvParameterSpec(iv))
        return cipher
    }

    /** Spec protocol/secure-chat statement 3: after the header up to and including the footer's first character, MIME base64. */
    fun decodeKeyText(text: String, header: String, footer: String): ByteArray {
        var body = text
        val start = text.indexOf(header)
        if (start >= 0) {
            val end = text.indexOf(footer, start + header.length)
            require(end >= 0) { "Key text without footer" }
            body = text.substring(start + header.length, end + 1)
        }
        return Base64.getMimeDecoder().decode(body)
    }

    fun getPlayerPrivateKey(key: String): PrivateKey {
        return getPlayerPrivateKey(decodeKeyText(key, "-----BEGIN RSA PRIVATE KEY-----", "-----END RSA PRIVATE KEY-----"))
    }

    fun getPlayerPrivateKey(key: ByteArray): PrivateKey {
        val rsa = KeyFactory.getInstance("RSA")
        return rsa.generatePrivate(PKCS8EncodedKeySpec(key))
    }

    fun getPlayerPublicKey(key: String): PublicKey {
        return getPlayerPublicKey(decodeKeyText(key, "-----BEGIN RSA PUBLIC KEY-----", "-----END RSA PUBLIC KEY-----"))
    }

    fun getPlayerPublicKey(key: ByteArray): PublicKey {
        val rsa = KeyFactory.getInstance("RSA")
        return rsa.generatePublic(X509EncodedKeySpec(key))
    }

    fun createSignature(): Signature {
        return Signature.getInstance("SHA256withRSA")
    }

    fun PublicKey.encodeNetwork(): String {
        check(this.algorithm == "RSA") { "Can only encode RSA keys" }
        return "-----BEGIN RSA PUBLIC KEY-----\n" + MIME_ENCODER.encodeToString(this.encoded) + "\n-----END RSA PUBLIC KEY-----\n"
    }
}
