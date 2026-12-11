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

package org.libreblock.data.chat.signature.lastSeen

import org.libreblock.data.chat.signature.Acknowledgement
import org.libreblock.data.chat.signature.ChatSignatureProperties.ACK_THRESHOLD
import org.libreblock.data.chat.signature.ChatSignatureProperties.LAST_SEEN
import org.libreblock.data.chat.signature.LastSeenMessageList
import org.libreblock.data.chat.signature.MessageSignature
import java.util.*

/** Last-seen window (spec protocol/secure-chat statement 18). [ack] sends minecraft:chat_ack. */
class LastSeenTracker(private val ack: (Int) -> Unit) {
    private val slots = arrayOfNulls<Entry>(LAST_SEEN)
    private var position = 0
    private var last: MessageSignature? = null
    var offset = 0
        private set

    @Synchronized
    fun track(signature: MessageSignature, shown: Boolean) {
        if (signature == last) return
        last = signature
        slots[position] = if (shown) Entry(signature) else null
        position = (position + 1) % LAST_SEEN
        if (++offset > ACK_THRESHOLD) ack(takeOffset())
    }

    @Synchronized
    fun takeOffset(): Int {
        val offset = this.offset
        this.offset = 0
        return offset
    }

    @Synchronized
    fun generate(): Acknowledgement {
        val offset = takeOffset()
        val bits = BitSet(LAST_SEEN)
        val list = mutableListOf<MessageSignature>()
        for (i in 0 until LAST_SEEN) {
            val entry = slots[(position + i) % LAST_SEEN] ?: continue
            bits.set(i)
            list += entry.signature
            entry.acknowledged = true
        }
        return Acknowledgement(offset, LastSeenMessageList(list), bits)
    }

    @Synchronized
    fun ignore(signature: MessageSignature) {
        val index = slots.indexOfFirst { it != null && !it.acknowledged && it.signature == signature }
        if (index >= 0) slots[index] = null
    }

    private class Entry(val signature: MessageSignature, var acknowledged: Boolean = false)
}
