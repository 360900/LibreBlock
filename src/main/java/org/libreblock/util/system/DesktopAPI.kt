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
import java.util.concurrent.Future

open class DesktopAPI : SystemAPI {
    private val clipboard = ClipboardReader { text(Toolkit.getDefaultToolkit().systemClipboard) }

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

    private fun launch(target: String, source: Any) {
        try {
            ProcessBuilder(command(PlatformInfo.OS, target)).start()
        } catch (error: Throwable) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not open $source: $error" }
        }
    }

    override fun getClipboard(): String? {
        if (GraphicsEnvironment.isHeadless()) return glfwGetClipboardString(MemoryUtil.NULL)
        return clipboard.get()
    }

    override fun fetchClipboard(): Future<*>? = if (GraphicsEnvironment.isHeadless()) null else clipboard.fetch()

    override fun setClipboard(data: String) {
        if (GraphicsEnvironment.isHeadless()) return glfwSetClipboardString(MemoryUtil.NULL, data)
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(data), null)
        clipboard.forget()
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
        if (System.getProperty(CLIPBOARD_TIMEOUT) == null) System.setProperty(CLIPBOARD_TIMEOUT, "1000") // 10 s by default, per request
        if (Taskbar.isTaskbarSupported()) {
            Taskbar.getTaskbar().initialize()
        }
    }

    companion object {
        private const val CLIPBOARD_TIMEOUT = "sun.awt.datatransfer.timeout"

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
