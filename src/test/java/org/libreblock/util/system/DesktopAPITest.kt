/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.util.system

import de.bixilon.kutil.os.OSTypes
import org.junit.jupiter.api.Test
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopAPITest {
    @Test
    fun `chooses the command per operating system`() {
        assertEquals(listOf("explorer", "/tmp/file"), DesktopAPI.command(OSTypes.WINDOWS, "/tmp/file"))
        assertEquals(listOf("open", "/tmp/file"), DesktopAPI.command(OSTypes.MAC, "/tmp/file"))
        assertEquals(listOf("xdg-open", "/tmp/file"), DesktopAPI.command(OSTypes.LINUX, "/tmp/file"))
        assertEquals(listOf("xdg-open", "/tmp/file"), DesktopAPI.command(OSTypes.UNIX, "/tmp/file"))
    }

    @Test
    fun `java's desktop classes stay off in a pure wayland session`() {
        assertEquals(true, DesktopAPI.headless(OSTypes.LINUX, mapOf("WAYLAND_DISPLAY" to "wayland-0")))
        assertEquals(false, DesktopAPI.headless(OSTypes.LINUX, mapOf("DISPLAY" to ":0")))
        assertEquals(false, DesktopAPI.headless(OSTypes.WINDOWS, emptyMap()))
    }

    @Test
    fun `opens urls with the same command`() {
        assertEquals(listOf("xdg-open", "https://example.com"), DesktopAPI.command(OSTypes.LINUX, "https://example.com"))
    }

    @Test
    fun `opening a url starts the external program off the calling thread`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val opener = AtomicReference<Thread?>()
        val desktop = object : DesktopAPI() {
            override fun start(command: List<String>) {
                assertTrue(command.isNotEmpty())
                opener.set(Thread.currentThread())
                entered.countDown()
                release.await(1, TimeUnit.SECONDS)
            }
        }
        try {
            desktop.openURL("https://example.com")
            assertTrue(entered.await(1, TimeUnit.SECONDS), "opener started")
            val thread = opener.get()
            assertNotEquals(Thread.currentThread(), thread)
            assertTrue(thread!!.isDaemon)
        } finally {
            release.countDown()
        }
    }

    @Test
    fun `a clipboard without text is no error`() {
        val clipboard = Clipboard("test")
        assertNull(DesktopAPI.text(clipboard))
        clipboard.setContents(object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
            override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.imageFlavor
            override fun getTransferData(flavor: DataFlavor) = throw UnsupportedFlavorException(flavor)
        }, null)
        assertNull(DesktopAPI.text(clipboard))
        clipboard.setContents(StringSelection("text"), null)
        assertEquals("text", DesktopAPI.text(clipboard))
    }
}
