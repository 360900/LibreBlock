/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering

import org.junit.jupiter.api.Test
import org.libreblock.client.crash.ClientCrashes
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame

class RenderingCloseTest {

    @Test
    fun `every closing step runs and the first failure after the loop goes to the shutdown report`() {
        val destroy = IllegalStateException("destroy")
        val closed = IllegalStateException("closed")
        val ran = mutableListOf<String>()
        val reported = mutableListOf<Throwable>()
        val error = assertFailsWith<IllegalStateException> {
            Rendering.close(true, { reported += it }, {}) {
                step { ran += "stop" }
                step { ran += "system"; throw destroy }
                step { ran += "window" }
                step { ran += "watchdog"; throw closed }
            }
        }
        assertEquals(listOf("stop", "system", "window", "watchdog"), ran)
        assertEquals(listOf<Throwable>(destroy), reported)
        assertSame(destroy, error)
        assertEquals(listOf<Throwable>(closed), destroy.suppressed.toList())
    }

    @Test
    fun `a failing first closing step still runs the others`() {
        val stop = IllegalStateException("stop")
        val ran = mutableListOf<String>()
        val reported = mutableListOf<Throwable>()
        assertFailsWith<IllegalStateException> {
            Rendering.close(true, { reported += it }, {}) {
                step { throw stop }
                step { ran += "unload" }
                step { ran += "watchdog" }
            }
        }
        assertEquals(listOf("unload", "watchdog"), ran)
        assertEquals(listOf<Throwable>(stop), reported)
    }

    @Test
    fun `closing without a failure reports nothing`() {
        var ran = 0
        Rendering.close(true, { throw AssertionError("reported", it) }, {}) { repeat(3) { step { ran++ } } }
        assertEquals(3, ran)
    }

    @Test
    fun `a loop that never ran throws the failure without the shutdown report`() {
        val failure = IllegalStateException("load")
        assertSame(failure, assertFailsWith<IllegalStateException> { Rendering.close(false, { throw AssertionError("reported", it) }, {}) { step { throw failure } } })
    }

    @Test
    fun `with crash handling off the shutdown report leaves the failure to the caller`() {
        assertFalse(ClientCrashes.enabled)
        val failure = IllegalStateException("closing")
        assertSame(failure, assertFailsWith<IllegalStateException> { Rendering.close(true, ClientCrashes::shutdown, {}) { step { throw failure } } })
    }

    @Test
    fun `the shutdown watchdog is told after the shutdown report, also when a closing step failed`() {
        for (ran in listOf(true, false)) {
            val events = mutableListOf<String>()
            assertFailsWith<IllegalStateException> { Rendering.close(ran, { events += "report" }, { events += "closed" }) { step { throw IllegalStateException("closing") } } }
            assertEquals(if (ran) listOf("report", "closed") else listOf("closed"), events)
        }
        var closed = 0
        Rendering.close(true, { throw AssertionError("reported", it) }, { closed++ }) {}
        assertEquals(1, closed)
    }
}
