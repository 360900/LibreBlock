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

import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.UnixDomainSocketAddress
import java.nio.channels.SocketChannel
import java.nio.file.Path
import kotlin.test.assertEquals

@EnabledOnOs(OS.LINUX)
@Timeout(20)
class WindowCompositorTest {
    @TempDir
    lateinit var dir: File

    private fun connect(compositor: WindowCompositor) =
        SocketChannel.open(UnixDomainSocketAddress.of(Path.of(compositor.variables.getValue("XDG_RUNTIME_DIR"), compositor.variables.getValue("WAYLAND_DISPLAY"))))

    /** The next one may get the number of its socket. */
    @Test
    fun `a compositor that is closed while it is busy takes no program of the next one`() {
        assumeTrue(WindowCompositor.available, "The libraries of Wayland are needed")
        val before = WindowCompositor(dir.resolve("a"))
        before.delay = 500
        connect(before).close()
        Thread.sleep(100)
        before.close()
        WindowCompositor(dir.resolve("b")).use { next ->
            Thread.sleep(1000)
            for (count in 1..2) connect(next).use { // whoever waits longest gets the next one
                val end = System.nanoTime() + 5_000_000_000L
                while (next.programs < count && System.nanoTime() < end) Thread.sleep(10)
                assertEquals(count, next.programs)
            }
        }
    }
}
