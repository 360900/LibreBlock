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

import org.libreblock.LibreBlock
import org.libreblock.gui.rendering.system.window.glfw.PointerCursor
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibC
import org.libreblock.gui.rendering.system.window.glfw.wayland.LibWayland
import org.libreblock.gui.rendering.system.window.glfw.wayland.WaylandClient
import org.lwjgl.glfw.GLFW.*
import org.lwjgl.glfw.GLFWErrorCallback
import org.lwjgl.glfw.GLFWNativeWayland
import org.lwjgl.system.MemoryUtil
import java.awt.Component
import java.awt.Dimension
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.ActionEvent
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import java.util.concurrent.ConcurrentLinkedQueue
import javax.swing.JButton
import javax.swing.JScrollBar
import javax.swing.JTextArea
import javax.swing.KeyStroke
import javax.swing.SwingUtilities

/** The crash window in a session with Wayland alone: Java paints the panel into a picture, GLFW shows it and brings the input. */
internal class GlfwReportWindow(
    private val content: WindowContent,
    report: String,
    private val texts: WindowTexts,
    /** The time until which the window has to be there, as [System.nanoTime] */
    private val end: Long,
) : ReportWindow.Actions(content) {
    private val panel = ReportPanel(content, report, this, texts = texts)
    private var window = 0L
    private var wayland: WaylandClient? = null
    private var clip: WindowClipboard? = null
    private var closing = false
    private var dirty = true
    private var width = 0
    private var height = 0
    private var x = 0
    private var y = 0
    private var modifiers = 0
    /** Where the button of the mouse went down: it gets all of the mouse until the button is up */
    private var pressed: Component? = null
    private var dragged = false
    private var hovered: Component? = null
    private var image: BufferedImage? = null
    private var copied = false
    /** What is to be done between two calls of GLFW: within its callbacks it can not be asked for more events. */
    private val tasks = ConcurrentLinkedQueue<() -> Unit>()
    private var wake = -1
    private val keysDown = mutableSetOf<Int>()

    override fun copy(text: String) {
        (clip ?: throw IllegalStateException("there is no clipboard")).copy(text)
        copied = true
    }

    override fun close() {
        closing = true
    }

    @Synchronized
    override fun later(action: () -> Unit) {
        if (wake < 0) return
        tasks += {
            action()
            dirty = true
        }
        LibC.signalEvent(wake)
    }

    @Synchronized
    private fun stopWaiting() {
        LibC.close(wake)
        wake = -1
    }

    override fun resize() {
        val least = panel.least()
        val wanted = panel.wanted()
        glfwSetWindowSizeLimits(window, least.width, least.height, GLFW_DONT_CARE, GLFW_DONT_CARE)
        if (glfwGetWindowAttrib(window, GLFW_MAXIMIZED) == GLFW_FALSE) {
            val larger = panel.open
            glfwSetWindowSize(window, if (larger) maxOf(wanted.width, width) else wanted.width, if (larger) maxOf(wanted.height, height) else wanted.height)
        }
        dirty = true
    }

    /** Shows the window until it is closed, then ends the process. */
    fun run() {
        GLFWErrorCallback.createPrint(System.err).set()
        check(glfwInit()) { "GLFW does not start" }
        val picture = open()
        val display = GLFWNativeWayland.glfwGetWaylandDisplay()
        wake = LibC.event()
        try {
            clip = WindowClipboard(display, ::poll)
        } catch (error: Throwable) {
            System.err.println("No clipboard: $error")
        }
        val pointer = follow()
        listen()
        val hand = glfwCreateStandardCursor(GLFW_POINTING_HAND_CURSOR)
        val beam = glfwCreateStandardCursor(GLFW_IBEAM_CURSOR)
        var shown = false
        var drawn = false
        while (!closing) {
            if (dirty) {
                dirty = false
                val image = paint()
                if (image != null) try {
                    picture.show(image)
                    if (!shown) {
                        drawn = picture.confirm()
                        if (!drawn) System.err.println("The compositor did not say that it drew the window")
                        ReportWindow.shown(drawn)
                    }
                    shown = true
                } catch (error: Throwable) {
                    if (!shown) throw error // there is no window: the client has to know
                    System.err.println("The window keeps its last picture: $error")
                }
                pointer.shape = when (hovered) {
                    is JButton -> hand
                    is JTextArea -> if (hovered in panel.stops) beam else MemoryUtil.NULL
                    else -> MemoryUtil.NULL
                }
            }
            LibC.clearEvent(wake)
            poll(0L)
            while (wayland?.lost != true) (tasks.poll() ?: break)() // they call GLFW, and one that copies polls
            if (wayland?.lost == true) return lost(shown)
            if (shown && picture.drawn() && !drawn) {
                drawn = true
                WindowProcess.shown()
            }
            // GLFW needs polls for key repeat. After a socket wakeup, leave time between polls: KWin's text input can keep the socket readable.
            if (!dirty && !closing && (keysDown.isNotEmpty() || LibWayland.awaitInput(display, wake))) Thread.sleep(POLL_MS)
        }
        stopWaiting()
        glfwHideWindow(window)
        val stays = WindowProcess.close(content, copied)
        // the process may stay for the clipboard
        image = null
        wayland?.close()
        wayland = null
        picture.close()
        glfwDestroyWindow(window)
        if (stays) clip?.hold(WindowProcess.LINGER_MS)
        glfwTerminate()
        WindowFont.delete()
        Runtime.getRuntime().halt(0) // nothing is left to save, and the threads of the driver do not matter
    }

    /** The compositor is gone, and the window with it. GLFW must not be called any more: it can look for events for ever. */
    private fun lost(shown: Boolean) {
        check(shown) { "The compositor is gone" }
        System.err.println("The compositor is gone")
        WindowProcess.closed()
        WindowProcess.exit()
    }

    private fun open(): WindowPicture {
        glfwDefaultWindowHints()
        glfwWindowHint(GLFW_CLIENT_API, GLFW_NO_API)
        glfwWindowHint(GLFW_SCALE_TO_MONITOR, GLFW_TRUE)
        glfwWindowHintString(GLFW_WAYLAND_APP_ID, LibreBlock.APP_ID)
        panel.space = screen()
        val size = panel.wanted()
        window = glfwCreateWindow(size.width, size.height, texts[WindowContent.TITLE], MemoryUtil.NULL, MemoryUtil.NULL)
        check(window != MemoryUtil.NULL) { "GLFW does not open a window" }
        val least = panel.least()
        glfwSetWindowSizeLimits(window, least.width, least.height, GLFW_DONT_CARE, GLFW_DONT_CARE)
        return WindowPicture(GLFWNativeWayland.glfwGetWaylandDisplay(), GLFWNativeWayland.glfwGetWaylandWindow(window), WindowProcess.left(end))
    }

    /** The size of the smallest screen: the compositor does not tell on which one the window opens. */
    private fun screen(): Dimension {
        val (x, y, width, height) = List(4) { IntArray(1) }
        val screen = Dimension(Int.MAX_VALUE, Int.MAX_VALUE)
        val monitors = glfwGetMonitors() ?: return screen
        for (index in 0 until monitors.limit()) {
            glfwGetMonitorWorkarea(monitors[index], x, y, width, height)
            if (width[0] > 0) screen.width = minOf(screen.width, width[0])
            if (height[0] > 0) screen.height = minOf(screen.height, height[0])
        }
        return screen
    }

    /** GLFW fails when it sets a cursor after the only mouse was unplugged on Wayland, see [PointerCursor]. */
    private fun follow(): PointerCursor {
        val cursor = PointerCursor({}, { glfwSetCursor(window, it) })
        if (glfwGetPlatform() == GLFW_PLATFORM_WAYLAND) try {
            wayland = WaylandClient(
                GLFWNativeWayland.glfwGetWaylandDisplay(), GLFWNativeWayland.glfwGetWaylandWindow(window), cursor::pointer,
                keyboard = { if (!it) keysDown.clear() },
            )
        } catch (error: Throwable) {
            System.err.println("Can not follow the pointer: $error")
        }
        return cursor
    }

    private fun poll(pause: Long) {
        wayland?.poll(::glfwPollEvents) ?: glfwPollEvents()
        clip?.events()
        if (pause > 0L) Thread.sleep(pause)
    }

    private fun listen() {
        glfwSetWindowCloseCallback(window) { close() }
        glfwSetWindowRefreshCallback(window) { dirty = true }
        glfwSetFramebufferSizeCallback(window) { _, _, _ -> dirty = true }
        glfwSetCursorPosCallback(window) { _, x, y -> tasks += { move(x.toInt(), y.toInt()) } }
        glfwSetCursorEnterCallback(window) { _, inside -> tasks += { if (!inside && pressed == null) hover(null) } }
        glfwSetMouseButtonCallback(window) { _, button, action, mods ->
            tasks += {
                modifiers = modifiers(mods)
                if (button == GLFW_MOUSE_BUTTON_LEFT) if (action == GLFW_PRESS) press() else release()
            }
        }
        glfwSetScrollCallback(window) { _, x, y -> tasks += { scroll(x, y) } }
        glfwSetWindowFocusCallback(window) { _, focused -> if (!focused) keysDown.clear() }
        glfwSetKeyCallback(window) { _, key, scancode, action, mods ->
            if (action == GLFW_PRESS) keysDown += scancode
            if (action == GLFW_RELEASE) keysDown -= scancode else tasks += { key(key, mods) }
        }
    }

    // region drawing

    /** The panel at the size of the window, with as many pixels as the screen has for it; null without a size. */
    private fun paint(): BufferedImage? {
        val a = IntArray(1)
        val b = IntArray(1)
        glfwGetFramebufferSize(window, a, b)
        val pixelWidth = a[0]
        val pixelHeight = b[0]
        glfwGetWindowSize(window, a, b)
        width = a[0]
        height = b[0]
        if (width <= 0 || height <= 0 || pixelWidth <= 0 || pixelHeight <= 0) return null
        val image = image?.takeIf { it.width == pixelWidth && it.height == pixelHeight }
            ?: BufferedImage(pixelWidth, pixelHeight, BufferedImage.TYPE_INT_RGB).also { image = it }
        panel.setSize(width, height)
        ReportPanel.layout(panel)
        val graphics = image.createGraphics()
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        graphics.scale(pixelWidth / width.toDouble(), pixelHeight / height.toDouble())
        panel.paint(graphics)
        graphics.dispose()
        return image
    }

    // endregion

    // region mouse

    private fun modifiers(mods: Int): Int {
        var modifiers = 0
        if (mods and GLFW_MOD_SHIFT != 0) modifiers = modifiers or InputEvent.SHIFT_DOWN_MASK
        if (mods and (GLFW_MOD_CONTROL or GLFW_MOD_SUPER) != 0) modifiers = modifiers or InputEvent.CTRL_DOWN_MASK
        return modifiers
    }

    private fun under(): Component? = SwingUtilities.getDeepestComponentAt(panel, x, y)

    private fun send(component: Component, id: Int, clicks: Int = 0) {
        val down = if (id == MouseEvent.MOUSE_PRESSED || id == MouseEvent.MOUSE_DRAGGED) InputEvent.BUTTON1_DOWN_MASK else 0
        val button = if (id in BUTTON_EVENTS) MouseEvent.BUTTON1 else MouseEvent.NOBUTTON
        val point = SwingUtilities.convertPoint(panel, x, y, component)
        component.dispatchEvent(MouseEvent(component, id, System.currentTimeMillis(), modifiers or down, point.x, point.y, clicks, false, button))
        dirty = true
    }

    private fun hover(component: Component?) {
        if (component === hovered) return
        hovered?.let { send(it, MouseEvent.MOUSE_EXITED) }
        hovered = component
        component?.let { send(it, MouseEvent.MOUSE_ENTERED) }
    }

    private fun move(x: Int, y: Int) {
        this.x = x
        this.y = y
        val pressed = pressed
        if (pressed == null) {
            hover(under())
            hovered?.takeIf { it is JScrollBar }?.let { send(it, MouseEvent.MOUSE_MOVED) }
            return
        }
        dragged = true
        if (pressed is JButton) hover(under())
        send(pressed, MouseEvent.MOUSE_DRAGGED)
        if (pressed === panel.details) panel.details.scrollRectToVisible(Rectangle(SwingUtilities.convertPoint(panel, x, y, pressed), Dimension(1, 1)))
    }

    private var lastPress = 0L
    private var presses = 0

    private fun press() {
        val component = under() ?: return
        val now = System.nanoTime()
        presses = if (now - lastPress < 400_000_000L) presses + 1 else 1
        lastPress = now
        pressed = component
        dragged = false
        if (component in panel.stops) focus(component)
        send(component, MouseEvent.MOUSE_PRESSED, presses)
    }

    private fun release() {
        val component = pressed ?: return
        pressed = null
        send(component, MouseEvent.MOUSE_RELEASED, presses)
        if (!dragged) send(component, MouseEvent.MOUSE_CLICKED, presses)
        hover(under())
    }

    private fun scroll(x: Double, y: Double) {
        val sideways = modifiers and InputEvent.SHIFT_DOWN_MASK != 0
        if (!panel.open) return
        move(panel.scroll.horizontalScrollBar, if (sideways) y else x)
        if (!sideways) move(panel.scroll.verticalScrollBar, y)
    }

    private fun move(bar: JScrollBar, lines: Double) {
        if (lines == 0.0) return
        bar.value -= Math.round(lines * 3 * bar.unitIncrement).toInt()
        dirty = true
    }

    // endregion

    // region keyboard

    private fun focus(component: Component) {
        panel.focused = component
        for (field in listOf(panel.details, panel.address)) {
            field.caret.isVisible = component === field
            field.caret.isSelectionVisible = true
        }
        dirty = true
    }

    private fun next(step: Int) {
        val policy = panel.focusTraversalPolicy
        val focused = panel.focused ?: panel
        focus(if (step > 0) policy.getComponentAfter(panel, focused) else policy.getComponentBefore(panel, focused))
    }

    private fun key(key: Int, mods: Int) {
        modifiers = modifiers(mods)
        val control = modifiers and InputEvent.CTRL_DOWN_MASK != 0
        when (key) {
            GLFW_KEY_ESCAPE -> close()
            GLFW_KEY_TAB -> next(if (mods and GLFW_MOD_SHIFT != 0) -1 else 1)
            GLFW_KEY_ENTER, GLFW_KEY_KP_ENTER -> (panel.focused as? JButton)?.doClick(0)
            GLFW_KEY_SPACE -> (panel.focused as? JButton)?.doClick(0)
            else -> when {
                control && letter(key) == "c" -> panel.copySelection(panel.focused as? JTextArea ?: panel.details)
                control && letter(key) == "a" -> (panel.focused as? JTextArea ?: panel.details.takeIf { panel.open })?.let { focus(it); it.selectAll() }
                else -> KEYS[key]?.let { edit(it) }
            }
        }
        dirty = true
    }

    /** The letter that [key] types in the layout of the user; only asked together with a modifier, which GLFW knows from its keymap */
    private fun letter(key: Int) = glfwGetKeyName(key, 0)?.lowercase()

    /** Moves the caret and the selection, as the text area does it by itself in a window of Swing. */
    private fun edit(code: Int) {
        val field = panel.focused as? JTextArea ?: return
        val name = field.inputMap.get(KeyStroke.getKeyStroke(code, modifiers)) ?: return
        field.actionMap.get(name)?.actionPerformed(ActionEvent(field, ActionEvent.ACTION_PERFORMED, null))
        field.scrollRectToVisible(field.modelToView2D(field.caretPosition)?.bounds ?: return)
    }

    // endregion

    private companion object {
        const val POLL_MS = 10L
        val BUTTON_EVENTS = setOf(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED)
        val KEYS = mapOf(
            GLFW_KEY_UP to KeyEvent.VK_UP,
            GLFW_KEY_DOWN to KeyEvent.VK_DOWN,
            GLFW_KEY_LEFT to KeyEvent.VK_LEFT,
            GLFW_KEY_RIGHT to KeyEvent.VK_RIGHT,
            GLFW_KEY_PAGE_UP to KeyEvent.VK_PAGE_UP,
            GLFW_KEY_PAGE_DOWN to KeyEvent.VK_PAGE_DOWN,
            GLFW_KEY_HOME to KeyEvent.VK_HOME,
            GLFW_KEY_END to KeyEvent.VK_END,
        )
    }
}
