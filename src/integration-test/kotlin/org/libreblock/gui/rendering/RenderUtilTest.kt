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

import org.libreblock.client.crash.ClientCrashes
import org.libreblock.gui.eros.crash.CrashReportState
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["rendering"])
class RenderUtilTest {

    fun `a failed worker frees the cursor on the render thread`() {
        val context = GuiRenderTestUtil.create(SessionTestUtil.createSession()).context
        val window = context.window as DummyWindow
        window.cursorMode = CursorModes.DISABLED
        val changes = CopyOnWriteArrayList<Thread>()
        window.onCursorMode = { changes += Thread.currentThread() }
        val enabled = ClientCrashes.enabled
        val state = CrashReportState::class.java.getDeclaredField("crashed").apply { isAccessible = true }
        val crashed = CrashReportState.crashed
        var worker: Thread? = null
        try {
            ClientCrashes.enabled = false
            state.set(null, true) // no report, nothing is shut down
            context.runAsync(forcePool = true) {
                worker = Thread.currentThread()
                throw IllegalStateException("Test")
            }
            val end = TimeSource.Monotonic.markNow() + 10.seconds
            while (changes.isEmpty()) {
                check(!end.hasPassedNow()) { "Timed out" }
                context.queue.work()
                Thread.sleep(5)
            }
            // it files its report after the cursor is free, and without the flags that would end the test process
            while (worker!!.stackTrace.any { it.className.startsWith(RenderUtilTest::class.java.name) }) {
                check(!end.hasPassedNow()) { "Timed out" }
                Thread.sleep(5)
            }
        } finally {
            ClientCrashes.enabled = enabled
            state.set(null, crashed)
        }
        assertEquals(changes, listOf(Thread.currentThread()))
        assertEquals(window.cursorMode, CursorModes.NORMAL)
    }
}
