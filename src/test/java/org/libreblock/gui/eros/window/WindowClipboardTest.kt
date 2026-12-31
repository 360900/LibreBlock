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

package org.libreblock.gui.eros.window

import com.sun.jna.Pointer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.libreblock.gui.rendering.system.window.glfw.wayland.FakeCompositor
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** A compositor that takes texts, but never gives one back. */
@EnabledOnOs(OS.LINUX)
@Timeout(30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class WindowClipboardTest {

    private fun use(test: (FakeCompositor, WindowClipboard) -> Unit) = FakeCompositor("wl_seat", "wl_data_device_manager").use {
        lateinit var clipboard: WindowClipboard
        clipboard = WindowClipboard(Pointer.nativeValue(it.display)) { pause -> it.poll(); clipboard.events(); Thread.sleep(pause) }
        it.poll()
        test(it, clipboard)
    }

    private fun seconds(action: () -> Unit): Double {
        val start = System.nanoTime()
        action()
        return (System.nanoTime() - start) / 1.0E9
    }

    /** The number of the source of a text that was copied and not read back. */
    private fun FakeCompositor.copy(clipboard: WindowClipboard): Int {
        assertFailsWith<IllegalStateException> { clipboard.copy("report") }
        return requests.last { it[0] == objects["wl_data_device_manager"] && it[1] == 0 }[2]
    }

    @Test
    fun `a text that can not be read back fails in time, and names the last key`() = use { compositor, clipboard ->
        compositor.capabilities(2)
        compositor.poll()
        clipboard.events()
        compositor.poll()
        val keyboard = compositor.requests.single { it[0] == compositor.objects["wl_seat"] }
        assertEquals(1, keyboard[1])
        compositor.event(keyboard[2], 3, 42, 0, 28, 1)
        compositor.poll()
        clipboard.events()
        assertTrue(seconds { compositor.copy(clipboard) } < 6.0)
        assertEquals(42, compositor.requests.last { it[1] == 1 && it.size == 4 }[3])
    }

    @Test
    fun `it is held until another program has the clipboard`() = use { compositor, clipboard ->
        val first = compositor.copy(clipboard)
        val second = compositor.copy(clipboard)
        compositor.event(first, 2) // the second copy took it
        assertTrue(seconds { clipboard.hold(1000) } >= 1.0)
        compositor.event(second, 2)
        assertTrue(seconds { clipboard.hold(20_000) } < 2.0)
    }

    @Test
    fun `it is not held longer than the session lasts`() = use { compositor, clipboard ->
        compositor.copy(clipboard)
        compositor.end()
        assertTrue(seconds { clipboard.hold(20_000) } < 2.0)
    }
}
