/*
 * Minosoft
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package de.bixilon.kutil.benchmark

import kotlin.time.Duration
import kotlin.time.measureTime

object BenchmarkUtil {

    inline fun benchmark(iterations: Int = 100, block: () -> Unit): BenchmarkResult {
        if (iterations <= 0) throw IllegalArgumentException("Invalid count of iterations: $iterations")
        block.invoke() // warm up

        var min = Duration.INFINITE
        var max = Duration.ZERO
        var sum = Duration.ZERO

        val total = measureTime {
            for (run in 0 until iterations) {
                val duration = measureTime(block)
                if (duration <= Duration.ZERO) continue
                sum += duration
                if (duration < min) min = duration
                if (duration > max) max = duration
            }
        }

        return BenchmarkResult(iterations, sum, min, max, total - sum)
    }
}
