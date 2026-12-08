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

import java.util.*

class StackedProfiler {
    private val thread = Thread.currentThread()
    private val root = StackedSegmentBuilder("")
    private val stack = Stack<StackedSegmentBuilder>().apply { push(root) }

    private fun assertThread() {
        assert(Thread.currentThread() == this.thread) { "The stacked profiler does not work on multiple threads!" }
    }

    fun push(name: String) {
        assertThread()
        stack.push(StackedSegmentBuilder(name))
    }

    fun pop() {
        assertThread()
        val popped = stack.pop().build()
        val current = stack[stack.size - 1]

        current.children += popped
    }

    fun finish(): StackedSegment {
        stack.pop()
        assert(stack.size == 0)
        return root.build()
    }


    inline operator fun <T> invoke(name: String, runnable: () -> T): T {
        push(name)
        val result = try {
            runnable.invoke()
        } finally {
            pop()
        }

        return result
    }

    companion object {

        inline operator fun <T> StackedProfiler?.invoke(name: String, runnable: () -> T): T {
            if (this == null) return runnable.invoke()
            return invoke(name, runnable)
        }
    }
}
