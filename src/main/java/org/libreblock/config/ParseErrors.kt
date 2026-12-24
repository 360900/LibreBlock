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

package org.libreblock.config

import com.fasterxml.jackson.core.JsonProcessingException
import org.libreblock.config.profile.storage.NewerProfileException
import java.io.IOException

/** Errors of reading the player's files, for the log: the texts of a parser quote the file, which can hold an account token. */
object ParseErrors {
    /** The kind of [error] and its position in the file. */
    fun describe(error: Throwable): String = when (error) {
        is JsonProcessingException -> error.javaClass.simpleName + (error.location?.takeIf { it.lineNr > 0 }?.let { " at line ${it.lineNr}, column ${it.columnNr}" } ?: "")
        is IOException, is NewerProfileException -> error.toString()
        else -> error.javaClass.simpleName
    }
}
