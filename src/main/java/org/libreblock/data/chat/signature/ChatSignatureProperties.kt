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

import java.time.Duration

/** Spec protocol/secure-chat, Constants and formulas. */
object ChatSignatureProperties {
    const val SIGNATURE_SIZE = 256
    const val FORMAT_VERSION = 1
    const val LAST_SEEN = 20
    const val ACK_THRESHOLD = 64
    const val CACHE_SIZE = 128
    const val MAX_SIGNED_ARGUMENTS = 8
    const val MAX_ARGUMENT_NAME = 16
    const val TOAST_TIME = 10000L

    val KEY_REFRESH: Duration = Duration.ofHours(1)
    val KEY_EXPIRY_GRACE: Duration = Duration.ofHours(8)
}
