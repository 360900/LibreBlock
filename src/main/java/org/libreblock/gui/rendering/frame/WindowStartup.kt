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

package org.libreblock.gui.rendering.frame

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.config.options.FullscreenResolutionOption
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

object WindowStartup {
    const val MIN_WIDTH = 320
    const val MIN_HEIGHT = 240
    const val WINDOWS_BORDERLESS_PADDING = 1
    private const val MIN_BITS = 8
    private const val ROUNDING = 2
    internal const val MODE_POLL_NANOS = 250_000_000L

    internal fun pollVideoModes(monitorChanged: Boolean, elapsed: Long, watching: (() -> Boolean)?) =
        monitorChanged || (elapsed >= MODE_POLL_NANOS && watching?.invoke() == true)

    /** [refreshRate] is in whole hertz, as the window library reports it. */
    data class VideoMode(val width: Int, val height: Int, val red: Int, val green: Int, val blue: Int, val refreshRate: Int) {
        fun matches(stored: FullscreenResolutionOption.VideoMode) = width == stored.width && height == stored.height && red == stored.redBits && green == stored.greenBits && blue == stored.blueBits &&
            refreshRate == stored.refreshRate.roundToInt()
    }

    data class FullscreenOptions(val fullscreen: Boolean, val exclusive: Boolean)

    fun clampSize(width: Int, height: Int): Vec2i = Vec2i(maxOf(width, MIN_WIDTH), maxOf(height, MIN_HEIGHT))

    fun borderlessWidth(monitorWidth: Int, windows: Boolean, dxgi: Boolean) = if (windows && !dxgi) monitorWidth + WINDOWS_BORDERLESS_PADDING else monitorWidth

    fun reportedFramebufferWidth(windowWidth: Int, windowsBorderless: Boolean, dxgi: Boolean = false) =
        if (windowsBorderless && !dxgi) windowWidth - WINDOWS_BORDERLESS_PADDING else windowWidth

    inline fun enterBorderless(windows: Boolean, useMonitorBounds: () -> Boolean, useDesktop: () -> Boolean) =
        (windows && useMonitorBounds()) || useDesktop()

    fun reconcileFullscreen(fullscreen: Boolean, exclusive: Boolean, actualFullscreen: Boolean, actualExclusive: Boolean): FullscreenOptions? {
        if (fullscreen == actualFullscreen) return null
        return FullscreenOptions(actualFullscreen, if (actualFullscreen) actualExclusive else exclusive)
    }

    /** Whether a framebuffer has the size of the whole monitor; a scaled one is rounded, a turned one keeps its mode. */
    fun covers(width: Int, height: Int, mode: VideoMode): Boolean {
        fun near(a: Int, b: Int) = abs(a - b) <= ROUNDING
        return near(width, mode.width) && near(height, mode.height) || near(width, mode.height) && near(height, mode.width)
    }

    /** The modes that were missing since the start, logged once and not on every switch to full screen. */
    private val absent: MutableSet<FullscreenResolutionOption.VideoMode> = ConcurrentHashMap.newKeySet()

    fun chooseVideoMode(modes: List<VideoMode>, preferred: FullscreenResolutionOption.VideoMode?, desktop: VideoMode): VideoMode {
        if (preferred == null) return desktop
        usable(modes).firstOrNull { it.matches(preferred) }?.let { return it }
        if (absent.add(preferred)) Log.log(LogMessageType.RENDERING, LogLevels.WARN) {
            val (width, height) = preferred
            "The monitor does not have the selected fullscreen mode ${width}x$height@${preferred.refreshRate}, using ${desktop.width}x${desktop.height}@${desktop.refreshRate}"
        }
        return desktop
    }

    /** The modes exclusive fullscreen can pick. */
    fun usable(modes: List<VideoMode>) = modes.filter { it.red >= MIN_BITS && it.green >= MIN_BITS && it.blue >= MIN_BITS }
}
