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

import de.bixilon.kutil.unit.UnitFormatter.format
import kotlin.time.Duration

class BenchmarkResult(
    val iterations: Int,
    val sum: Duration,
    val min: Duration,
    val max: Duration,
    val overhead: Duration,
) {

    override fun toString(): String {
        return "Benchmark: iterations=$iterations, total=${sum.format()}, min=${min.format()}, max=${max.format()}, avg=${(sum / iterations).format()}, overhead=${overhead.format()}"
    }

    fun println() {
        println(this)
    }
}
