/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol

import java.nio.ByteBuffer
import java.security.PublicKey
import java.time.Instant
import java.util.*

/** Public key record: expiry, RSA public key and key signature (spec protocol/secure-chat statement 1). */
class PlayerPublicKey(
    val expiresAt: Instant,
    val publicKey: PublicKey,
    val signature: ByteArray,
) {

    /** Key signature payload (spec protocol/secure-chat statement 28). */
    fun payload(profile: UUID): ByteArray {
        val encoded = publicKey.encoded
        return ByteBuffer.allocate(24 + encoded.size).putLong(profile.mostSignificantBits).putLong(profile.leastSignificantBits).putLong(expiresAt.toEpochMilli()).put(encoded).array()
    }

    override fun equals(other: Any?) = other is PlayerPublicKey && other.expiresAt == expiresAt && other.publicKey == publicKey && other.signature.contentEquals(signature)

    override fun hashCode() = Objects.hash(expiresAt, publicKey, signature.contentHashCode())

    override fun toString() = "PlayerPublicKey(expiresAt=$expiresAt)"
}
