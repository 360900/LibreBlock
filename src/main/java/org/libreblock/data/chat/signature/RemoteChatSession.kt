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

import org.libreblock.protocol.PlayerPublicKey
import org.libreblock.util.yggdrasil.YggdrasilUtil
import java.util.*

/** A player list entry's chat session (spec protocol/secure-chat statement 27). */
data class RemoteChatSession(val sessionId: UUID, val key: PlayerPublicKey)

/** The services key set's profile keys (spec protocol/secure-chat statements 26 and 28). */
interface ProfileKeySet {
    val empty: Boolean

    fun verify(payload: ByteArray, signature: ByteArray): Boolean

    fun verify(profile: UUID, key: PlayerPublicKey) = verify(key.payload(profile), key.signature)

    object Services : ProfileKeySet {
        override val empty get() = !YggdrasilUtil.ignore && !YggdrasilUtil.loaded

        override fun verify(payload: ByteArray, signature: ByteArray) = try {
            YggdrasilUtil.verify(payload, signature)
        } catch (error: Exception) {
            false
        }
    }
}
