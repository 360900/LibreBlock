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

package org.libreblock.gui.rendering.system.window

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.assets.AssetsManager
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.frame.WindowStartup
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.util.delegate.RenderingDelegate.observeRendering
import org.libreblock.util.system.SystemUtil

data class SurfaceState(
    val presentMode: String? = null,
    val width: Int = 0,
    val height: Int = 0,
)

interface Window : ObserverOwner {
    val systemScale: Vec2f

    val surface: SurfaceState get() = SurfaceState(presentMode = if (swapInterval == 0) "IMMEDIATE" else "FIFO", width = size.x, height = size.y)

    var size: Vec2i

    /** The size in screen coordinates, which differs from the framebuffer pixels on scaled displays. */
    val windowSize: Vec2i get() = size

    /** The size of the framebuffer in pixels. */
    val framebufferSize: Vec2i get() = size
    var minSize: Vec2i
    var maxSize: Vec2i

    var visible: Boolean
    var resizable: Boolean
    var fullscreen: Boolean

    /** Video modes of the monitor the window is on (ui/options-video, fullscreen resolution). */
    val videoModes: List<WindowStartup.VideoMode> get() = emptyList()

    /** The monitor the window is on, 0 for none. */
    val monitor: Long get() = 0L

    /** Refresh rate of the active display mode, 0 when unavailable. */
    val refreshRate: Int get() = 0

    /** Applies changed exclusive fullscreen and fullscreen resolution options while fullscreen. */
    fun refreshFullscreen() = Unit

    var swapInterval: Int

    var cursorMode: CursorModes
    var cursorShape: CursorShapes


    var title: String

    val iconified: Boolean
    val focused: Boolean

    /** The windowing library's platform name, null when unknown. */
    val platform: String? get() = null

    /** Creates the window with [initialSize], already resolved from the launch arguments and the size overrides. */
    fun init(profile: RenderingProfile, initialSize: Vec2i = DEFAULT_WINDOW_SIZE) {
        resizable = true
        profile.advanced::swapInterval.observeRendering(this, true) { swapInterval = it }

        cursorMode = CursorModes.NORMAL
        if (!RenderingOptions.cursorCatch) {
            cursorMode = CursorModes.DISABLED
        }
        size = initialSize
        minSize = DEFAULT_MINIMUM_WINDOW_SIZE
        maxSize = DEFAULT_MAXIMUM_WINDOW_SIZE
    }

    fun begin()
    fun end()

    fun destroy()

    fun close()

    fun forceClose()

    fun pollEvents()

    fun setIcon(vararg buffers: TextureBuffer)


    fun setDefaultIcon(assetsManager: AssetsManager) {
        setIcon(*SystemUtil.ICONS.map { assetsManager[it].readTexture() }.toTypedArray())
    }

    /** The name the keyboard layout gives the key, if any */
    fun keyName(code: KeyCodes): String? = null

    /** Counts the keyboard layout changes; key names shown from an older count are refreshed (ui/controls statement 78) */
    val keymap: Int get() = 0

    fun resetCursor() {
        cursorShape = CursorShapes.ARROW
    }

    companion object {
        val DEFAULT_WINDOW_SIZE: Vec2i
            get() = Vec2i(854, 480)
        val DEFAULT_MINIMUM_WINDOW_SIZE: Vec2i
            get() = Vec2i(320, 240)
        val DEFAULT_MAXIMUM_WINDOW_SIZE: Vec2i
            get() = Vec2i(-1, -1)
    }
}
