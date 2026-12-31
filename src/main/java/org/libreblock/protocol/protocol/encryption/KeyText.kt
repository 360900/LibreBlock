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

import java.security.KeyFactory
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Lax reader for RSA keys in the textual encoding of RFC 7468, or in bare base64. */
object KeyText {
    // the account service adds RSA to the standard labels, the data is the same
    private val PUBLIC_LABELS = arrayOf("RSA PUBLIC KEY", "PUBLIC KEY")
    private val PRIVATE_LABELS = arrayOf("RSA PRIVATE KEY", "PRIVATE KEY")

    fun publicKey(text: String): PublicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes(text, PUBLIC_LABELS)))

    fun privateKey(text: String): PrivateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(bytes(text, PRIVATE_LABELS)))

    private fun bytes(text: String, labels: Array<String>): ByteArray {
        // the MIME decoder ignores surplus pads, but fails if other characters are between two of them
        return Base64.getMimeDecoder().decode(data(text, labels).filter(::isBase64))
    }

    private fun data(text: String, labels: Array<String>): String {
        for (label in labels) {
            val begin = "-----BEGIN $label-----"
            val index = text.indexOf(begin)
            if (index < 0) continue

            val start = index + begin.length
            val end = text.indexOf("-----END $label-----", start)
            require(end >= 0) { "No end of the $label!" }
            return text.substring(start, end)
        }
        return text
    }

    private fun isBase64(char: Char) = char in 'A'..'Z' || char in 'a'..'z' || char in '0'..'9' || char == '+' || char == '/' || char == '='
}
