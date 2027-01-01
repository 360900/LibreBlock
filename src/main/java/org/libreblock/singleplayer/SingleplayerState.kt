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

package org.libreblock.singleplayer

import org.libreblock.data.language.OwnText

enum class SingleplayerState {
    IDLE,
    PREPARING,
    BACKING_UP,
    INSTALLING,
    STARTING_SERVER,
    WAITING_SERVER,
    CONNECTING,
    RUNNING,
    STOPPING,
    STOPPED,
    CRASHED,
    FAILED,
    ;

    val isTerminal: Boolean get() = this == STOPPED || this == CRASHED || this == FAILED
}

data class SingleplayerProgress(
    val state: SingleplayerState,
    val detail: String? = null,
    val status: OwnText? = null,
)

data class SingleplayerError(
    val text: OwnText,
    val hint: OwnText? = null,
    val retryable: Boolean = false,
    val crash: CrashReport? = null,
    val kind: CrashKind? = crash?.kind,
)

data class SingleplayerEndpoint(
    val host: String,
    val port: Int,
)
