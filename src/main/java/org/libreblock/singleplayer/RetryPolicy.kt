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

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class RetryPolicy(
    private val maxRestarts: Int = 2,
    private val window: Duration = 10.minutes,
    private val delays: List<Duration> = listOf(1.seconds, 5.seconds),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val restarts = ArrayDeque<Long>()

    init {
        require(maxRestarts > 0) { "Max restarts must be positive" }
        require(delays.isNotEmpty()) { "Delays must not be empty" }
        require(window > Duration.ZERO) { "Window must be positive" }
    }

    @Synchronized
    fun nextDelay(): Duration? {
        prune()
        if (restarts.size >= maxRestarts) return null
        return delays.getOrElse(restarts.size) { delays.last() }
    }

    @Synchronized
    fun canRetry(): Boolean = nextDelay() != null

    @Synchronized
    fun record() {
        prune()
        restarts.addLast(clock())
    }

    @Synchronized
    fun reset() {
        restarts.clear()
    }

    private fun prune() {
        val cutoff = clock() - window.inWholeMilliseconds
        while (restarts.isNotEmpty() && restarts.first() <= cutoff) restarts.removeFirst()
    }
}
