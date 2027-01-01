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

package org.libreblock.gui.rendering.system.window.glfw

import de.bixilon.kmath.vec.vec2.d.Vec2d
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.primitive.IntUtil.toHex
import org.libreblock.client.ShutdownWatchdog
import org.libreblock.LibreBlock
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.events.RenderEvent
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.FileDropEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseEnterEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.events.input.MouseScrollEvent
import org.libreblock.gui.rendering.events.input.PreeditInputEvent
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.frame.WindowStartup
import org.libreblock.gui.rendering.input.key.DefaultKeyBindings
import org.libreblock.gui.rendering.input.key.GlobalHotkeyGuard
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.KeymapWatcher
import org.libreblock.gui.rendering.system.window.SharedContext
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.gui.rendering.system.window.WindowCreationException
import org.libreblock.gui.rendering.system.window.Window.Companion.DEFAULT_MAXIMUM_WINDOW_SIZE
import org.libreblock.gui.rendering.system.window.Window.Companion.DEFAULT_MINIMUM_WINDOW_SIZE
import org.libreblock.gui.rendering.system.window.Window.Companion.DEFAULT_WINDOW_SIZE
import org.libreblock.gui.rendering.system.window.WindowEventOrder
import org.libreblock.gui.rendering.system.window.glfw.GlfwUtil.KEY_CODES
import org.libreblock.gui.rendering.system.window.glfw.GlfwUtil.KEY_CODE_MAPPING
import org.libreblock.gui.rendering.system.window.glfw.GlfwUtil.glfw
import org.libreblock.gui.rendering.system.window.glfw.GlfwUtil.scalePosition
import org.libreblock.gui.rendering.system.window.glfw.GlfwUtil.standardCursor
import org.libreblock.gui.rendering.system.window.glfw.GlfwUtil.unscalePosition
import org.libreblock.gui.rendering.system.window.glfw.wayland.WaylandClient
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.MonotonicClock
import org.libreblock.util.delegate.RenderingDelegate.observeRendering
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.logging.LogOptions
import org.lwjgl.glfw.Callbacks.glfwFreeCallbacks
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWDropCallback
import org.lwjgl.glfw.GLFWErrorCallback
import org.lwjgl.glfw.GLFWImage
import org.lwjgl.glfw.GLFWNativeWayland
import org.lwjgl.glfw.GLFWNativeX11.glfwGetX11Display
import org.lwjgl.glfw.GLFWVidMode
import org.lwjgl.system.Configuration
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import javax.swing.JOptionPane
import kotlin.math.roundToInt


