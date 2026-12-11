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

import org.libreblock.data.chat.signature.ChatSignatureProperties.CACHE_SIZE

/** Signature cache (spec protocol/secure-chat statements 24 and 25). */
class SignatureCache {
    private val slots = arrayOfNulls<MessageSignature>(CACHE_SIZE)

    /** Null when the slot is empty; an id outside the cache is a handling error. */
    @Synchronized
    fun unpack(packed: PackedSignature): MessageSignature? {
        packed.full?.let { return it }
        require(packed.id in 0 until CACHE_SIZE) { "Packed signature id ${packed.id} outside the cache" }
        return slots[packed.id]
    }

    @Synchronized
    fun push(lastSeen: List<MessageSignature>, signature: MessageSignature?) {
        val pending = ArrayDeque(lastSeen)
        signature?.let { pending += it }
        val pushed = pending.toSet()
        var slot = 0
        while (pending.isNotEmpty() && slot < CACHE_SIZE) {
            val previous = slots[slot]
            slots[slot++] = pending.removeLast()
            if (previous != null && previous !in pushed) pending.addFirst(previous)
        }
    }

    operator fun get(slot: Int) = slots[slot]

    /** `v = 0`: a full signature follows; otherwise slot `v - 1`. */
    data class PackedSignature(val id: Int, val full: MessageSignature?)
}
