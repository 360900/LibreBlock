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

package org.libreblock.gui.rendering.system.window.dummy

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.RenderEvent
import org.libreblock.gui.rendering.frame.WindowStartup
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.gui.rendering.system.window.WindowFactory
import java.time.Duration

open class DummyWindow(private val context: RenderContext? = null) : Window {
    override val heldObservers = ObserverOwner.holder()
    override var systemScale by observed(Vec2f(1.0f))
    override var size by observed(Vec2i(1, 1))
    override var minSize: Vec2i = Vec2i.EMPTY
    override var maxSize: Vec2i = Vec2i.EMPTY
    override var visible: Boolean = false
    override var resizable: Boolean = true
    /** When true, fullscreen changes fail and the window keeps its state. */
    var fullscreenFails = false
    /** Called with the requested state before every fullscreen change. */
    var onFullscreen: (Boolean) -> Unit = {}
    override var fullscreen: Boolean = false
        set(value) {
            onFullscreen(value)
            if (!fullscreenFails) field = value
        }
    override var swapInterval: Int = 1
    /** Called with the mode of every cursor mode change. */
    var onCursorMode: (CursorModes) -> Unit = {}
    override var cursorMode: CursorModes = CursorModes.NORMAL
        set(value) {
            onCursorMode(value)
            field = value
        }
    override var cursorShape: CursorShapes = CursorShapes.ARROW
    override var title: String = ""
    override var monitor: Long = 0L
    override var videoModes: List<WindowStartup.VideoMode> = emptyList()
    /** Framebuffer pixels per window unit, for text-input coordinates on scaled displays. */
    var pixelDensity: Vec2f = Vec2f(1.0f, 1.0f)

    var fullscreenPixels: Vec2i? = null
    override val framebufferSize: Vec2i
        get() = fullscreenPixels?.takeIf { fullscreen } ?: Vec2i((size.x * pixelDensity.x).toInt(), (size.y * pixelDensity.y).toInt())
    override var iconified: Boolean by observed(false)
    override var focused: Boolean by observed(true)
    var presentedFrames = 0
        private set

    override fun destroy() = Unit

    override fun close() = Unit

    override fun forceClose() = Unit

    var lastError: String? = null
        private set
    var onShowError: (String) -> Unit = {}

    override fun showError(message: String) {
        lastError = message
        onShowError(message)
    }

    override fun begin() {
    }

    override fun end() {
        presentedFrames++
        // otherwise a million frames are drawn in test mode; attaching a session and applying a reload wait for a frame with every step, so those end with the next step
        val start = System.nanoTime()
        val end = start + FRAME
        while (true) {
            if (context != null && (context.preparing != null || context.applyingReload) && context.queue.size > 0 && System.nanoTime() - start >= STEP) return
            val left = end - System.nanoTime()
            if (left <= 0L) return
            Thread.sleep(Duration.ofNanos(minOf(left, POLL)))
        }
    }

    override fun pollEvents() = Unit

    /** The keyboard layout: the names [keyName] gives; a change counts in [keymap] */
    var layout: Map<KeyCodes, String> = emptyMap()
        set(value) {
            field = value
            keymap++
        }

    @Volatile
    final override var keymap = 0
        private set

    override fun keyName(code: KeyCodes) = layout[code]

    val textInputActive get() = textInputArea != null
    var textInputStarts = 0
        private set
    var textInputStops = 0
        private set
    var textInputArea: IntArray? = null
        private set

    override fun stopTextInput() {
        if (!textInputActive) return
        textInputStops++
        textInputArea = null
    }

    override fun setTextInputArea(x: Int, y: Int, width: Int, height: Int) {
        if (!textInputActive) textInputStarts++
        textInputArea = intArrayOf(x, y, width, height)
    }

    override fun setIcon(vararg buffers: TextureBuffer) = Unit

    fun fire(event: RenderEvent): Boolean = context?.events?.fire(event) ?: false

    companion object : WindowFactory {
        private const val FRAME = 100_000_000L
        private const val STEP = 10_000_000L
        private const val POLL = 1_000_000L

        override fun create(context: RenderContext) = DummyWindow(context)
    }
}
