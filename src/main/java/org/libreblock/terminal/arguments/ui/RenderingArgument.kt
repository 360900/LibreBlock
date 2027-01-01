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

package org.libreblock.terminal.arguments.ui

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.deprecated
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.int
import org.libreblock.client.crash.Restart
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.system.base.RenderSystemFactory
import org.libreblock.gui.rendering.system.window.WindowFactory
import org.libreblock.terminal.arguments.AppliedArgument
import org.libreblock.terminal.arguments.ConflictError
import org.libreblock.util.collections.MemoryOptions

class RenderingArgument : OptionGroup(), AppliedArgument {
    private val _disable by option("--disable_rendering", help = "Old name of --no-rendering").flag(default = RenderingOptions.disabled).deprecated("--disable_rendering is deprecated, use --no-rendering instead")
    val disable by option("--no-rendering", help = "Start without a window").flag(default = RenderingOptions.disabled)
    val _noCursorCatch by option("--disable_cursor_catch", help = "Old name of --no-cursor-catch").flag(default = !RenderingOptions.cursorCatch).deprecated("--disable_cursor_catch is deprecated, use --no-cursor-catch instead")
    val noCursorCatch by option("--no-cursor-catch", help = "Leave the mouse pointer free while playing").flag(default = !RenderingOptions.cursorCatch)
    val windowApi by option("--window-api", help = "Library for the window; none needs --no-rendering").choice(choices = WindowFactory.factories.map { it.key }.toTypedArray() + NONE)
    val renderApi by option("--render-api", help = "Graphics library; none needs --no-rendering").choice(choices = RenderSystemFactory.factories.map { it.key }.toTypedArray() + NONE)

    val noNativeMemory by option("--no-native-memory", help = "Keep render data in the memory of Java").flag(default = !MemoryOptions.native)
    val profileFrames by option("--profile-frames", help = "Write what the slowest frames spent their time on to debug/libreblock.perf in the home folder").flag(default = RenderingOptions.profileFrames)
    val debugGpuMemoryLeaks by option("--debug-gpu-memory-leaks", help = "Report graphics memory that was never freed").flag(default = RenderingOptions.debugGpuMemoryLeaks)
    val debugGlErrors by option("--debug-gl-errors", help = "Check for OpenGL errors after each call (slow)").flag(default = RenderingOptions.glErrors)
    val debugGuiCache by option("--debug-gui-cache", help = "Report menus and HUD elements that show something outdated (slow)").flag(default = RenderingOptions.debugGuiCache)
    val noProgramCache by option("--no-program-cache", help = "Compile the shaders again at every start").flag(default = !RenderingOptions.programCache)
    val width by option("--width", help = "Width of the window in pixels").int()
    val height by option("--height", help = "Height of the window in pixels").int()
    val fullscreen by option("--fullscreen", help = "Start in fullscreen").flag()


    override fun apply() {
        RenderingOptions.disabled = _disable || disable
        RenderingOptions.cursorCatch = !(_noCursorCatch || noCursorCatch)
        windowApi?.let { WindowFactory.factory = if (it == NONE) null else (WindowFactory.factories[it] ?: throw IllegalArgumentException("Can not find window api: $it")) }
        renderApi?.let { RenderSystemFactory.factory = if (it == NONE) null else (RenderSystemFactory.factories[it] ?: throw IllegalArgumentException("Can not find render system: $it")) }

        MemoryOptions.native = !noNativeMemory
        RenderingOptions.profileFrames = profileFrames
        RenderingOptions.debugGpuMemoryLeaks = debugGpuMemoryLeaks
        RenderingOptions.glErrors = debugGlErrors
        RenderingOptions.debugGuiCache = debugGuiCache
        RenderingOptions.programCache = !noProgramCache
        RenderingOptions.width = width
        RenderingOptions.height = height
        RenderingOptions.fullscreen = fullscreen
    }

    /** Runs once every option that switches rendering off is applied. After a restart the client takes the usual libraries instead. */
    fun check() {
        if (RenderingOptions.disabled) return
        if (Restart.restarted) {
            if (windowApi == NONE) WindowFactory.factory = WindowFactory.factories.values.firstOrNull()
            if (renderApi == NONE) RenderSystemFactory.factory = RenderSystemFactory.factories.values.firstOrNull()
            return
        }
        if (windowApi == NONE) throw ConflictError("--window-api none only works with --no-rendering or --headless", "--window-api")
        if (renderApi == NONE) throw ConflictError("--render-api none only works with --no-rendering or --headless", "--render-api")
    }

    companion object {
        const val NONE = "none"
    }
}
