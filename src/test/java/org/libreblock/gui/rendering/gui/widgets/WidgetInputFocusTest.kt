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

package org.libreblock.gui.rendering.gui.widgets

import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.input.controls.ScrollInput
import org.junit.jupiter.api.Test
import kotlin.test.*
import java.lang.ref.WeakReference

class WidgetInputFocusTest {

    private class TestLeaf(
        override var rect: Rect,
        override var tabOrderGroup: Int = 0,
        var consumeMousePress: Boolean = true,
        override var visible: Boolean = true,
        override var enabled: Boolean = true,
    ) : WidgetNode {
        private var focused = false
        var pressCount = 0
        var dragCount = 0
        var releaseCount = 0
        var keyPressCount = 0
        override fun isFocused() = focused
        override fun setFocused(focused: Boolean) { this.focused = focused }
        override fun onMousePress(mx: Double, my: Double, button: Int, doubleClick: Boolean): Boolean {
            pressCount++
            return consumeMousePress
        }
        override fun onMouseDrag(mx: Double, my: Double, button: Int, dx: Double, dy: Double): Boolean {
            dragCount++
            return true
        }
        override fun onMouseRelease(mx: Double, my: Double, button: Int): Boolean {
            releaseCount++
            return true
        }
        override fun onKeyPress(event: WidgetKeyEvent): Boolean {
            keyPressCount++
            return false
        }
    }

    @Test
    fun `input model shortcuts and mac control modifier`() {
        assertTrue(WidgetKeys.isSelectAll(WidgetKeys.KC_A, WidgetKeys.MOD_CTRL))
        assertFalse(WidgetKeys.isSelectAll(WidgetKeys.KC_A, WidgetKeys.MOD_CTRL or WidgetKeys.MOD_SHIFT))
        assertFalse(WidgetKeys.isSelectAll(WidgetKeys.KC_A, WidgetKeys.MOD_CTRL or WidgetKeys.MOD_ALT))
        assertTrue(WidgetKeys.isCopy(WidgetKeys.KC_C, WidgetKeys.MOD_CMD, isMac = true))
        assertFalse(WidgetKeys.isCopy(WidgetKeys.KC_C, WidgetKeys.MOD_CTRL, isMac = true))
        assertTrue(WidgetKeys.isPaste(WidgetKeys.KC_V, WidgetKeys.MOD_CTRL))
        assertTrue(WidgetKeys.isCut(WidgetKeys.KC_X, WidgetKeys.MOD_CTRL))
    }

    @Test
    fun `double click window and input type anchor tracking`() {
        var now = 1000L
        val tracker = WidgetInputTracker { now }
        val screen1 = Any()
        val screen2 = Any()

        assertEquals(InputType.NONE, tracker.inputType)
        assertFalse(tracker.isHighlighted(hovered = true, focused = true))

        tracker.onScreenOpened(hadScreenOpen = false)
        assertEquals(InputType.MOUSE, tracker.inputType)
        assertFalse(tracker.cursorHidden)

        // Double click < 250ms on same screen & button
        assertFalse(tracker.checkAndRecordClick(screen1, WidgetKeys.MOUSE_LEFT, consumed = true))
        now = 1249L
        assertTrue(tracker.checkAndRecordClick(screen1, WidgetKeys.MOUSE_LEFT, consumed = true))
        now = 1499L
        assertFalse(tracker.checkAndRecordClick(screen1, WidgetKeys.MOUSE_LEFT, consumed = true))
        now = 1550L
        assertFalse(tracker.checkAndRecordClick(screen2, WidgetKeys.MOUSE_LEFT, consumed = true))
        now = 1600L
        assertFalse(tracker.checkAndRecordClick(screen2, WidgetKeys.MOUSE_RIGHT, consumed = true))

        // Keyboard transitions & 7px Euclidean anchor
        tracker.onMouseMove(100.0, 100.0)
        tracker.onKeyEvent(WidgetKeyEvent(WidgetKeys.SC_DOWN, WidgetKeys.KC_DOWN), screenOpen = true, focusedCapturesText = true)
        assertEquals(InputType.MOUSE, tracker.inputType) // arrows ignored while text captures

        tracker.onKeyEvent(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB, repeat = true), screenOpen = true, focusedCapturesText = true)
        assertEquals(InputType.KEYBOARD_TAB, tracker.inputType) // tab always switches
        assertTrue(tracker.cursorHidden)
        assertTrue(tracker.isHighlighted(hovered = false, focused = true))
        assertFalse(tracker.isHighlighted(hovered = true, focused = false))

