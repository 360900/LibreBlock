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

package org.libreblock.util.logging

import de.bixilon.kutil.uuid.UUIDUtil.trim
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet

/** What no log line shows, whoever logs it: sign-in codes, tokens and the ids of online accounts, which also come in error texts and packets. */
object LogSecrets {
    const val HIDDEN = "<hidden>"

    /** A shorter text could be an ordinary word. */
    private const val MIN_LENGTH = 8
    private val secrets = CopyOnWriteArraySet<String>()

    fun add(vararg secrets: String) {
        for (secret in secrets) if (secret.length >= MIN_LENGTH) this.secrets += secret
    }

    fun add(uuid: UUID) = add(uuid.toString(), uuid.trim())

    fun hide(text: String): String {
        var hidden = text
        for (secret in secrets) hidden = hidden.replace(secret, HIDDEN, ignoreCase = true)
        return hidden
    }
}
