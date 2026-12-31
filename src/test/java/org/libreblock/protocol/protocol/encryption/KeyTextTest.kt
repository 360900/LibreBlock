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
import java.security.KeyPairGenerator
import java.security.spec.InvalidKeySpecException
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class KeyTextTest {
    /*
     * The keys were made for this test and belong to nobody:
     * openssl genpkey -quiet -algorithm RSA -pkeyopt rsa_keygen_bits:1024 -outform DER -out key.der
     * openssl pkey -inform DER -in key.der -pubout -outform DER -out public.der
     * base64 -w 128 key.der
     * base64 -w 128 public.der
     */
    private val privateData = "MIICdgIBADANBgkqhkiG9w0BAQEFAASCAmAwggJcAgEAAoGBAL8gdS1xhNHCuaQLwBmBZ5zt//5MFYfjWsyVUNtf07SGKo0Sbd7U9We40jmbWSdUez+URGHfqpBmL6El" +
        "Lo+vjzhwvjC3y7GdMmZElHQvkF2a+So6D110sumVxwgrCidoockPL3NDISqdQTvblzPlQZSbZVtj3wl2gnUriCKXTd31AgMBAAECgYBLRGwA/nCQ7r+O4/W91aFJQs0K" +
        "h0n/XsC2SqMyEVXdBO0i6zwLghA2zak0eIIuo+15h1k6tguEnElri6n/eeLLaA4bf7SDvxcgtnXlFkxCeieodJcuBvQzIfQLkhzxOGgDTEDe5fcERllc9vcfH8/CXw+4" +
        "Cirv1/wuLuHMYhUIbQJBAOJouH/RBVrl4hYudQYEgKZ43gzfeEBGrAIUHCQBtipBvoUMXhAnuTcaQzS0Fjf42mW47ud/AdznUKsFMoPAw68CQQDYGz/XP69ZA8MkL4u5" +
        "Cpc67MQTPhfeq66F+B8tpIPMdnseKrWDD7f9M+H70qjNPox0etj2HIpiEbZ/22SbMI2bAkEAnz1kNpG+oHX7E/rM19Sm3283TfqGyz5pkHSwbiq+Au6Gn3FZXydxP247" +
        "QoA++FMQ2Ga/sRZFKyeONxrKspwLhQJAZUWfzUdS7OwObs65M6X66Oo7mKjolrjtuGpmcgU+nnqHh8OL/DdJiabeqBw4brZ5K7zGH8+QKhUS6SfvJarDMQJAfSAlLir2" +
        "Ududdx+90KENNKDpc1G25g0MVM7drhJFQGqu5m00qz+z7Q4MKzpMd9+y3PPwzb3rUA0DLMqbEWMrdA=="
    private val publicData = "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQC/IHUtcYTRwrmkC8AZgWec7f/+TBWH41rMlVDbX9O0hiqNEm3e1PVnuNI5m1knVHs/lERh36qQZi+hJS6Pr484cL4w" +
        "t8uxnTJmRJR0L5BdmvkqOg9ddLLplccIKwonaKHJDy9zQyEqnUE725cz5UGUm2VbY98JdoJ1K4gil03d9QIDAQAB"

    private val expectedPrivate = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateData)))
    private val expectedPublic = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicData)))

    private val privateBegin = "-----BEGIN RSA PRIVATE KEY-----"
    private val privateEnd = "-----END RSA PRIVATE KEY-----"
    private val publicBegin = "-----BEGIN RSA PUBLIC KEY-----"
    private val publicEnd = "-----END RSA PUBLIC KEY-----"

    private fun privateText(data: String = privateData, eol: String = "\n") = "$privateBegin$eol$data$eol$privateEnd$eol"
    private fun publicText(data: String = publicData, eol: String = "\n") = "$publicBegin$eol$data$eol$publicEnd$eol"

    private fun assertPrivate(text: String) = assertEquals(expectedPrivate, KeyText.privateKey(text))
    private fun assertPublic(text: String) = assertEquals(expectedPublic, KeyText.publicKey(text))

    @Test
    fun `all line lengths and line ends`() {
        for (eol in listOf("\n", "\r\n")) {
            for (length in listOf(1, 64, 76, 4096)) {
                assertPrivate(privateText(privateData.chunked(length).joinToString(eol), eol))
                assertPublic(publicText(publicData.chunked(length).joinToString(eol), eol))
            }
        }
    }

    @Test
    fun `everything on one line`() {
        assertPrivate(privateBegin + privateData + privateEnd)
        assertPublic(publicBegin + publicData + publicEnd)
    }

    @Test
    fun `text around`() {
        assertPrivate("Some key:\n${privateText()}That was it.")
        assertPublic("Some key: ${publicText()}That was it.")
    }

    @Test
    fun `other characters in the data`() {
        // the last three are a no-break space, a letter and a digit outside of ASCII
        val other = " \t\u000B\u000C-_.:\u00A0\u00E9\u0661"
        assertPrivate(privateText(privateData.chunked(50).joinToString(other, other, other)))
        assertPublic(publicText(publicData.chunked(50).joinToString(other, other, other)))
    }

    @Test
    fun `line end between the pads`() {
        assertPrivate(privateText(privateData.removeSuffix("=") + "\n="))
    }

    @Test
    fun `bare base64`() {
        assertPrivate(privateData)
        assertPublic(publicData)
        assertPrivate(privateData.chunked(76).joinToString("\r\n", postfix = "\r\n"))
        assertPublic(publicData.chunked(64).joinToString("\n", postfix = "\n"))
    }

    @Test
    fun `another label in front`() {
        assertPrivate(publicText() + privateText())
        assertPublic(privateText() + publicText())
    }

    private fun standard(text: String) = text.replace("RSA ", "")

    @Test
    fun `standard labels`() {
        for (eol in listOf("\n", "\r\n", "")) {
            assertPrivate(standard(privateText(privateData.chunked(64).joinToString(eol), eol)))
            assertPublic(standard(publicText(publicData.chunked(64).joinToString(eol), eol)))
        }
        assertPrivate(standard(publicText() + privateText()))
        assertPublic(standard(privateText() + publicText()))
    }

    @Test
    fun `end with the other kind of label`() {
        assertFailsWith<IllegalArgumentException> { KeyText.privateKey("$privateBegin\n$privateData\n${standard(privateEnd)}") }
        assertFailsWith<IllegalArgumentException> { KeyText.publicKey("${standard(publicBegin)}\n$publicData\n$publicEnd") }
        assertFailsWith<IllegalArgumentException> { KeyText.publicKey("${standard(publicBegin)}\n$publicData\n") }
    }

    @Test
    fun `more pads than needed`() {
        // the data of the private key ends with two already
        for (pads in listOf("=", "==", "\n=")) {
            assertPrivate(privateData + pads)
            assertPrivate(privateText(privateData + pads))
            assertPrivate(standard(privateText(privateData + pads)))
        }
        // two pads and one
        for (bits in listOf(1032, 1040)) {
            val key = KeyPairGenerator.getInstance("RSA").apply { initialize(bits) }.generateKeyPair().public
            val data = Base64.getEncoder().encodeToString(key.encoded)
            assertEquals(if (bits == 1032) 2 else 1, data.count { it == '=' })
            assertEquals(key, KeyText.publicKey(publicText("$data=")))
        }
    }

    @Test
    fun `missing end`() {
        assertFailsWith<IllegalArgumentException> { KeyText.privateKey("$privateBegin\n$privateData\n") }
        assertFailsWith<IllegalArgumentException> { KeyText.publicKey("$publicBegin\n$publicData\n") }
    }

    @Test
    fun `end of another label`() {
        assertFailsWith<IllegalArgumentException> { KeyText.privateKey("$privateBegin\n$privateData\n$publicEnd\n") }
        assertFailsWith<IllegalArgumentException> { KeyText.publicKey("$publicBegin\n$publicData\n$privateEnd\n") }
    }

    @Test
    fun `end in front`() {
        assertPrivate("$privateEnd\n${privateText()}")
        assertPublic("$publicEnd\n${publicText()}")
        assertFailsWith<IllegalArgumentException> { KeyText.privateKey("$privateEnd\n$privateBegin\n$privateData\n") }
        assertFailsWith<IllegalArgumentException> { KeyText.publicKey("$publicEnd\n$publicBegin\n$publicData\n") }
    }

    @Test
    fun `broken base64`() {
        // one character is left over, data after the pads
        for (data in listOf("AAAAA", "AA==AAAA")) {
            assertFailsWith<IllegalArgumentException> { KeyText.privateKey(privateText(data)) }
            assertFailsWith<IllegalArgumentException> { KeyText.publicKey(publicText(data)) }
            assertFailsWith<IllegalArgumentException> { KeyText.privateKey(data) }
            assertFailsWith<IllegalArgumentException> { KeyText.publicKey(data) }
        }
    }

    @Test
    fun `broken key bytes`() {
        // cut off, the other kind of key, nothing
        for (data in listOf(privateData.take(400), publicData, "")) {
            assertFailsWith<InvalidKeySpecException> { KeyText.privateKey(privateText(data)) }
        }
        for (data in listOf(publicData.take(100), privateData, "")) {
            assertFailsWith<InvalidKeySpecException> { KeyText.publicKey(publicText(data)) }
        }
    }

    @Test
    fun `round trip`() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val encoder = Base64.getMimeEncoder(76, "\n".toByteArray())
        assertEquals(pair.private, KeyText.privateKey(privateText(encoder.encodeToString(pair.private.encoded))))
        assertEquals(pair.public, KeyText.publicKey(publicText(encoder.encodeToString(pair.public.encoded))))
    }
}
