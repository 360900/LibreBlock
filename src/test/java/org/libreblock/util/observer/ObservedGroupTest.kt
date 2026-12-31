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

package org.libreblock.util.observer

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.junit.jupiter.api.Test
import org.libreblock.util.ObservedGroup
import kotlin.concurrent.thread
import kotlin.test.assertEquals

class ObservedGroupTest {
    private val group = ObservedGroup()
    private var first by group.observed(1)
    private var second by group.observed("a")
    private val told = ArrayList<String>()

    init {
        this::first.observe(this) { told += "first $it $second" }
        this::second.observe(this) { told += "second $first $it" }
    }

    @Test
    fun `a single change is told at once`() {
        first = 2
        assertEquals(listOf("first 2 a"), told)
        first = 2
        assertEquals(1, told.size)
    }

    @Test
    fun `changes of a group are told once all of them are made`() {
        val tell = group.change {
            first = 2
            first = 3
            second = "b"
        }
        assertEquals(listOf(3, "b"), listOf(first, second))
        assertEquals(emptyList(), told)
        tell()
        assertEquals(listOf("first 3 b", "second 3 b"), told)
    }

    @Test
    fun `the same values are told to nobody`() {
        group.change { first = 1; second = "a" }()
        assertEquals(emptyList(), told)
    }

    @Test
    fun `what another thread changes meanwhile is told at once`() {
        val tell = group.change {
            second = "b"
            thread { first = 2 }.join()
            assertEquals(listOf("first 2 b"), told)
        }
        tell()
        assertEquals(listOf("first 2 b", "second 2 b"), told)
    }

    @Test
    fun `a listener that changes another value of the group is told after the changed values`() {
        val texts = ObservedGroup()
        class Holder(group: ObservedGroup) {
            var header by group.observed("h0")
            var footer by group.observed("f0")
        }
        val holder = Holder(texts)
        val seen = ArrayList<String>()
        holder::header.observe(this) {
            seen += "header $it ${holder.footer}"
            if (it == "H") holder.footer = "L"
        }
        holder::footer.observe(this) { seen += "footer $it ${holder.header}" }

        val tell = texts.change {
            holder.header = "H"
            holder.footer = "F"
        }
        assertEquals(emptyList(), seen)
        tell()
        assertEquals(listOf("header H F", "footer F H", "footer L H"), seen)
    }

    @Test
    fun `a listener setting the same value again is not told twice`() {
        val values = ObservedGroup()
        class Holder(group: ObservedGroup) {
            var value by group.observed(0)
        }
        val holder = Holder(values)
        val seen = ArrayList<Int>()
        holder::value.observe(this) {
            seen += it
            if (it == 1) holder.value = 1
        }
        holder.value = 1
        assertEquals(listOf(1), seen)
    }
}
