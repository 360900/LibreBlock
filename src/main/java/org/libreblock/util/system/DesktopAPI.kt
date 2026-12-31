/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.stream.InputStreamUtil.readAll
import org.libreblock.assets.IntegratedAssets
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.system.clipboard.ClipboardReader
import org.libreblock.util.system.clipboard.WaylandClipboard
import org.libreblock.util.system.clipboard.X11Clipboard
import org.lwjgl.glfw.GLFW.glfwGetClipboardString
import org.lwjgl.glfw.GLFW.glfwSetClipboardString
import org.lwjgl.system.MemoryUtil
import java.awt.GraphicsEnvironment
import java.awt.Taskbar
import java.awt.Toolkit
import java.awt.datatransfer.Clipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture

open class DesktopAPI : SystemAPI {

    init {
        setTaskbarIcon()
    }

    override fun openFile(file: File) {
        if (!file.exists()) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not open file $file: File does not exist!" }
            return
        }
        launch(file.absolutePath, file)
    }

    override fun openURL(url: String) = launch(url, url)

    protected open fun start(command: List<String>) {
        ProcessBuilder(command).start()
    }

    private fun launch(target: String, source: Any) {
        val command = command(PlatformInfo.OS, target)
        Thread({
            try {
                start(command)
            } catch (error: Throwable) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not open $source: $error" }
            }
        }, "External opener").apply { isDaemon = true }.start()
    }

    /** The last copy still on its way to the system; a paste after it reads it. */
    @Volatile
    private var copy: CompletableFuture<*> = CompletableFuture.completedFuture(null)

    override fun getClipboard(): String? = requestClipboard().join()

    /** Never asks the owner on the calling thread: it may answer late or not at all. */
    override fun requestClipboard(): CompletableFuture<String?> {
        if (PlatformInfo.OS == OSTypes.LINUX) {
            if (WaylandClipboard.lost) return CompletableFuture.completedFuture(null)
            if (!GraphicsEnvironment.isHeadless()) return X11Clipboard.request()
            return WaylandClipboard.current?.request() ?: CompletableFuture.completedFuture(glfwGetClipboardString(MemoryUtil.NULL))
        }
        val copy = copy
        return ClipboardReader.background { copy.join(); text(Toolkit.getDefaultToolkit().systemClipboard) }
    }

    override fun setClipboard(data: String) {
        if (PlatformInfo.OS == OSTypes.LINUX) { // the window answers those who paste it
            if (WaylandClipboard.lost) return
            val text = MemoryUtil.memUTF8(data) // the stack of lwjgl is too small for long ones
            try {
                return glfwSetClipboardString(MemoryUtil.NULL, text)
            } finally {
                MemoryUtil.memFree(text)
            }
        }
        val previous = copy
        copy = ClipboardReader.background {
            previous.join()
            try {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(data), null)
            } catch (error: Exception) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not copy to the clipboard: $error" }
            }
            null
        }
    }

    private fun Taskbar.setDockIcon() {
        iconImage = Toolkit.getDefaultToolkit().createImage(IntegratedAssets.DEFAULT[SystemUtil.ICON].readAll())
    }

    private fun Taskbar.initialize() {
        if (isSupported(Taskbar.Feature.ICON_IMAGE)) {
            setDockIcon()
        }
    }

    private fun setTaskbarIcon() {
        System.setProperty("java.awt.headless", headless(PlatformInfo.OS, System.getenv()).toString())
        if (PlatformInfo.OS != OSTypes.MAC) return // only its dock takes an icon, and the question alone starts the toolkit
        if (Taskbar.isTaskbarSupported()) {
            Taskbar.getTaskbar().initialize()
        }
    }

    companion object {
        /** The desktop classes of Java only know X11 on Linux and fail in a pure Wayland session. */
        fun headless(os: OSTypes, environment: Map<String, String>) = os == OSTypes.LINUX && environment["DISPLAY"].isNullOrEmpty()

        /** The text of [clipboard]; null when it is empty, holds something else or another program has it open. */
        fun text(clipboard: Clipboard): String? = try {
            clipboard.getData(DataFlavor.stringFlavor)?.toString()
        } catch (_: UnsupportedFlavorException) {
            null
        } catch (_: IOException) {
            null
        } catch (_: IllegalStateException) {
            null
        }

        fun command(os: OSTypes, target: String): List<String> = when (os) {
            OSTypes.WINDOWS -> listOf("explorer", target)
            OSTypes.MAC -> listOf("open", target)
            else -> listOf("xdg-open", target)
        }
    }
}
