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

/** The [reason] is what the system said before: the terminal has it already. */
class WindowCreationException(override val message: String, val reason: String? = null) : IllegalStateException(message) {
    companion object {
        internal fun find(error: Throwable): WindowCreationException? =
            generateSequence(error) { it.cause }.filterIsInstance<WindowCreationException>().firstOrNull()
    }
}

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

    /** The display menu requests periodic refreshes while it is the current screen. */
    fun watchVideoModes(visible: (() -> Boolean)?) = Unit

    /** The monitor the window is on, 0 for none. */
    val monitor: Long get() = 0L

    /** Refresh rate of the active display mode, 0 when unavailable. */
    val refreshRate: Int get() = 0

    /** Applies changed exclusive fullscreen and fullscreen resolution options while fullscreen. */
    fun refreshFullscreen() = Unit

    fun resizeFramebuffer(size: Vec2i) {
        this.size = size
    }

    fun showError(message: String)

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
        size = initialSize
        minSize = DEFAULT_MINIMUM_WINDOW_SIZE
        maxSize = DEFAULT_MAXIMUM_WINDOW_SIZE
    }

    /** Creates another context for a worker thread; null when the window can not, from the render thread only */
    fun createSharedContext(): SharedContext? = null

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

    /** Requests that the window end text input. May be called during async GUI preparation. */
    fun stopTextInput() = Unit

    /** Requests text input at the given rectangle in window coordinates. May be called during async GUI preparation. */
    fun setTextInputArea(x: Int, y: Int, width: Int, height: Int) = Unit

    /** The name the keyboard layout gives the key, if any */
    fun keyName(code: KeyCodes): String? = null

    /**
     * The key the keyboard layout puts on [code]: the letter, digit or punctuation key its layout name is. A name of another symbol is no key of its own,
     * so a physical letter key that types it matches no letter; a key without a name, or with a name of more characters or of a non-Latin letter, keeps [code].
     */
    fun layoutKey(code: KeyCodes): KeyCodes = layoutKey(code, keyName(code))

    /** Counts the keyboard layout changes; key names shown from an older count are refreshed (ui/controls statement 78) */
    val keymap: Int get() = 0

    fun resetCursor() {
        cursorShape = CursorShapes.ARROW
    }

    companion object {

        /** The key of the layout name [name] that the physical key [code] has, see [Window.layoutKey] */
        fun layoutKey(code: KeyCodes, name: String?): KeyCodes {
            if (name == null || name.codePointCount(0, name.length) != 1) return code
            val char = name.codePointAt(0)
            val upper = Character.toUpperCase(char)
            if (char < 0x80 && upper in 'A'.code..'Z'.code) return KeyCodes.valueOf("KEY_${upper.toChar()}")
            if (char in '0'.code..'9'.code) return KeyCodes.valueOf("KEY_${char.toChar()}")
            LAYOUT_SYMBOLS[char.toChar()]?.takeIf { char < 0x80 }?.let { return it }
            if (Character.isLetter(char)) return code
            return KeyCodes.UNKNOWN
        }

        /** The keys whose layout name is a punctuation character */
        internal val LAYOUT_SYMBOLS = mapOf(
            ' ' to KeyCodes.KEY_SPACE, '\'' to KeyCodes.KEY_APOSTROPHE, ',' to KeyCodes.KEY_COMMA, '-' to KeyCodes.KEY_MINUS, '.' to KeyCodes.KEY_PERIOD, '/' to KeyCodes.KEY_SLASH,
            ';' to KeyCodes.KEY_SEMICOLON, '=' to KeyCodes.KEY_EQUAL, '[' to KeyCodes.KEY_LEFT_BRACKET, '\\' to KeyCodes.KEY_BACKSLASH, ']' to KeyCodes.KEY_RIGHT_BRACKET, '`' to KeyCodes.KEY_GRAVE_ACCENT,
        )
        val DEFAULT_WINDOW_SIZE: Vec2i
            get() = Vec2i(854, 480)
        val DEFAULT_MINIMUM_WINDOW_SIZE: Vec2i
            get() = Vec2i(320, 240)
        val DEFAULT_MAXIMUM_WINDOW_SIZE: Vec2i
            get() = Vec2i(-1, -1)
    }
}
