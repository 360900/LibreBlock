/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.singleplayer.runtime

import java.nio.file.Files
import java.nio.file.Path

data class LocalPumpkin(
    val binary: Path,
    val version: String,
    val protocol: Int,
) {
    init {
        require(version.isNotBlank()) { "Local Pumpkin version must not be blank" }
        require(protocol > 0) { "Invalid local Pumpkin protocol: $protocol" }
    }

    companion object {
        const val BINARY = "LIBREBLOCK_PUMPKIN"
        const val VERSION = "LIBREBLOCK_PUMPKIN_VERSION"
        const val PROTOCOL = "LIBREBLOCK_PUMPKIN_PROTOCOL"

        fun fromEnvironment(env: (String) -> String? = System::getenv): LocalPumpkin? {
            val binary = env(BINARY)?.takeIf { it.isNotBlank() }?.let(Path::of) ?: return null
            if (!Files.isRegularFile(binary)) return null
            val version = env(VERSION)?.takeIf { it.isNotBlank() } ?: "local"
            val protocol = env(PROTOCOL)?.takeIf { it.isNotBlank() }?.toIntOrNull() ?: RuntimeCompatibility.CLIENT_PROTOCOL
            return LocalPumpkin(binary, version, protocol)
        }
    }
}
