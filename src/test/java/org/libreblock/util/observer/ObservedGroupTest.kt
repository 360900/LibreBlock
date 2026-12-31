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
}