        // Move exactly 7 pixels (dist^2 = 49, not > 49) -> stays keyboard
        tracker.onMouseMove(107.0, 100.0)
        assertEquals(InputType.KEYBOARD_TAB, tracker.inputType)
        // Move > 7 pixels (dist^2 = 50 > 49) -> enters mouse
        tracker.onMouseMove(105.0, 105.0)
        assertEquals(InputType.MOUSE, tracker.inputType)
        assertFalse(tracker.cursorHidden)
    }

    @Test
    fun `hover uses outermost scissor and truncates coordinates`() {
        val tracker = WidgetInputTracker()
        tracker.onMouseButton()
        val rect = Rect(10, 10, 20, 20)
        val outer = ScissorRect(0, 0, 25, 25)
        assertTrue(tracker.computeHover(rect, 10.9, 10.9, outer))
        assertTrue(tracker.computeHover(rect, 24.9, 24.9, outer))
        assertFalse(tracker.computeHover(rect, 25.0, 24.9, outer))
        assertFalse(tracker.computeHover(rect, 30.0, 15.0, null))
        tracker.setType(InputType.KEYBOARD_TAB)
        assertFalse(tracker.computeHover(rect, 15.0, 15.0, outer))
    }

    private fun WidgetInputTracker.window(x: Int, y: Int) = WidgetInputTracker.scaleMouse(x.toDouble(), y.toDouble(), 854, 440, 427, 220).let { onMouseMove(it.first, it.second) }

    @Test
    fun `keyboard mode ends beyond 7 GUI pixels from the anchor`() {
        for ((keyboard, moves) in listOf(true to listOf(14 to 0), false to listOf(15 to 0), false to listOf(10 to 10), true to listOf(12 to 0, 0 to 0, 12 to 0))) {
            val tracker = WidgetInputTracker()
            tracker.onScreenOpened(hadScreenOpen = false)
            tracker.window(200, 100)
            tracker.setType(InputType.KEYBOARD_TAB)
            for ((x, y) in moves) tracker.window(200 + x, 100 + y)
            assertEquals(keyboard, tracker.inputType.isKeyboard, "$moves")
        }
    }

    @Test
    fun `further keys keep the anchor, screens, resizes and entering set it`() {
        val tracker = WidgetInputTracker()
        tracker.onScreenOpened(hadScreenOpen = false)
        tracker.onMouseMove(100.0, 100.0)
        tracker.setType(InputType.KEYBOARD_TAB)
        tracker.onMouseMove(106.0, 100.0)
        tracker.setType(InputType.KEYBOARD_ARROW)
        assertEquals(100.0, tracker.anchorX)
        tracker.anchor()
        assertEquals(106.0, tracker.anchorX)
        tracker.onMouseMove(112.0, 100.0)
        assertTrue(tracker.inputType.isKeyboard)

        tracker.onResize(56.0, 50.0)
        assertEquals(56.0, tracker.anchorX)
        tracker.onMouseMove(90.0, 50.0)
        assertTrue(tracker.inputType.isKeyboard)
        assertEquals(90.0, tracker.anchorX)
        tracker.onMouseEnter()
        tracker.onMouseMove(10.0, 10.0)
        assertTrue(tracker.inputType.isKeyboard)
        tracker.onMouseMove(18.0, 10.0)
        assertEquals(InputType.MOUSE, tracker.inputType)
    }

    @Test
    fun `wheel scaling and discrete scroll`() {
        assertEquals(1.0, ScrollInput.wheelSensitivity(0), 1e-9)
        assertEquals(10.0, ScrollInput.wheelSensitivity(100), 1e-9)
        assertEquals(0.01, ScrollInput.wheelSensitivity(-200), 1e-9)
        assertEquals(0.6, ScrollInput.scale(0.3, 2.0, discrete = false), 1e-9)
        assertEquals(2.0, ScrollInput.scale(0.3, 2.0, discrete = true), 1e-9)
        assertEquals(-2.0, ScrollInput.scale(-0.3, 2.0, discrete = true), 1e-9)
    }

    @Test
    fun `focus navigation test vectors`() {
        val a = TestLeaf(Rect(10, 10, 100, 20))
        val b = TestLeaf(Rect(10, 40, 100, 20))
        val c = TestLeaf(Rect(120, 40, 100, 20))
        val screen = WidgetScreen(Rect(0, 0, 400, 300))
        screen.children += listOf(a, b, c)

        // A focused -> Down -> B
        screen.changeFocus(FocusPath.Path(screen, FocusPath.Leaf(a)))
        assertEquals(Rect(10, 30, 100, 1), a.rect.borderStrip(FocusDirection.DOWN))
        screen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_DOWN, WidgetKeys.KC_DOWN))
        assertSame(screen.focusedChild, b)
        assertTrue(b.isFocused())
        assertFalse(a.isFocused())

        // B focused -> Right -> C
        assertEquals(Rect(110, 40, 1, 20), b.rect.borderStrip(FocusDirection.RIGHT))
        screen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_RIGHT, WidgetKeys.KC_RIGHT))
        assertSame(screen.focusedChild, c)

        // C focused -> Up -> fallback (169, 39) to A (59, 29), dist^2 = 12200 -> A
        val strip = c.rect.borderStrip(FocusDirection.UP)
        assertEquals(Pair(169, 39), strip.directionSideCenter(FocusDirection.UP))
        assertEquals(Pair(59, 29), a.rect.opposingEdgeCenter(FocusDirection.UP))
        screen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_UP, WidgetKeys.KC_UP))
        assertSame(screen.focusedChild, a)
    }

    @Test
    fun `tab order groups and wraparound test vectors`() {
        val a = TestLeaf(Rect(0, 0, 10, 10), tabOrderGroup = 0)
        val b = TestLeaf(Rect(0, 20, 10, 10), tabOrderGroup = 1)
        val c = TestLeaf(Rect(0, 40, 10, 10), tabOrderGroup = 0)
        val screen = WidgetScreen()
        screen.children += listOf(a, b, c)

        // C focused -> Tab -> B
        screen.changeFocus(FocusPath.Path(screen, FocusPath.Leaf(c)))
        screen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB))
        assertSame(screen.focusedChild, b)

        // B focused -> Tab -> wraps to A
        screen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB))
        assertSame(screen.focusedChild, a)

        // A focused -> Shift+Tab -> wraps to B
        screen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_TAB, WidgetKeys.KC_TAB, WidgetKeys.MOD_SHIFT))
        assertSame(screen.focusedChild, b)

        // Initial focus in keyboard mode vs mouse mode
        screen.changeFocus(null)
        screen.applyInitialFocus(InputType.MOUSE)
        assertNull(screen.focusedChild)
        screen.applyInitialFocus(InputType.KEYBOARD_TAB)
        assertSame(screen.focusedChild, a)
    }

    @Test
    fun `overlapping mouse press stops at first child and escape closes before widget`() {
        val front = TestLeaf(Rect(0, 0, 50, 50), consumeMousePress = false)
        val back = TestLeaf(Rect(0, 0, 50, 50), consumeMousePress = true)
        var closed = false
        val screen = WidgetScreen(onCloseScreen = { closed = true })
        screen.children += listOf(front, back)

        assertFalse(screen.onMousePress(10.0, 10.0, WidgetKeys.MOUSE_LEFT))
        assertEquals(1, front.pressCount)
        assertEquals(0, back.pressCount)

        screen.changeFocus(FocusPath.Path(screen, FocusPath.Leaf(back)))
        assertTrue(screen.onKeyPress(WidgetKeyEvent(WidgetKeys.SC_ESCAPE, 0)))
        assertTrue(closed)
        assertEquals(0, back.keyPressCount)
    }

    @Test
    fun `cursor shape requests and allow cursor changes option`() {
        val tracker = CursorRequestTracker()
        tracker.beginFrame()
        tracker.request(CursorRequestTracker.buttonCursor(hovered = true, active = false))
        assertEquals(CursorShapes.NOT_ALLOWED, tracker.finishFrame(allowCursorChanges = true))
        assertEquals(CursorShapes.ARROW, tracker.finishFrame(allowCursorChanges = false))

        tracker.beginFrame()
        tracker.request(CursorRequestTracker.scrollBarCursor(overBar = true, canScroll = true, dragging = false))
        assertEquals(CursorShapes.HAND, tracker.finishFrame(true))

        tracker.beginFrame()
        tracker.request(CursorRequestTracker.scrollBarCursor(overBar = true, canScroll = true, dragging = true))
        assertEquals(CursorShapes.VERTICAL_RESIZE, tracker.finishFrame(true))

        tracker.beginFrame()
        tracker.request(CursorRequestTracker.editBoxCursor(hovered = true, editable = true))
        assertEquals(CursorShapes.IBEAM, tracker.finishFrame(true))

        tracker.beginFrame()
        tracker.request(CursorRequestTracker.editBoxCursor(hovered = true, editable = false))
        assertEquals(CursorShapes.NOT_ALLOWED, tracker.finishFrame(true))

        tracker.beginFrame()
        tracker.request(CursorRequestTracker.multiLineEditBoxCursor(hovered = true, focused = false, empty = true))
        assertEquals(CursorShapes.ARROW, tracker.finishFrame(true))

        tracker.beginFrame()
        tracker.request(CursorRequestTracker.editBoxCursor(hovered = true, editable = true))
        tracker.requestClickableText()
        assertEquals(CursorShapes.HAND, tracker.finishFrame(true))
    }

    @Test
    fun `click sound constants`() {
        assertEquals(minecraft("ui.button.click"), WidgetSound.CLICK_SOUND)
        assertEquals(SoundCategories.UI, WidgetSound.CATEGORY)
        assertEquals(0.25f, WidgetSound.VOLUME)
        assertEquals(1.0f, WidgetSound.PITCH)
    }

    @Test
    fun `double click needs an accepted press on the same screen within 250 ms`() {
        var now = 1000L
        val tracker = WidgetInputTracker { now }
        val screen = Any()
        assertFalse(tracker.isDoubleClick(screen, WidgetKeys.MOUSE_LEFT))
        tracker.recordClick(screen, WidgetKeys.MOUSE_LEFT)
        now = 1200L
        assertTrue(tracker.isDoubleClick(screen, WidgetKeys.MOUSE_LEFT))
        assertFalse(tracker.isDoubleClick(Any(), WidgetKeys.MOUSE_LEFT))
        assertFalse(tracker.isDoubleClick(screen, WidgetKeys.MOUSE_RIGHT))
        now = 1250L
        assertFalse(tracker.isDoubleClick(screen, WidgetKeys.MOUSE_LEFT))
    }

    /** Own function: a local of the test would keep the screen itself */
    private fun clickNewScreen(tracker: WidgetInputTracker): WeakReference<Any> {
        val screen = Any()
        tracker.recordClick(screen, WidgetKeys.MOUSE_LEFT)
        assertTrue(tracker.isDoubleClick(screen, WidgetKeys.MOUSE_LEFT))
        return WeakReference(screen)
    }

    @Test
    fun `the last clicked screen is not kept in memory`() {
        val tracker = WidgetInputTracker { 1000L }
        val closed = clickNewScreen(tracker)
        for (attempt in 0 until 50) {
            if (closed.refersTo(null)) break
            System.gc()
            Thread.sleep(10)
        }
        assertTrue(closed.refersTo(null))
    }
}
