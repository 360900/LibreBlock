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

package org.libreblock.gui.rendering.frame

import java.util.concurrent.locks.LockSupport

class FrameLimiter(
    private val clock: () -> Long = System::nanoTime,
    private val park: (Long) -> Unit = LockSupport::parkNanos,
) {
    var lastFrame = 0L
    var lastLimit = 0
        private set
    var averageOvershoot = 0L

    fun limit(limit: Int) {
        val target = lastFrame + 1_000_000_000L / limit
        if (limit != lastLimit) {
            averageOvershoot = 0L
            lastLimit = limit
        }
        while (true) {
            val remaining = target - clock()
            if (remaining <= 0L) break
            if (remaining > averageOvershoot + SPIN) {
                val sleep = remaining - averageOvershoot - SPIN
                if (Thread.interrupted()) continue
                val start = clock()
                park(sleep)
                overshoot(clock() - start - sleep)
            } else {
                Thread.onSpinWait()
            }
        }
        lastFrame = clock()
    }

    fun overshoot(overshoot: Long) {
        if (overshoot <= 0L || overshoot >= MAX_OVERSHOOT) return
        averageOvershoot = minOf((0.1 * overshoot + 0.9 * averageOvershoot).toLong(), OVERSHOOT_CAP)
    }

    companion object {
        const val SPIN = 500_000L
        const val MAX_OVERSHOOT = 25_000_000L
        const val OVERSHOOT_CAP = 2_000_000L
    }
}
