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

package org.libreblock.singleplayer.process

import org.libreblock.data.language.OwnText
import org.libreblock.singleplayer.SingleplayerCancelledException
import org.libreblock.singleplayer.management.ManagementMessage
import org.libreblock.singleplayer.management.ServerManagement
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

data class ChunkFailure(val load: Boolean, val x: Int, val z: Int)

interface ServerHandle : AutoCloseable {
    val port: Int
    val pid: Long
    val isAlive: Boolean
    val state: ProcessState
    val exitCode: Int?
    val logTail: List<String>
    val logPath: Path
    val management: ServerManagement? get() = null

    /** The running server optimises or upgrades the world: killing it now can destroy the world, so [stop] and [close] leave it running. */
    val rewriting: Boolean get() = false

    fun listen(listener: (ManagementMessage.Notification) -> Unit) = Unit
    fun notices(listener: (ChunkFailure) -> Unit) = Unit
    fun upgrades(listener: (WorldUpgrade) -> Unit) = Unit
    fun optimizes(listener: (WorldOptimize) -> Unit) = Unit

    /** [listener] is called by [start] as soon as the process runs, long before the server is ready. */
    fun launched(listener: () -> Unit) = Unit

    /** Returns once the server is ready. [cancelled] is asked all the time and ends the wait with a [SingleplayerCancelledException]; the server then still runs. */
    fun start(cancelled: () -> Boolean = { false }, progress: (OwnText) -> Unit = {})
    fun console(line: String)
    fun requestStop()
    fun awaitExit(timeout: Duration = 30.seconds): Boolean
    fun stop(graceful: Duration = STOP_LIMIT, terminate: Duration = 5.seconds, force: Duration = 5.seconds)

    companion object {
        /** How long a server that was asked to stop may take to save and end before it is killed; one that is [rewriting] has no limit. */
        val STOP_LIMIT = 60.seconds
    }
}
