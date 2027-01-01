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

import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.libreblock.gui.rendering.system.window.glfw.wayland.FakeCompositor
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibC
import java.awt.image.BufferedImage
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Memory for the picture can not be had. */
@EnabledOnOs(OS.LINUX)
@Timeout(60)
class WindowPictureTest {
    @Test
    fun `without shared memory of the compositor there is no picture`() = FakeCompositor().use {
        val address = Pointer.nativeValue(it.display)
        assertFailsWith<IllegalStateException> { WindowPicture(address, address, 3000) }
        Unit
    }

    @Test
    fun `no file stays open when the memory is too small`() {
        val java = listOf(File(System.getProperty("java.home"), "bin/java").path, "-XX:-UsePerfData", "--enable-native-access=ALL-UNNAMED")
        val command = java + listOf("-cp", System.getProperty("java.class.path"), Limited::class.java.name)
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        assertEquals("true null 0\nNo shared memory for 65536 pixels 0", process.inputStream.bufferedReader().readText().trim())
    }

    /** Files of this process can not grow over a small size. */
    object Limited {
        private const val FILE_SIZE = 1
        private fun open() = File("/proc/self/fd").list()!!.size

        @JvmStatic
        fun main(arguments: Array<String>) {
            val display = Pointer.nativeValue(FakeCompositor("wl_shm").display)
            val limits = Memory(16).apply { setLong(0, 512); setLong(8, 512) }
            check(NativeLibrary.getInstance("c").getFunction("setrlimit").invokeInt(arrayOf(FILE_SIZE, limits)) == 0)
            val works = LibC.memory("test", IntArray(1))?.let(LibC::close) == 0
            LibC.memory("test", IntArray(1 shl 16))
            val before = open()
            println("$works ${LibC.memory("test", IntArray(1 shl 16))} ${open() - before}")
            val picture = WindowPicture(display, display, 3000)
            val open = open()
            try {
                picture.show(BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB))
            } catch (error: IllegalStateException) {
                println("${error.message} ${open() - open}")
            }
            Runtime.getRuntime().halt(0)
        }
    }
}
