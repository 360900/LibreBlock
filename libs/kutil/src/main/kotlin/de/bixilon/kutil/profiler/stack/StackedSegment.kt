/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.profiler.stack

import de.bixilon.kutil.time.DurationUtil.sumOf
import kotlin.time.TimeSource

data class StackedSegment(
    val name: String,
    val start: TimeSource.Monotonic.ValueTimeMark,
    val end: TimeSource.Monotonic.ValueTimeMark,
    val children: List<StackedSegment>,
) {
    val duration = end - start

    override fun toString() = "$name (duration=$duration, children=$children)"


    private fun push(output: StringBuilder, prefix: String) {
        val prefix = "$prefix;$name".removePrefix(";")
        output.append(prefix)
        output.append(' ')
        output.append((duration - children.sumOf { it.duration }).inWholeNanoseconds)
        output.append('\n')

        for (child in children) {
            child.push(output, prefix)
        }
    }

    // This can easily be converted with tools like flamegraph.pl (https://github.com/brendangregg/FlameGraph) to a svg/flamegraph
    fun toPerf(): String {
        val output = StringBuilder()
        push(output, "")

        return output.toString()
    }
}
