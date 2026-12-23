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

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.dialog.DialogAction
import org.libreblock.data.dialog.DialogAfterAction
import org.libreblock.data.text.events.click.ChangePageClickEvent
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogActions
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogOptions
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@Test(groups = ["rendering"])
class DialogChangePageLogTest {

    fun `change page action logs an error`() {
        val java = ProcessHandle.current().info().command().orElse("java")
        val process = ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), DialogChangePageLogProcess::class.java.name)
            .redirectErrorStream(true)
            .start()
        val output = StringBuilder()
        val reader = thread(name = "DialogChangePageLogReader", isDaemon = true) {
            process.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) synchronized(output) { output.appendLine(line) }
            }
        }
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Log process did not exit")
        } finally {
            if (process.isAlive) process.destroyForcibly()
            process.waitFor(5, TimeUnit.SECONDS)
            reader.join(5_000)
        }
        val text = synchronized(output) { output.toString() }
        assertTrue(text.lineSequence().any { "Unhandled dialog action" in it && "[ERROR]" in it }, text)
        assertTrue(text.lineSequence().any { "Unhandled click event" in it && "[ERROR]" in it }, text)
        assertFalse('\u001B' in text, "color codes without color")
    }
}

object DialogChangePageLogProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        System.setErr(System.out)
        LogOptions.async = false
        LogOptions.color = false
        LogOptions.verbose = true
        var failure: Throwable? = null
        try {
            DialogFlowHarness.withPlay { context, gui, play ->
                context.rendering.runOnRenderThread { DialogScreens.open(gui, DialogFlowHarness.dialog(play, "title" to "page")) }
                DialogFlowHarness.awaitFrames(context, 1)
                val screen = gui.gui.screens.first() as DialogScreen
                context.rendering.runOnRenderThread { DialogActions.run(screen, DialogAction.ChangePage(2), DialogAfterAction.NONE) }
                context.rendering.runOnRenderThread { ChangePageClickEvent(2).onClick(gui, Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS) }
                DialogFlowHarness.awaitFrames(context, 1)
            }
            Log.await()
        } catch (error: Throwable) {
            failure = error
            error.printStackTrace()
        } finally {
            Runtime.getRuntime().halt(if (failure == null) 0 else 1)
        }
    }
}