class GlfwWindow(
    private val context: RenderContext,
) : Window {
    override val heldObservers = ObserverOwner.holder()
    private var mouse = Vec2f.EMPTY
    private var skipMouse = true
    private var window = -1L

    /** Whether [window] is a window of GLFW, which does not check the handles it gets. */
    private val created get() = window != MemoryUtil.NULL && window != -1L
    private val keyNames = KeymapWatcher { code -> GlfwUtil.layoutName(code, ::glfwGetKeyScancode) { if (namable()) layoutKeyName(it) else null } }
    private var keymapPoll = 0L
    override val keymap get() = keyNames.revision
    private val events = WindowEventOrder<RenderEvent> { it.context.events.fire(it) }
    private var wayland: WaylandClient? = null
    private val preeditRepeats by lazy { if (glfwGetPlatform() == GLFW_PLATFORM_WAYLAND) PreeditRepeats() else null }
    private val textInputMoves by lazy { if (glfwGetPlatform() == GLFW_PLATFORM_WAYLAND) TextInputMoves() else null }
    private val composingKeys by lazy {
        val name = ComposingKeys.inputMethodName(System.getenv())
        if (glfwGetPlatform() != GLFW_PLATFORM_X11 || name == null) return@lazy null
        ComposingKeys(server = { X11InputMethod.server(glfwGetX11Display(), name) }) { code, change -> fire(KeyInputEvent(context, code = code, change = change)) }
    }


    // TODO: on poll events get correct window and fire event there

    override var cursorMode: CursorModes = CursorModes.NORMAL
        set(value) {
            if (field == value) {
                return
            }
            val released = field == CursorModes.DISABLED
            GlfwUtil.changeCursorMode(field, value, ::centerCursor) {
                cursor.mode = value
            }
            field = value
            if (released) {
                skipMouse = true
                val centre = Vec2d(_size.x / 2.0, _size.y / 2.0)
                releasedPointer.release(if (glfwGetPlatform() == GLFW_PLATFORM_WAYLAND) null else centre).let { onMouseMove(window, it.x, it.y) }
            } else if (value == CursorModes.DISABLED) {
                skipMouse = true
                releasedPointer.capture()
            } else {
                releasedPointer.shown()
            }
        }
    private val cursor = PointerCursor({
        glfwSetInputMode(window, GLFW_CURSOR, it.glfw)
        if (glfwRawMouseMotionSupported()) glfwSetInputMode(window, GLFW_RAW_MOUSE_MOTION, (it == CursorModes.DISABLED).glfw)
    }) { glfwSetCursor(window, it) }
    private val releasedPointer = ReleasedPointer(
        size = { _size },
        held = { (GLFW_MOUSE_BUTTON_1..GLFW_MOUSE_BUTTON_LAST).any { glfwGetMouseButton(window, it) == GLFW_PRESS } },
    ) {
        val x = DoubleArray(1)
        val y = DoubleArray(1)
        glfwGetCursorPos(window, x, y)
        Vec2d(x[0], y[0])
    }
    private val standardCursors = mutableMapOf<CursorShapes, Long>()
    override val platform: String?
        get() = when (glfwGetPlatform()) {
            GLFW_PLATFORM_WIN32 -> "win32"
            GLFW_PLATFORM_COCOA -> "cocoa"
            GLFW_PLATFORM_WAYLAND -> "wayland"
            GLFW_PLATFORM_X11 -> "x11"
            GLFW_PLATFORM_NULL -> "null"
            else -> null
        }

    override var cursorShape: CursorShapes = CursorShapes.ARROW
        set(value) {
            if (field == value) {
                return
            }
            val handle = standardCursors.standardCursor(value, { log { "No $it cursor on this platform, using the arrow" } }, ::glfwCreateStandardCursor)
            cursor.shape = handle
            field = value
        }

    private var _size = DEFAULT_WINDOW_SIZE
    override var size by observed(_size)
    override val windowSize: Vec2i get() = _size

    @Volatile
    override var framebufferSize: Vec2i = DEFAULT_WINDOW_SIZE
        private set
    private var windowedPos = Vec2i.EMPTY
    private var windowedSize = DEFAULT_WINDOW_SIZE
    private var hasWindowedPos = false
    private var fullscreenValue = false
    private var windowsBorderless = false
    private var refreshing = false
    /** The windowed size when fullscreen ended with its monitor on Wayland: the compositor may bring fullscreen back with it, which GLFW does not tell. */
    private var lostFullscreen: Vec2i? = null
    private var restoredFullscreen = false
    private var trackedMonitor = 0L
    private var trackedMode: WindowStartup.VideoMode? = null
    @Volatile
    private var modeList = Pair(0L, emptyList<WindowStartup.VideoMode>())
    private var modesPolledAt = 0L
    @Volatile
    private var watchingVideoModes: (() -> Boolean)? = null

    override var minSize: Vec2i = DEFAULT_MINIMUM_WINDOW_SIZE
        set(value) {
            glfwSetWindowSizeLimits(window, value.x, value.y, maxSize.x, maxSize.y)
            field = value
        }

    override var maxSize: Vec2i = DEFAULT_MAXIMUM_WINDOW_SIZE
        set(value) {
            glfwSetWindowSizeLimits(window, minSize.x, minSize.y, value.x, value.y)
            field = value
        }

    override var visible: Boolean = false
        set(value) {
            if (field == value) {
                return
            }
            when (value) {
                true -> {
                    show()
                    wayland?.shown()
                }
                false -> hide()
            }
            field = value
        }

    override var resizable: Boolean = true
        set(value) {
            if (field == value) {
                return
            }
            glfwWindowHint(GLFW_RESIZABLE, value.glfw)
            field = value
        }

    override var fullscreen: Boolean
        get() = fullscreenValue
        set(value) {
            if (fullscreenValue == value) {
                return
            }
            lostFullscreen = null
            if (value) {
                val monitor = currentMonitor()
                val mode = desktopMode(monitor)
                if (!refreshing) saveWindowed()
                val exclusive = GameOptionsManager.options.exclusiveFullscreen.value
                fullscreenValue = true
                val attached = exclusive && mode != null &&
                    attachMonitor(monitor, WindowStartup.chooseVideoMode(videoModes(monitor), GameOptionsManager.options.fullscreenResolution.mode(), mode))
                fullscreenValue = attached || WindowStartup.enterBorderless(
                    windows = PlatformInfo.OS == OSTypes.WINDOWS,
                    useMonitorBounds = { mode != null && enterWindowsBorderless(monitor, mode) },
                    useDesktop = {
                        if (mode != null && attachMonitor(monitor, mode)) true
                        else {
                            val primary = glfwGetPrimaryMonitor()
                            desktopMode(primary)?.let { attachMonitor(primary, it) } ?: false
                        }
                    },
                )
            } else {
                val restored = restoredFullscreen
                restoredFullscreen = false
                val padded = windowsBorderless
                fullscreenValue = false
                windowsBorderless = false
                if (restored) glfwHideWindow(window) // GLFW only ends what it began, for which it wants a monitor; shown again, the window is a new one
                if (!restoreWindowed()) {
                    windowsBorderless = padded && glfwGetWindowAttrib(window, GLFW_DECORATED) == GLFW_FALSE
                    fullscreenValue = windowsBorderless || glfwGetWindowMonitor(window) != MemoryUtil.NULL
                }
                if (restored && visible) {
                    show()
                    wayland?.shown()
                }
            }
            fireSizeEvents()
            if (fullscreenValue != value) GameOptionsManager.options.fullscreen.set(fullscreenValue)
        }

    private fun hide() {
        // GLFW does not hide a window that is fullscreen on a monitor
        if (glfwGetWindowMonitor(window) != MemoryUtil.NULL) glfwSetWindowMonitor(window, MemoryUtil.NULL, windowedPos.x, windowedPos.y, windowedSize.x, windowedSize.y, GLFW_DONT_CARE)
        glfwHideWindow(window)
    }

    private fun show() {
        val monitor = glfwGetWindowMonitor(window)
        GlfwUtil.showWindow(
            visible = { glfwGetPlatform() != GLFW_PLATFORM_WAYLAND || glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_TRUE }, // elsewhere the monitor shows it
            show = { glfwShowWindow(window) },
            monitor = monitor,
            detach = { glfwSetWindowMonitor(window, MemoryUtil.NULL, 0, 0, windowedSize.x, windowedSize.y, GLFW_DONT_CARE) },
            attach = { desktopMode(monitor)?.let { attachMonitor(monitor, it) } },
        )
    }

    private fun centerCursor() {
        if (!created) return
        // without a pointer in the window, moving it ends the connection to the Wayland compositor
        if (glfwGetPlatform() == GLFW_PLATFORM_WAYLAND && (!cursor.present || glfwGetWindowAttrib(window, GLFW_HOVERED) != GLFW_TRUE)) return
        glfwSetCursorPos(window, _size.x / 2.0, _size.y / 2.0)
    }

    private fun saveWindowed() {
        val x = IntArray(1)
        val y = IntArray(1)
        glfwGetWindowPos(window, x, y)
        windowedPos = Vec2i(x[0], y[0])
        hasWindowedPos = true
        windowedSize = WindowStartup.clampSize(_size.x, _size.y)
    }

    private fun restoreWindowed(): Boolean {
        val size = WindowStartup.clampSize(windowedSize.x, windowedSize.y)
        val pos = windowedPos.takeIf { hasWindowedPos && onScreen(it, size) } ?: centered(currentMonitor(), size) ?: windowedPos
        return glfwSucceeded {
            glfwSetWindowAttrib(window, GLFW_DECORATED, GLFW_TRUE)
            glfwSetWindowMonitor(window, 0, pos.x, pos.y, size.x, size.y, GLFW_DONT_CARE)
        }
    }

    /** Whether a window at [pos] can be reached on any monitor: the one it was on may be gone. */
    private fun onScreen(pos: Vec2i, size: Vec2i) = findMonitor { monitor, mode ->
        val visible = minOf(pos.x + size.x, monitor.x + mode.width) - maxOf(pos.x, monitor.x)
        visible >= minOf(size.x, REACHABLE_WIDTH) && pos.y >= monitor.y && pos.y < monitor.y + mode.height
    } != MemoryUtil.NULL

    private fun centered(monitor: Long, size: Vec2i): Vec2i? {
        val mode = desktopMode(monitor) ?: return null
        val pos = monitorPos(monitor)
        return Vec2i(pos.x + (mode.width - size.x) / 2, pos.y + (mode.height - size.y) / 2)
    }

    private fun desktopMode(monitor: Long) = if (monitor == MemoryUtil.NULL) null else glfwGetVideoMode(monitor)?.toVideoMode()

    private fun attachMonitor(monitor: Long, mode: WindowStartup.VideoMode): Boolean = glfwSucceeded {
        glfwSetWindowMonitor(window, monitor, 0, 0, mode.width, mode.height, mode.refreshRate)
    } && glfwGetWindowMonitor(window) == monitor

    private fun enterWindowsBorderless(monitor: Long, mode: WindowStartup.VideoMode): Boolean {
        val x = IntArray(1)
        val y = IntArray(1)
        if (!glfwSucceeded { glfwGetMonitorPos(monitor, x, y) }) return false
        windowsBorderless = true
        val applied = glfwSucceeded {
            glfwSetWindowAttrib(window, GLFW_DECORATED, GLFW_FALSE)
            glfwSetWindowPos(window, x[0], y[0])
            glfwSetWindowSize(window, WindowStartup.borderlessWidth(mode.width, windows = true, dxgi = false), mode.height)
        }
        if (applied) return true
        windowsBorderless = false
        glfwSetWindowAttrib(window, GLFW_DECORATED, GLFW_TRUE)
        return false
    }

    private inline fun glfwSucceeded(action: () -> Unit): Boolean {
        glfwGetError(null)
        action()
        return glfwGetError(null) == GLFW_NO_ERROR
    }

    override fun refreshFullscreen() {
        if (!fullscreen) return
        // The window manager may not have applied the windowed geometry yet: the saved one stays.
        refreshing = true
        try {
            fullscreen = false
            fullscreen = true
        } finally {
            refreshing = false
        }
    }

    override fun resizeFramebuffer(size: Vec2i) {
        fireSizeEvents()
        val width = (size.x * _size.x.toDouble() / framebufferSize.x).roundToInt()
        val height = (size.y * _size.y.toDouble() / framebufferSize.y).roundToInt()
        glfwSetWindowSize(window, width, height)
        fireSizeEvents()
    }

    override fun showError(message: String) {
        runCatching {
            JOptionPane.showMessageDialog(null, message, RunConfiguration.APPLICATION_NAME, JOptionPane.ERROR_MESSAGE)
        }.onFailure { error ->
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "$message Could not show the error dialog: $error" }
        }
    }

    private fun videoModes(monitor: Long) = glfwGetVideoModes(monitor)?.map { it.toVideoMode() } ?: emptyList()

    override val videoModes: List<WindowStartup.VideoMode> get() = modeList.second

    override val monitor: Long get() = modeList.first

    override fun watchVideoModes(visible: (() -> Boolean)?) {
        watchingVideoModes = visible
    }

    override val refreshRate: Int get() = trackedMode?.refreshRate ?: 0

    private fun GLFWVidMode.toVideoMode() = WindowStartup.VideoMode(width(), height(), redBits(), greenBits(), blueBits(), refreshRate())

    private fun waylandMonitor(): Long {
        val fullscreen = glfwGetWindowMonitor(window)
        if (fullscreen != MemoryUtil.NULL) return fullscreen
        val monitors = glfwGetMonitors()
        return GlfwUtil.waylandMonitor(wayland?.outputs ?: emptySet(), List(monitors?.limit() ?: 0) { monitors!![it] }, glfwGetPrimaryMonitor(), GLFWNativeWayland::glfwGetWaylandMonitor)
    }

    private fun currentMonitor(): Long {
        if (glfwGetPlatform() == GLFW_PLATFORM_WAYLAND) return waylandMonitor()
        val x = IntArray(1)
        val y = IntArray(1)
        glfwGetWindowPos(window, x, y)
        val centerX = x[0] + _size.x / 2
        val centerY = y[0] + _size.y / 2
        val monitor = findMonitor { pos, mode -> centerX >= pos.x && centerX < pos.x + mode.width && centerY >= pos.y && centerY < pos.y + mode.height }
        return if (monitor == MemoryUtil.NULL) glfwGetPrimaryMonitor() else monitor
    }

    private fun monitorPos(monitor: Long): Vec2i {
        val x = IntArray(1)
        val y = IntArray(1)
        glfwGetMonitorPos(monitor, x, y)
        return Vec2i(x[0], y[0])
    }

    private inline fun findMonitor(matches: (pos: Vec2i, mode: WindowStartup.VideoMode) -> Boolean): Long {
        val monitors = glfwGetMonitors() ?: return MemoryUtil.NULL
        for (index in 0 until monitors.limit()) {
            val mode = desktopMode(monitors[index]) ?: continue
            if (matches(monitorPos(monitors[index]), mode)) return monitors[index]
        }
        return MemoryUtil.NULL
    }

    override var swapInterval: Int = -1
        set(value) {
            if (field == value) {
                return
            }
            //  ******************* WAIT *******************
            // So you found that option...
            // Good search, maybe I should hide it a bit more
            // about v*s*y*n*c: Why the hell would you want to disable it?
            // it makes no sense, you are always 50ms behind, because of position interpolation
            // same applied to minecraft
            // want more fps? flexing? enable exper*imental f|p|s.
            // want to benchmark, yes. understandable. search in the config and set it to 0
            // if you want to compare this with minecraft? not needed.
            field = value
            applySwapInterval()
        }

    /** See [end]; Wayland does not tear unless asked to, which neither Mesa nor NVIDIA does for EGL. */
    private fun applySwapInterval() = glfwSwapInterval(if (wayland == null) swapInterval else 0)

    override var title: String = RunConfiguration.APPLICATION_NAME
        set(value) {
            if (field == value) {
                return
            }
            glfwSetWindowTitle(window, value)
            field = value
        }

    override fun init(profile: RenderingProfile, initialSize: Vec2i) {
        initLatch.await() // wait for async glfw init
        initFailure?.let { throw unavailable(it) }
        glfwDefaultWindowHints()
        if (context.profile.advanced.preferQuads) {
            // yes, this is dirty. We can only use a geometry shader in 3.3+, but in 3.3+ we can not use GL_QUAD.
            // we can still bind it to a lower version and use features that need a more recent version of opengl.
            // most drivers allow us to do this, but not all (e.g. mesa). TODO: crash then
            setOpenGLVersion(3, 0, false)
        } else {
            setOpenGLVersion(3, 3, true)
        }
        glfwWindowHint(GLFW_VISIBLE, false.glfw)
        if (PlatformInfo.OS != OSTypes.MAC) {
            // Somehow apple does not like the value 0. Setting it to GLFW_DONT_CARE does not help. See https://github.com/360900/LibreBlock/issues/40
            glfwWindowHint(GLFW_ALPHA_BITS, 0)
            glfwWindowHint(GLFW_DEPTH_BITS, 0)
            glfwWindowHint(GLFW_STENCIL_BITS, 0)
        }


        when (PlatformInfo.OS) {
            OSTypes.MAC -> {
                glfwWindowHint(GLFW_COCOA_RETINA_FRAMEBUFFER, true.glfw)
                glfwWindowHintString(GLFW_COCOA_FRAME_NAME, "LibreBlock")
            }

            OSTypes.LINUX -> {
                glfwWindowHintString(GLFW_X11_CLASS_NAME, LibreBlock.APP_ID)
                glfwWindowHintString(GLFW_X11_INSTANCE_NAME, "libreblock")
                glfwWindowHintString(GLFW_WAYLAND_APP_ID, LibreBlock.APP_ID)
            }

            else -> {}
        }


        _size = initialSize
        size = initialSize
        windowedSize = WindowStartup.clampSize(size.x, size.y)
        window = glfwCreateWindow(size.x, size.y, RunConfiguration.APPLICATION_NAME, MemoryUtil.NULL, MemoryUtil.NULL)
        if (window == MemoryUtil.NULL) {
            val reason = error()
            try {
                destroy()
            } catch (_: Throwable) {
            }
            throw WindowCreationException(
                "Failed to create the GLFW window. Check the console for details. " +
                    "BEFORE opening any issue check that your GPU supports OpenGL 3.3+ and the most recent drivers are installed!",
                reason,
            )
        }

        log { "Created window (window=$window)" }

        try {
            bind(window)
        } catch (error: WindowCreationException) {
            try {
                destroy()
            } catch (_: Throwable) {
            }
            throw error
        }
        if (glfwGetPlatform() == GLFW_PLATFORM_WAYLAND) openWayland()

        this::size.observeRendering(this) {
            if (_size == size) return@observeRendering
            val scaled = scalePosition(size)
            glfwSetWindowSize(window, scaled.x, scaled.y)
        }
        super.init(profile, initialSize)

        val primaryMonitor = glfwGetPrimaryMonitor()
        if (primaryMonitor != MemoryUtil.NULL) {
            glfwGetVideoMode(primaryMonitor)?.let {
                val scaled = scalePosition(size)
                val x = IntArray(1)
                val y = IntArray(1)
                glfwGetMonitorPos(primaryMonitor, x, y)
                glfwSetWindowPos(window, x[0] + (it.width() - scaled.x) / 2, y[0] + (it.height() - scaled.y) / 2)
            }
        }

        initCallbacks()
        KEY_CODES.keys.forEach(::keyName)
        trackedMonitor = currentMonitor()
        trackedMode = if (trackedMonitor != MemoryUtil.NULL) glfwGetVideoMode(trackedMonitor)?.toVideoMode() else null
        updateModeList(trackedMonitor, System.nanoTime())
        fireSizeEvents()
        onWindowScale(window, getWindowScale())
    }

    /** Without it (an old library) a hidden window stops the game and pasting falls back to GLFW, which waits for the owner. */
    private fun openWayland() {
        try {
            wayland = WaylandClient(GLFWNativeWayland.glfwGetWaylandDisplay(), GLFWNativeWayland.glfwGetWaylandWindow(window), ::onWaylandPointer, ::onWaylandKeyboard, ::onWaylandKey)
        } catch (error: Throwable) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not use Wayland directly: $error" }
        }
    }

    private fun pollDisplayState() {
        if (!created) return
        val monitor = currentMonitor()
        val mode = if (monitor != MemoryUtil.NULL) glfwGetVideoMode(monitor)?.toVideoMode() else null
        val changed = monitor != trackedMonitor || mode != trackedMode
        val now = System.nanoTime()
        if (WindowStartup.pollVideoModes(monitor != trackedMonitor, now - modesPolledAt, watchingVideoModes)) updateModeList(monitor, now)
        if (changed) {
            trackedMonitor = monitor
            trackedMode = mode
            fireSizeEvents()
        }
        followRestored()
        val actual = glfwGetWindowMonitor(window) != MemoryUtil.NULL || windowsBorderless || restoredFullscreen
        if (actual == fullscreenValue) return
        val actualExclusive = actual && glfwGetWindowMonitor(window) != MemoryUtil.NULL
        val options = GameOptionsManager.options
        val next = WindowStartup.reconcileFullscreen(fullscreenValue, options.exclusiveFullscreen.value, actual, actualExclusive) ?: return
        fullscreenValue = next.fullscreen
        if (!actual) {
            windowsBorderless = false
            restoreWindowed() // GLFW ends fullscreen on a removed monitor, at a place and size of its own
            if (glfwGetPlatform() !in ENDING_FULLSCREEN) lostFullscreen = windowedSize
        }
        options.exclusiveFullscreen.set(next.exclusive)
        saveFullscreen()
    }

    private fun updateModeList(monitor: Long, now: Long) {
        modesPolledAt = now
        val modes = if (monitor == MemoryUtil.NULL) emptyList() else WindowStartup.usable(videoModes(monitor))
        modeList = Pair(monitor, modes)
    }

    private fun saveFullscreen() {
        GameOptionsManager.options.fullscreen.set(fullscreenValue)
        GameOptionsManager.save()
        DefaultKeyBindings.refreshVideoSettings(context)
        fireSizeEvents()
    }

    /** Whether the compositor gave fullscreen back with the monitor, or the next F11 would ask for what is there already. Only the size tells. */
    private fun followRestored() {
        val windowed = lostFullscreen ?: return
        restoredFullscreen = _size != windowed && glfwGetWindowMonitor(window) == MemoryUtil.NULL && glfwGetWindowAttrib(window, GLFW_MAXIMIZED) != GLFW_TRUE &&
            findMonitor { _, mode -> WindowStartup.covers(framebufferSize.x, framebufferSize.y, mode) } != MemoryUtil.NULL
        if (!restoredFullscreen || fullscreenValue) return
        log { "Fullscreen is back (window=$window)" }
        windowedSize = windowed
        fullscreenValue = true
        saveFullscreen()
    }

    private fun initCallbacks() {
        glfwSetKeyCallback(window, this::onKeyInput)
        glfwSetMouseButtonCallback(window, this::onMouseKeyInput)

        glfwSetCharCallback(window, this::onCharInput)
        try {
            if (Functions.SetPreeditCallback != MemoryUtil.NULL) glfwSetPreeditCallback(window, this::onPreedit)
        } catch (error: Throwable) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Input method pre-edit unavailable: $error" }
        }
        glfwSetCursorPosCallback(window) { window, x, y -> releasedPointer.position(x, y).let { onMouseMove(window, it.x, it.y) } }

        glfwSetWindowSizeCallback(window, this::onResize)
        glfwSetFramebufferSizeCallback(window, this::onFramebufferResize)
        glfwSetWindowPosCallback(window, this::onMove)
        glfwSetCursorEnterCallback(window, this::onCursorEnter)
        glfwSetDropCallback(window, this::onDrop)

        glfwSetWindowCloseCallback(window, this::onClose)
        glfwSetWindowFocusCallback(window, this::onFocusChange)
        glfwSetWindowIconifyCallback(window, this::onIconify)
        glfwSetScrollCallback(window, this::onScroll)
        glfwSetWindowContentScaleCallback(window, this::onWindowScale)
        glfwSetMonitorCallback { monitor, event ->
            log { "Monitor (monitor=$monitor, event=$event)" }
            trackedMonitor = -1L
            trackedMode = null
        }
    }

    override fun destroy() {
        if (initLatch.count > 0 || initFailure != null) return
        if (created) {
            for (cursor in standardCursors.values) {
                if (cursor != MemoryUtil.NULL) glfwDestroyCursor(cursor)
            }
            standardCursors.clear()
            glfwFreeCallbacks(window)
            glfwSetMonitorCallback(null)?.free()
            wayland?.close()
            wayland = null
            if (sharedContexts.isEmpty()) {
                glfwDestroyWindow(window)
                window = MemoryUtil.NULL
            } else { // a thread still works with one of them: the driver keeps what they share until the process ends
                hide()
            }
        }

        glfwSetErrorCallback(null)?.free()
    }

    override fun close() {
        if (fire(WindowCloseEvent(context, window = this))) {
            return
        }
        forceClose()
    }

    override fun forceClose() {
        if (!created) return
        glfwSetWindowShouldClose(window, true)
    }

    private val sharedContexts = HashSet<Long>()

    override fun createSharedContext(): SharedContext? {
        if (window == MemoryUtil.NULL || PlatformInfo.OS == OSTypes.MAC) return null
        glfwWindowHint(GLFW_VISIBLE, false.glfw)
        val shared = glfwCreateWindow(1, 1, RunConfiguration.APPLICATION_NAME, MemoryUtil.NULL, window)
        if (shared == MemoryUtil.NULL) return null
        sharedContexts += shared
        return object : SharedContext {
            override fun bind() = glfwMakeContextCurrent(shared)
            override fun unbind() = glfwMakeContextCurrent(MemoryUtil.NULL)
            override fun destroy() {
                glfwDestroyWindow(shared)
                sharedContexts -= shared
            }
        }
    }

    override fun begin() = applyTextInput()

    /** The compositor is gone, as after a crash: nothing can be shown again, so the game ends as with a closed window. */
    private fun closeLost() {
        if (!context.state.active) return
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "The display is gone, closing" }
        if (fire(WindowCloseEvent(context, window = this))) context.state = RenderingStates.QUITTING
    }

    override fun end() {
        if (visible) wayland?.frame(swapInterval, refreshRate)
        if (wayland?.lost == true) return
        glfwSwapBuffers(window)
    }

    override fun pollEvents() {
        applyTextInput()
        wayland?.poll(::glfwPollEvents) ?: glfwPollEvents()
        if (wayland?.lost == true) return closeLost()
        releasedPointer.polled()?.let { onMouseMove(window, it.x, it.y) }
        composingKeys?.polled()
        events.flush()
        pollDisplayState()
        val time = System.nanoTime()
        if (time - keymapPoll < KEYMAP_POLL_NANOS || Thread.currentThread() !== context.thread) return
        keymapPoll = time
        keyNames.poll()
    }

    private fun setOpenGLVersion(major: Int, minor: Int, coreProfile: Boolean) {
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, major)
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, minor)
        if (PlatformInfo.OS == OSTypes.MAC) {
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, true.glfw)
        }
        glfwWindowHint(GLFW_OPENGL_PROFILE, if (coreProfile) GLFW_OPENGL_CORE_PROFILE else GLFW_OPENGL_ANY_PROFILE)
    }


    override var systemScale by observed(Vec2f(1.0f))


    private fun getWindowScale(): Vec2f {
        val x = FloatArray(1)
        val y = FloatArray(1)
        glfwGetWindowContentScale(window, x, y)

        return Vec2f(x[0], y[0])
    }

    private fun onWindowScale(window: Long, x: Float, y: Float) = onWindowScale(window, Vec2f(x, y))

    private fun fireSizeEvents() {
        apply {
            val x = IntArray(1)
            val y = IntArray(1)
            glfwGetWindowSize(window, x, y)
            onResize(window, x[0], y[0])
            glfwGetFramebufferSize(window, x, y)
            onFramebufferResize(window, x[0], y[0])
        }
        apply {
            val x = DoubleArray(1)
            val y = DoubleArray(1)
            glfwGetCursorPos(window, x, y)
            onMouseMove(window, x[0], y[0])
        }
    }

    private fun onWindowScale(window: Long, scale: Vec2f) {
        log { "Window scale (window=$window, scale=$scale)" }

        if (window != this.window) return
        if (this.systemScale == scale) return

        this.systemScale = scale
        fireSizeEvents()
    }

    override var focused by observed(true)

    private data class HeldInput(val key: Int, val scancode: Int)

    private val heldInputs = LinkedHashMap<Int, HeldInput>()
    /** Scancodes the library still treats as held after their keyboard went, until a real event or release clears them. */
    private val staleKeys = LinkedHashSet<Int>()
    private val realPressKeys = HashSet<Int>()
    private var keyboardPresent = true
    private var suppressNextChar = false

    private fun isButton(key: Int) = key in GLFW_MOUSE_BUTTON_1..GLFW_MOUSE_BUTTON_LAST

    private fun inputId(key: Int, scancode: Int) = if (key == GLFW_KEY_UNKNOWN) -scancode - 2 else key

    private fun onWaylandPointer(present: Boolean) {
        cursor.pointer(present)
        if (!present) releaseHeld(buttons = true)
    }

    private fun onWaylandKeyboard(present: Boolean) {
        if (present) {
            keyboardPresent = true
            return
        }
        val held = heldInputs.values.filter { !isButton(it.key) }.toList()
        for (input in held) onKeyInput(window, input.key, input.scancode, GLFW_RELEASE, 0)
        for (input in held) staleKeys += input.scancode
        realPressKeys.clear()
        keyboardPresent = false
    }

    private fun onWaylandKey(scancode: Int, pressed: Boolean) {
        if (pressed && scancode in staleKeys) realPressKeys += scancode
    }

    private fun releaseHeld(buttons: Boolean) {
        for (input in heldInputs.values.filter { isButton(it.key) == buttons }.toList()) {
            onKeyInput(window, input.key, input.scancode, GLFW_RELEASE, 0)
        }
    }

    private fun onFocusChange(window: Long, focused: Boolean) {
        log { "Focus (window=$window, focused=$focused)" }
        if (window != this.window) return
        this.focused = focused
        if (cursorMode == CursorModes.DISABLED) releasedPointer.focused()
        if (focused) wayland?.shown() else if (composingKeys?.focusLost() == true || preeditRepeats?.focusLost() == true) fire(PreeditInputEvent(context, null))
    }

    override var iconified by observed(false)

    private fun onIconify(window: Long, iconified: Boolean) {
        log { "Iconify (window=$window, iconified=$iconified)" }
        if (window != this.window) return
        this.iconified = iconified
    }

    private fun onClose(window: Long) {
        log { "Close (window=$window)" }
        if (window != this.window) return
        if (!GameOptionsManager.options.quitShortcuts.value && GlobalHotkeyGuard.isQuitShortcutHeld(PlatformInfo.OS) { context.input.isKeyDown(it) }) {
            glfwSetWindowShouldClose(window, false)
            return
        }
        val cancelled = fire(WindowCloseEvent(context, window = this))

        if (cancelled) {
            glfwSetWindowShouldClose(window, false)
        }
    }

    private fun onMove(window: Long, x: Int, y: Int) {
        if (window != this.window) return
        if (!fullscreen) {
            windowedPos = Vec2i(x, y)
            hasWindowedPos = true
        }
    }

    private fun onCursorEnter(window: Long, entered: Boolean) {
        if (window != this.window) return
        skipMouse = true
        if (entered) fire(MouseEnterEvent(context))
    }

    private fun onDrop(window: Long, count: Int, names: Long) {
        if (window != this.window) return
        context.input.input()
        fire(FileDropEvent.of(context, List(count) { GLFWDropCallback.getName(names, it) }))
    }

    private fun onFramebufferResize(window: Long, width: Int, height: Int) {
        if (window != this.window || width <= 0 || height <= 0) return
        val reportedWidth = WindowStartup.reportedFramebufferWidth(width, windowsBorderless)
        framebufferSize = Vec2i(reportedWidth.coerceAtLeast(1), height)
    }

    private fun onResize(window: Long, width: Int, height: Int) {
        log { "Resize (window=$window, width=$width, height=$height)" }
        if (window != this.window) return

        this._size = Vec2i(width, height)
        if (!fullscreen && !refreshing && width > 0 && height > 0) {
            windowedSize = WindowStartup.clampSize(width, height)
        }

        val reportedWidth = WindowStartup.reportedFramebufferWidth(width, windowsBorderless)
        val nextSize = unscalePosition(Vec2i(reportedWidth, height))
        if (nextSize.x <= 0 || nextSize.y <= 0) return  // windows returns size (0,0) if minimized
        if (this.size == nextSize) return
        this.size = nextSize
        this.skipMouse = true
    }

    private fun onMouseKeyInput(windowId: Long, button: Int, action: Int, modifierKey: Int) {
        onKeyInput(windowId, button, 0, action, modifierKey)
    }

    private fun onKeyInput(window: Long, key: Int, scancode: Int, action: Int, modifierKey: Int) {
        log { "Key input (window=$window, key=$key, char=$scancode, action=$action)" }
        if (window != this.window) return

        val code = KEY_CODE_MAPPING[key] ?: KeyCodes.UNKNOWN
        val button = isButton(key)

        var change = when (action) {
            GLFW_PRESS -> KeyChangeTypes.PRESS
            GLFW_RELEASE -> KeyChangeTypes.RELEASE
            GLFW_REPEAT -> KeyChangeTypes.REPEAT
            else -> {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Unknown glfw action $action" }
                return
            }
        }
        val id = inputId(key, scancode)

        if (!button) {
            if (!keyboardPresent) {
                when (change) {
                    KeyChangeTypes.PRESS, KeyChangeTypes.REPEAT -> {
                        staleKeys += scancode
                        suppressNextChar = true
                        return
                    }
                    KeyChangeTypes.RELEASE -> {
                        staleKeys -= scancode
                        realPressKeys -= scancode
                        return
                    }
                }
            }
            if (scancode in staleKeys) {
                if (change == KeyChangeTypes.REPEAT && scancode !in realPressKeys) {
                    suppressNextChar = true
                    return
                }
                if (change == KeyChangeTypes.REPEAT) change = KeyChangeTypes.PRESS // the library still has the key from before its keyboard went
                staleKeys -= scancode
                realPressKeys -= scancode
            }
        }

        when (change) {
            KeyChangeTypes.PRESS, KeyChangeTypes.REPEAT -> {
                suppressNextChar = false
                heldInputs[id] = HeldInput(key, scancode)
            }
            KeyChangeTypes.RELEASE -> {
                val existed = heldInputs.remove(id) != null
                if (!button) {
                    staleKeys -= scancode
                    realPressKeys -= scancode
                }
                if (!existed) return
            }
        }
        if (change == KeyChangeTypes.PRESS) followRestored() // the monitor may have come back in the same poll
        if (!button && composing(code, change, scancode, modifierKey)) return
        fire(KeyInputEvent(context, code = code, change = change))
    }

    private fun onCharInput(windowId: Long, char: Int) {
        log { "Char input (window=$window, char=${char.toHex()})" }
        if (windowId != window) return
        if (suppressNextChar) {
            suppressNextChar = false
            return
        }
        composingKeys?.char(char)
        preeditRepeats?.char()
        fire(CharInputEvent(context, char = char))
    }

    /** Whether the key belongs to the input method, or waits until that is known. [modifiers] are those of the event: a paste holds back what the input manager knows. */
    private fun composing(code: KeyCodes, change: KeyChangeTypes, scancode: Int, modifiers: Int): Boolean {
        if (change != KeyChangeTypes.RELEASE && ModifierKeys.of(code) == null && preeditRepeats?.key() == true) fire(PreeditInputEvent(context, null))
        val keys = composingKeys ?: return false
        val types = change != KeyChangeTypes.RELEASE && (code == KeyCodes.KEY_SPACE || keyName(code) != null)
        if (textInputAreaRequested == null) return keys.outside(code, change, types)
        return keys.key(code, change, types, modifiers and (GLFW_MOD_CONTROL or GLFW_MOD_ALT or GLFW_MOD_SUPER) != 0) { X11InputMethod.startsSequence(glfwGetX11Display(), scancode) }
    }

    /** A pre-edit update, converted before the window check (spec other/gaps-8 statement 7). */
    private fun onPreedit(windowId: Long, count: Int, string: Long, blockCount: Int, blockSizes: Long, focusedBlock: Int, caret: Int) {
        if (preeditRepeats?.repeated(count, string) == true) return
        val composition = Composition.of(IntArray(count) { MemoryUtil.memGetInt(string + 4L * it) }, IntArray(blockCount) { MemoryUtil.memGetInt(blockSizes + 4L * it) }, focusedBlock, caret)
        preeditRepeats?.handled(count, string)
        if (windowId != window) return
        if (composingKeys?.preedit(composition != null) == true) textInputReset = true
        if (preeditRepeats?.preedit(composition) == false) return
        log { "Pre-edit (window=$window, composition=$composition)" }
        fire(PreeditInputEvent(context, composition))
    }

    private fun onMouseMove(windowId: Long, x: Double, y: Double) {
        log { "Mouse move (window=$window, x=$x, y=$y)" }
        if (windowId != window) return

        val position = Vec2f(unscalePosition(Vec2d(x, y)))
        val previous = this.mouse
        val delta = if (skipMouse) Vec2f.EMPTY else position - previous
        this.mouse = position
        fire(MouseMoveEvent(context, position = position, delta = delta))
        skipMouse = false
    }

    private fun onScroll(window: Long, xOffset: Double, yOffset: Double) {
        log { "Scroll (window=$window, x=$xOffset, y=$yOffset)" }
        if (window != this.window) return
        fire(MouseScrollEvent(context, offset = Vec2f(xOffset.toFloat(), yOffset.toFloat())))
    }

    @Volatile
    private var textInputAreaRequested: TextInputArea? = null
    private var textInputAreaApplied: TextInputArea? = null

    @Volatile
    private var textInputStopped = false
    private var textInputReset = false
    private var textInputFailureLogged = false

    private data class TextInputArea(val x: Int, val y: Int, val width: Int, val height: Int)

    override fun stopTextInput() {
        textInputAreaRequested = null
        textInputStopped = true
    }

    override fun setTextInputArea(x: Int, y: Int, width: Int, height: Int) {
        textInputAreaRequested = TextInputArea(x, y, width, height)
    }

    /** Applies the latest text-input requests on the render thread, which owns the window. */
    private fun applyTextInput() {
        if (Thread.currentThread() !== context.thread || !created || wayland?.lost == true) return
        if (textInputReset) resetPreedit() // not while the input method reports it
        val previous = textInputAreaApplied
        val stopped = textInputStopped
        textInputStopped = false
        val area = textInputAreaRequested
        if (area == previous && (!stopped || area == null)) return
        if (area != null && previous != null && !stopped && textInputMoves?.due(area, preeditRepeats?.shown == true, MonotonicClock.nanos) == false) return
        textInputAreaApplied = area
        if (previous != null && (stopped || area == null)) textInputStatus(false)
        if (area == null) return
        textInputCall {
            if (Functions.SetPreeditCursorRectangle != MemoryUtil.NULL) glfwSetPreeditCursorRectangle(window, area.x, area.y, area.width, area.height)
        }
        if (previous != null && !stopped) return
        textInputStatus(true)
        resetPreedit()
    }

    /** GLFW does nothing here on Wayland: there the composition goes on in the next text field. */
    private fun resetPreedit() {
        textInputReset = false
        textInputCall { if (Functions.ResetPreeditText != MemoryUtil.NULL) glfwResetPreeditText(window) }
    }

    private fun textInputStatus(on: Boolean) = textInputCall {
        // GLFW does not support changing the IME status on X11 or Wayland.
        val platform = glfwGetPlatform()
        if ((platform == GLFW_PLATFORM_WIN32 || platform == GLFW_PLATFORM_COCOA) && Functions.SetIMEStatusCallback != MemoryUtil.NULL) {
            glfwSetInputMode(window, GLFW_IME, on.glfw)
        }
    }

    private inline fun textInputCall(action: () -> Unit) {
        try {
            action()
        } catch (error: Throwable) {
            if (!textInputFailureLogged) {
                textInputFailureLogged = true
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "System text input unavailable: $error" }
            }
        }
    }

    /** See [WaylandClient.named]. */
    private fun namable() = wayland?.named ?: (glfwGetPlatform() != GLFW_PLATFORM_WAYLAND)

    /** Layout names may only be queried on the window thread; other threads get the last names seen there. */
    override fun keyName(code: KeyCodes): String? {
        if (Thread.currentThread() !== context.thread) return keyNames.last(code)
        return keyNames.read(code)
    }

    override fun setIcon(vararg buffers: TextureBuffer) {
        if (PlatformInfo.OS == OSTypes.MAC) {
            return // the window icon can just be set with the TaskBar api. See SystemUtil for more information
        }
        val images = GLFWImage.malloc(buffers.size)
        for ((index, buffer) in buffers.withIndex()) {
            buffer.data.rewind()
            images.get(index).set(buffer.size.x, buffer.size.y, buffer.data)
        }
        glfwSetWindowIcon(window, images) // copies the pixels
        images.free()
    }

    private fun fire(event: RenderEvent): Boolean {
        // It looks like glfwPollEvents is mixing threads
        if (Rendering.currentContext != event.context) {
            events.defer(event)
            return false
        }
        return events.fire(event)
    }

    companion object {
        /** Pixels of a window that have to be on a monitor for a hand to move it. */
        private const val REACHABLE_WIDTH = 100
        /** There GLFW ends fullscreen with its monitor, and nothing brings it back. */
        private val ENDING_FULLSCREEN = intArrayOf(GLFW_PLATFORM_WIN32, GLFW_PLATFORM_COCOA, GLFW_PLATFORM_X11)
        private const val KEYMAP_POLL_NANOS = 250_000_000L
        private val initLatch = SimpleLatch(1)

        @Volatile
        private var initFailure: Throwable? = null

        /** What GLFW says about its last error on this thread. */
        internal fun error(): String? = MemoryStack.stackPush().use { stack ->
            val description = stack.mallocPointer(1)
            if (glfwGetError(description) == GLFW_NO_ERROR) null else MemoryUtil.memUTF8Safe(description[0])
        }

        /** The first use of the graphics context of a new [window], which a broken driver may refuse. */
        internal fun bind(window: Long) {
            error() // of before
            glfwMakeContextCurrent(window)
            if (glfwGetCurrentContext() != window) throw WindowCreationException("Can not open a window: its graphics context can not be used", error())
        }

        /** Ends the start with one line: the reason is the system's, not a fault to report. */
        internal fun unavailable(reason: Throwable) = WindowCreationException("Can not open a window: ${reason.message ?: reason}")

        /** Set while a key is named: a key without a character is an error on Wayland. */
        private var naming = false

        private fun layoutKeyName(key: Int): String? {
            naming = true
            try {
                return glfwGetKeyName(key, 0)
            } finally {
                naming = false
            }
        }

        init {
            if (PlatformInfo.OS == OSTypes.MAC) {
                Configuration.GLFW_LIBRARY_NAME.set("glfw_async")
            }
            DefaultThreadPool += {
                try {
                    log { "Initializing library..." }
                    var reason: String? = null
                    val print = GLFWErrorCallback.createPrint(Log.FATAL_PRINT_STREAM)
                    GLFWErrorCallback.create { error, description ->
                        if (initLatch.count > 0) reason = MemoryUtil.memUTF8Safe(description) else if (GlfwUtil.isFatal(error) && !naming) print.invoke(error, description)
                    }.set()
                    if (PlatformInfo.OS == OSTypes.LINUX) {
                        val platform = GlfwUtil.linuxPlatform(System.getenv())
                        glfwInitHint(GLFW_PLATFORM, platform)
                        // without it the input method shows its text itself and tells nothing
                        if (platform == GLFW_PLATFORM_X11 && ComposingKeys.inputMethod(System.getenv()) && X11InputMethod.hasCallbacks()) glfwInitHint(GLFW_X11_ONTHESPOT, GLFW_TRUE)
                    }
                    check(glfwInit()) { reason ?: "Unable to initialize GLFW" }
                    if (ShutdownWatchdog.enabled && glfwGetPlatform() == GLFW_PLATFORM_X11) DisplayLoss.follow()
                    log { "Initialized library!" }
                } catch (error: Throwable) {
                    initFailure = error
                }
                initLatch.dec()
            }
        }


        inline fun log(builder: () -> Any?) {
            if (!LogOptions.verbose) return
            Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "[GLFW] ${builder.invoke()}" }
        }
    }
}
