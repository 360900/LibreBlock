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

import org.junit.jupiter.api.Test
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.interfaces.XECPublicKey
import java.security.spec.InvalidKeySpecException
import java.security.spec.NamedParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class ProtocolCryptoTest {
    private val secret = SecretKeySpec(hex("00f1e2d3c4b5a69788796a5b4c3d2e1f"), "AES")

    private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun base64(text: String): ByteArray = Base64.getMimeDecoder().decode(text)

    private fun publicKey(text: String): PublicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(base64(text)))
    private fun privateKey(text: String): PrivateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(base64(text)))


    // session secret

    @Test
    fun `session secret is an aes key of 128 bits`() {
        val key = ProtocolCrypto.createSessionSecret()
        assertEquals("AES", key.algorithm)
        assertEquals(16, key.encoded.size)
    }

    @Test
    fun `session secrets are different`() {
        assertFalse(ProtocolCrypto.createSessionSecret().encoded.contentEquals(ProtocolCrypto.createSessionSecret().encoded))
    }


    // rsa

    @Test
    fun `rsa keys of both lengths`() {
        for ((text, bits) in listOf(PUBLIC_1024 to 1024, PUBLIC_2048 to 2048)) {
            val key = ProtocolCrypto.decodeRsaKey(base64(text))
            assertEquals(bits, (key as RSAPublicKey).modulus.bitLength())
            assertContentEquals(base64(text), key.encoded)
        }
    }

    @Test
    fun `no rsa key`() {
        assertFailsWith<InvalidKeySpecException> { ProtocolCrypto.decodeRsaKey(hex(X25519)) }
        assertFailsWith<InvalidKeySpecException> { ProtocolCrypto.decodeRsaKey(base64(PUBLIC_1024).copyOf(100)) }
        assertFailsWith<InvalidKeySpecException> { ProtocolCrypto.decodeRsaKey(ByteArray(0)) }
    }

    private fun decrypt(key: String, data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.DECRYPT_MODE, privateKey(key))
        return cipher.doFinal(data)
    }

    private fun assertExchange(public: String, private: String, encrypted: String, length: Int) {
        // the padding is random, so the ciphertext can not be compared: first the test's own decryption is checked, then the class with it
        assertContentEquals(secret.encoded, decrypt(private, base64(encrypted)))

        val key = ProtocolCrypto.decodeRsaKey(base64(public))
        for (data in listOf(secret.encoded, hex("01020304"))) {
            val actual = ProtocolCrypto.encryptRsa(key, data)
            assertEquals(length, actual.size)
            assertContentEquals(data, decrypt(private, actual))
        }
    }

    @Test
    fun `rsa exchange with 1024 bits`() = assertExchange(PUBLIC_1024, PRIVATE_1024, SECRET_1024, 128)

    @Test
    fun `rsa exchange with 2048 bits`() = assertExchange(PUBLIC_2048, PRIVATE_2048, SECRET_2048, 256)


    // x25519

    @Test
    fun `x25519 key`() {
        val key = ProtocolCrypto.decodeXdhKey(hex(X25519))
        assertEquals("X25519", ((key as XECPublicKey).params as NamedParameterSpec).name)
        assertContentEquals(hex(X25519), key.encoded)
    }

    @Test
    fun `x448 key`() {
        val key = ProtocolCrypto.decodeXdhKey(hex(X448))
        assertEquals("X448", ((key as XECPublicKey).params as NamedParameterSpec).name)
        assertContentEquals(hex(X448), key.encoded)
    }

    @Test
    fun `no xdh key`() {
        assertFailsWith<InvalidKeySpecException> { ProtocolCrypto.decodeXdhKey(base64(PUBLIC_1024)) }
        assertFailsWith<InvalidKeySpecException> { ProtocolCrypto.decodeXdhKey(hex(X25519).copyOf(43)) }
        assertFailsWith<InvalidKeySpecException> { ProtocolCrypto.decodeXdhKey(ByteArray(0)) }
    }


    // login hash

    /** python3: hashlib.sha1(id + secret + key), int.from_bytes(signed=True) as hex; the ids were searched for the kind of result */
    @Test
    fun `login hash with secret and key`() {
        val key = publicKey(PUBLIC_1024)
        assertEquals("43fa02e8d3850cff03bb07a0dcb8254ecefcabda", ProtocolCrypto.loginHash("server0", secret, key))
        assertEquals("-7b783ab2d809c73c4728f341c7a6ec1e9f7d4571", ProtocolCrypto.loginHash("server1", secret, key))
        assertEquals("-16097fd33cc36d08b07202217305a52ad77fef19", ProtocolCrypto.loginHash("", secret, key))
        // digests 00078e.. and fffa63..
        assertEquals("78eed7c1eb58c50e9acc35a8da2fd23e47401", ProtocolCrypto.loginHash("server5198", secret, key))
        assertEquals("-59c4913ae44ca4cb12feaf6b2a6660d913c0e", ProtocolCrypto.loginHash("server2865", secret, key))
    }


    // stream cipher

    private fun assertStream(create: () -> Cipher, input: ByteArray, expected: ByteArray) {
        // one piece, byte by byte, uneven pieces
        for (sizes in listOf(listOf(18), List(18) { 1 }, listOf(3, 1, 7, 5, 2))) {
            val cipher = create()
            var offset = 0
            for (size in sizes) {
                // nothing may be held back: the other side waits for it
                assertContentEquals(expected.copyOfRange(offset, offset + size), cipher.update(input, offset, size))
                offset += size
            }
            assertEquals(input.size, offset)
        }
    }

    /** NIST SP 800-38A, CFB8-AES128 */
    @Test
    fun `stream cipher with key and iv`() {
        val key = SecretKeySpec(hex(NIST_KEY), "AES")
        val iv = hex("000102030405060708090a0b0c0d0e0f")
        val encrypted = hex("3b79424c9c0dd436bace9e0ed4586a4f32b9")
        assertStream({ ProtocolCrypto.createStreamCipher(Cipher.ENCRYPT_MODE, key, iv) }, hex(NIST_PLAIN), encrypted)
        assertStream({ ProtocolCrypto.createStreamCipher(Cipher.DECRYPT_MODE, key, iv) }, encrypted, hex(NIST_PLAIN))
    }

    /** openssl enc -aes-128-cfb8 with the same value for -K and -iv */
    @Test
    fun `stream cipher with the key as iv`() {
        val key = SecretKeySpec(hex(NIST_KEY), "AES")
        val encrypted = hex("14118e0710eb1b4ca30ae2de24747efb6173")
        assertStream({ ProtocolCrypto.createStreamCipher(Cipher.ENCRYPT_MODE, key) }, hex(NIST_PLAIN), encrypted)
        assertStream({ ProtocolCrypto.createStreamCipher(Cipher.DECRYPT_MODE, key) }, encrypted, hex(NIST_PLAIN))
    }


    // chat signature

    @Test
    fun `chat signature signs`() {
        val signature = ProtocolCrypto.createChatSignature()
        signature.initSign(privateKey(PRIVATE_1024))
        signature.update(MESSAGE.toByteArray())
        val signed = signature.sign()
        // this padding is not random
        assertContentEquals(base64(MESSAGE_SIGNATURE), signed)

        val plain = Signature.getInstance("SHA256withRSA")
        plain.initVerify(publicKey(PUBLIC_1024))
        plain.update(MESSAGE.toByteArray())
        assertTrue(plain.verify(signed))
    }

    @Test
    fun `chat signature verifies`() {
        val plain = Signature.getInstance("SHA256withRSA")
        plain.initSign(privateKey(PRIVATE_2048))
        plain.update(MESSAGE.toByteArray())
        val signed = plain.sign()

        val signature = ProtocolCrypto.createChatSignature()
        signature.initVerify(publicKey(PUBLIC_2048))
        signature.update(MESSAGE.toByteArray())
        assertTrue(signature.verify(signed))
        signature.update("another message".toByteArray())
        assertFalse(signature.verify(signed))
    }

    @Test
    fun `chat signature is a new one at each call`() {
        assertNotSame(ProtocolCrypto.createChatSignature(), ProtocolCrypto.createChatSignature())
    }


    private companion object {
        const val NIST_KEY = "2b7e151628aed2a6abf7158809cf4f3c"
        const val NIST_PLAIN = "6bc1bee22e409f96e93d7e117393172aae2d"

        const val X25519 = "302A300506032B656E032100DE9EDB7D7B7DC1B4D35B61C2ECE435373F8343C85B78674DADFC7E146F882B4F"

        /** openssl genpkey -algorithm X448, then openssl pkey -pubout -outform DER */
        const val X448 = "3042300506032b656f033900cf9b38391bf04c0fa9b5e6ee2d0dbb10904f7c1f33d8e3ce00cd8dba890279bd855af5c912ba221d671871f0563b248d66feb43518aeb4fa"

        // The RSA keys belong to nobody, they were made for this test: openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:1024 (2048) -outform DER, which is PKCS#8.
        // The public keys are X.509: openssl pkey -pubout -outform DER.
        const val PRIVATE_1024 = """
            MIICdgIBADANBgkqhkiG9w0BAQEFAASCAmAwggJcAgEAAoGBANFH+ZV07yiZMLhkRNJGqB6muUnzzdvVFA4VFW+SpeVdDuR/wrfwfdWNDNyCVorV3FfmmRm4NcVsTTORGRdUwyJHZwzz
            Yg7gOGRdHSirNsYoSrdi6Uk7b6B9GYQH7cfQjBFwILL9GA+3qVuNrLIgS0gV1d9R1yaS0P/JwQNNUG1xAgMBAAECgYEAluxO4ydm6WJALlmw/+uQhjo52UkHJget5NHzmXiqRpQrj0FL
            jRbTyFNl+QfNnWXI92MG+fNMY8lMi2mSLK8l4J15KUlO4csKBPP1OgLVelmTWEcg8JvhIclsefiG5Gow66NZc/fsjIzvFhJ+V6znaAIUabHOngphPVMZhBhQ0ZkCQQD8oyuFtrO2sOMr
            JkJIegP+D/9KPoVTyt/Lr3EBJMYpRqzjtpoaLOe+VLhlAIFoiGBO0UFQAg4NxCDIGSZpSxkLAkEA1BES9JMa+cyTzok/BdhdrlpirH2dINgrRG4/lsaYrG5ohdf17lK65aB/OjLTIjav
            nCNJjNT0rZII5Y+DnW/48wJAYvpadsyZpB2xIpqepV6IaeVCk4fjHG0DOP3HPDd4G3vBCIXl4hNtx7fRdmC4Uof7k2WQPRRRBTutzDduQRpW+QJAR5o8PDgvM4jPnzzX+rFDcEs0ZelD
            1IMomMJg1hfYFOByij6Q2xcz47R9QLlIcJTmVmHTw6ljs/dK6be7SL014QJAewAkNbWyCS9WlOeJtAyvXCAfYw/jVmYN+i3YneBYt003yy0Zf2ogCaFWFp5ob55y6f2ynWk0GVWRiEGx
            XeZZJg=="""
        const val PUBLIC_1024 = """
            MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDRR/mVdO8omTC4ZETSRqgeprlJ883b1RQOFRVvkqXlXQ7kf8K38H3VjQzcglaK1dxX5pkZuDXFbE0zkRkXVMMiR2cM82IO4DhkXR0o
            qzbGKEq3YulJO2+gfRmEB+3H0IwRcCCy/RgPt6lbjayyIEtIFdXfUdcmktD/ycEDTVBtcQIDAQAB"""
        const val PRIVATE_2048 = """
            MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQC6b/gklflCtzvVNtOI0Be6clqttrJP3T38OGYe3yqdCKKJwg3xPdD9d83PITfSIlF/Ps+/590E8954jYWtAmdNpkxR
            MpZB7yg90eZLdx/K7AAzd9fhT7QT2mRbgNnF1tr7oDHiuqzGV5neCv0rrzxs3jTRGmOelbMw5OXRJpuu4P1V72Q6CuG+JfdnopbvXiHoVrq3V5XDFi+MuQ9QY7D3hDYIFNE97A0r57st
            a2H6e7FLi4P10Ajeliu/wXbNDs8JJ+xy3d3/DtK0EiXTT/Wqlq22fUGFkVWffN5f4FgHo3DFS6e2OjTQwGwGWnl7Bbu6w9kwL3TZNKa4b2Ku/Xk7AgMBAAECggEAA47zgLzcnpGBV9QT
            9lsHYY0/4fEIPsAvapXV3pVVzmvY8009LoaV5lDokQzYUaUsFIQz2fpVNNNfevVIEELzOPe6DbEsBkCU2dNKuFkYsXfMRb6R2be4L97RkhCmgGKOIqxFclvPpaLY1m9xN/P4s0v3pDmD
            GOLBVYC2DQOiz9GA4yUxG3lzasCtsovsSj2AMd4hpuAj7Fc1dMPlYFy9s0VZQiRV0nTf5hBtDAOSbj7oraPO/VqaYBRO2ZzMyAOHhLtS5a0Op6tKCNexzSQ1R2Nplg8jG6kT/yp9BvUm
            yBHzkG0Kg5i/lgcasJR9fg5bhlWGgjqMQWYuOFc5CDmDaQKBgQD9iAYYRGcOqjtKUTZrbyFLUOjMQrV1utqmUXuiEabN9chz7knK4shjaeLS7XOYsfls2zJbEaXJkprJy8h3bfESVcxu
            DyRFXsMG88/unW0SsGc5O5c6UA0/Es/cK2R/ngNls9o6qbPond1zvjVf2xhPv7UGK+qyasMaSKO16jOXcwKBgQC8QLNkGIOlSm0yj6mdCGyCLAXjDPE42VOI+YmrjlOD8KzgqZJRKR8M
            Bv0Ff/HRRP4u/iz65D190/DDU17VSFoOTEph44T407OXEb98nHrg9tOfF4LivDR8ArGLlmBqx8pRnV0HlmlDnsjwDbspb3ZMNgv6nHp6Q1fX8o9Z2wvVGQKBgQDRNLBK0A72Y/Re49rz
            FhW0L4SaIKXaCyEnwu8xEj3BkIIjX8sWlsJiflqEURplMt8uO0Y3Lb3PMqF1ySmXm2olBhWV7/qvH33xO7kmHlOF63iSGqE0ph/4Hw7UkB3yzLHi92EprSVe2v2E57zlZ0aNcBTxjcWy
            CjUKeExW7XY7DwKBgFUYCf7c9eTpV6LbPZg2DpZov+B6IS/JTPFFmu1pUGb7i6mh/Pmi1N3i6sxpoS0vOpaTXlGqigEupE4miV9vbQW5hoXpClpPl4ZaB2yUbxbxe4cWYZuL502HCipG
            tx6NYO6zazHa04o1ZC7ehhOcxqR8ab3GrbZGapa6lgHP+fFBAoGAUQRqKcV4IzfOUVWotuM9Zmd8No/YTUjKx7GbSVJoPEehwW44ydGqALbbspw5PoOAB+hvHZUUdVwlvxVfdYl9WEnl
            z0BnsBOB3iUU8P4Hc54IMVcO+vXraMouQheD3PxgPeZIUTGoncz0LSgQYaKL7Fw0mNsLyHmws/ID0W00mP4="""
        const val PUBLIC_2048 = """
            MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAum/4JJX5Qrc71TbTiNAXunJarbayT909/DhmHt8qnQiiicIN8T3Q/XfNzyE30iJRfz7Pv+fdBPPeeI2FrQJnTaZMUTKWQe8o
            PdHmS3cfyuwAM3fX4U+0E9pkW4DZxdba+6Ax4rqsxleZ3gr9K688bN400RpjnpWzMOTl0SabruD9Ve9kOgrhviX3Z6KW714h6Fa6t1eVwxYvjLkPUGOw94Q2CBTRPewNK+e7LWth+nux
            S4uD9dAI3pYrv8F2zQ7PCSfsct3d/w7StBIl00/1qpattn1BhZFVn3zeX+BYB6NwxUuntjo00MBsBlp5ewW7usPZMC902TSmuG9irv15OwIDAQAB"""

        // The secret above: openssl pkeyutl -encrypt -pubin -pkeyopt rsa_padding_mode:pkcs1
        const val SECRET_1024 = """
            ueZ7z10aj7RZk9I58oXmh+7JNGlnMGH3pEKK7G12LlGD8jHR2cxTifBaqJOCzTTQ/07FbmtfS0mk8YrmKk9MzzgWY5xkmcGcnGj4sub+iaW8w9YHNcgJzD4fm6mrO4wz/VjdUy4X+xpr
            NMigowZ4zbOBaQTbH7VgZXMuVXpJG3E="""
        const val SECRET_2048 = """
            V7tVRoPmMlzzknv6w7+ltyqgS5YXS/eRSJaB70U1fA0D9qj77+i1Mxq4arGhK1kVV044IKkxw9ghP6no7/ErZytyoZqN23FVs6G1iZLA7iRQyIsTubQNYexCTR52qYy3uXfR/CCc4tb2
            f453trhaEPfRDx4uIcGcwJCe/ayTL9R3l1XmzbB1qOnlLNirTqORJ9CtIl48ZqkTeVVCWar3+XF/adC8Ohre9DWWtDvCo+Si5XXzEzRdyMFoJ4/HR1qHUmgV7jXKhcQBFyPaiV96LDgX
            2KbynxDcoGxFUrrEQ6LYeY3RS0FPLK16Lgq2WXqAz1XolAyWZl1fGOFbah8gHA=="""

        const val MESSAGE = "LibreBlock signature"

        /** openssl dgst -sha256 -sign with the 1024 bit key */
        const val MESSAGE_SIGNATURE = """
            zslPKIEGXdrpwl0Pfke+T7WxQinCHIOCjO5RE40U5vjoDE7V2kjqc5JcSc2tOUZZX313nUUsb3dM+32AXFKIORj4Ib41jOe35xmj0iKuNgxtu38Wvkgv1FOOhT9j/fccd6GWVzZbrUtp
            qFhjtGj2xL6OvOsPznPQZMB+ofacYfI="""
    }
}
