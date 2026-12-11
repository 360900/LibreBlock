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

/** Disconnects with the translation key [reason] and its [arguments] (spec protocol/secure-chat statements 22 and 23, Edge cases). */
class ChatDisconnectException(val reason: String, vararg val arguments: Any?, cause: Throwable? = null) : Exception(reason, cause) {

    companion object {
        const val BAD_CHAT_INDEX = "multiplayer.disconnect.bad_chat_index"
        const val INVALID_PACKET = "multiplayer.disconnect.invalid_packet"
        const val GENERIC_REASON = "disconnect.genericReason"
    }
}
