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

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.system.window.glfw.GlfwWindow
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.master.EventMaster
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWNativeWayland
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.assertEquals

/** A real window and GLFW on a headless compositor: the keyboard goes and comes back without and with a leave first. */
@EnabledOnOs(OS.LINUX)
@Timeout(60)
class GlfwWindowWaylandKeyboardTest {
    @TempDir
    lateinit var dir: File

    @Test
    fun `a keyboard that goes and comes back does not repeat the old key and accepts its first new press`() {
        for (leave in listOf(false, true)) {
            val compositor = WindowCompositor(File(dir, "compositor-$leave"))
            val process = compositor.child(Child::class.java.name)
            val out = CopyOnWriteArrayList<String>()
            val reader = thread(isDaemon = true) { process.inputStream.bufferedReader().forEachLine { out += it } }
            try {
                wait(process, out, "ready")
                val end = System.nanoTime() + 10_000_000_000L
                while (!compositor.keyboardReady()) {
                    check(process.isAlive && System.nanoTime() < end) { "no keyboard: $out" }
                    Thread.sleep(20)
                }
                Thread.sleep(500)
                compositor.keyboardKey(17, true)
                wait(process, out, "key KEY_W PRESS")
                wait(process, out, "char 119")
                compositor.keyboard(false, leave)
                wait(process, out, "key KEY_W RELEASE")
                Thread.sleep(900)
                compositor.keyboard(true, false)
                val regain = System.nanoTime() + 5_000_000_000L
                while (!compositor.keyboardReady()) {
                    check(System.nanoTime() < regain) { "keyboard did not return" }
                    Thread.sleep(20)
                }
                Thread.sleep(1500)
                compositor.keyboardKey(17, true)
                wait(process, out, "key KEY_W PRESS", skip = 1)
                wait(process, out, "char 119", skip = 1)
                Thread.sleep(200)
                compositor.keyboardKey(17, false)
                wait(process, out, "key KEY_W RELEASE", skip = 1)
                Thread.sleep(300)

                val events = out.mapNotNull { EVENT.find(it)?.groupValues?.get(1) } - "ready"
                assertEquals(
                    listOf(
                        "key KEY_W PRESS", "char 119", "key KEY_W RELEASE",
                        "key KEY_W PRESS", "char 119", "key KEY_W RELEASE",
                    ),
                    events,
                    "leave=$leave: $out",
                )
            } finally {
                process.destroyForcibly()
                process.waitFor()
                reader.join(1000)
                compositor.close()
            }
        }
    }

    /** GLFW ends the process when it is asked for the name of a key before it has a keymap. */
    @Test
    fun `keys have the names of the layout once there is one`() {
        for (plugged in listOf(false, true)) {
            val compositor = WindowCompositor(File(dir, "names-$plugged"))
            compositor.plugged = plugged
            compositor.layout = null
            val process = compositor.child(Child::class.java.name)
            val out = CopyOnWriteArrayList<String>()
            val reader = thread(isDaemon = true) { process.inputStream.bufferedReader().forEachLine { out += it } }
            fun names() = out.mapNotNull { NAME.find(it)?.groupValues?.get(1) }
            try {
                wait(process, out, "ready")
                Thread.sleep(1000)
                check(process.isAlive) { "$out" }
                assertEquals(listOf("null"), names())
                for ((layout, name) in listOf("us" to "w", "us(dvorak)" to ",")) {
                    compositor.keyboard(false)
                    Thread.sleep(300)
                    compositor.layout = layout
                    compositor.keyboard(true)
                    val end = System.nanoTime() + 10_000_000_000L
                    while (names().last() != name) {
                        check(process.isAlive && System.nanoTime() < end) { "no name $name: $out" }
                        Thread.sleep(20)
                    }
                }
                assertEquals(listOf("null", "w", ","), names())
            } finally {
                process.destroyForcibly()
                process.waitFor()
                reader.join(1000)
                compositor.close()
            }
        }
    }

    /** The log may colour its lines. */
    private val EVENT = Regex("EVENT ([\\w ]+)")
    private val NAME = Regex("NAME ([\\w,]+)")

    private fun wait(process: Process, lines: List<String>, text: String, skip: Int = 0) {
        val needle = "EVENT $text"
        val end = System.nanoTime() + 10_000_000_000L
        while (lines.count { needle in it } <= skip) {
            check(process.isAlive && System.nanoTime() < end) { "missing $text ($skip): $lines" }
            Thread.sleep(20)
        }
    }

    object Child {
        @JvmStatic
        fun main(arguments: Array<String>) {
            val type = Class.forName("org.libreblock.gui.rendering.system.window.glfw.GlfwWindow")
            (type.getDeclaredField("initLatch").apply { isAccessible = true }.get(null) as SimpleLatch).await()
            check(type.getDeclaredField("initFailure").apply { isAccessible = true }.get(null) == null) { "GLFW did not start" }
            glfwDefaultWindowHints()
            glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
            val raw = glfwCreateWindow(320, 240, "test", 0, 0)
            check(raw != 0L) { "No window" }
            val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
            RenderContext::class.java.getDeclaredField("thread").apply { isAccessible = true }.set(context, Thread.currentThread())
            RenderContext::class.java.getDeclaredField("events").apply { isAccessible = true }.set(context, EventMaster())
            val window = GlfwWindow(context)
            GlfwWindow::class.java.getDeclaredField("window").apply { isAccessible = true }.setLong(window, raw)
            GlfwWindow::class.java.getDeclaredMethod("initCallbacks").apply { isAccessible = true }.invoke(window)
            GlfwWindow::class.java.getDeclaredMethod("openWayland").apply { isAccessible = true }.invoke(window)
            context.events.listen<KeyInputEvent> { println("EVENT key ${it.code} ${it.change}") }
            context.events.listen<CharInputEvent> { println("EVENT char ${it.char}") }
            val picture = WindowPicture(GLFWNativeWayland.glfwGetWaylandDisplay(), GLFWNativeWayland.glfwGetWaylandWindow(raw), 3000)
            picture.show(BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB))
            picture.confirm()
            println("EVENT ready")
            var name: String? = ""
            while (true) {
                window.pollEvents()
                val now = window.keyName(KeyCodes.KEY_W)
                if (now != name) println("NAME $now")
                name = now
                Thread.sleep(10)
            }
        }
    }
}
