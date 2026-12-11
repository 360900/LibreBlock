/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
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

data class LastSeenMessageList(
    val entries: List<MessageSignature>,
) {

    /** Spec protocol/secure-chat statement 19: never 0, an empty list gives 1. */
    fun checksum(): Byte {
        var checksum = 1
        for (entry in entries) checksum = 31 * checksum + entry.hash()
        return if (checksum.toByte().toInt() == 0) 1 else checksum.toByte()
    }

    companion object {
        val EMPTY = LastSeenMessageList(emptyList())
    }
}
