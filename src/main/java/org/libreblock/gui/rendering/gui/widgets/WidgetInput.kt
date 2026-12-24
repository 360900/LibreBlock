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

import org.libreblock.config.key.KeyCodes
import java.lang.ref.WeakReference

object WidgetKeys {
    const val SC_ENTER = 40
    const val SC_KP_ENTER = 88
    const val SC_SPACE = 44
    const val SC_ESCAPE = 41
    const val SC_TAB = 43
    const val SC_RIGHT = 79
    const val SC_LEFT = 80
    const val SC_DOWN = 81
    const val SC_UP = 82
    const val SC_1 = 30
    const val SC_9 = 38
    const val SC_0 = 39
    const val SC_KP_1 = 89
    const val SC_KP_9 = 97
    const val SC_KP_0 = 98

    const val KC_ENTER = 13
    const val KC_KP_ENTER = 1073741912
    const val KC_SPACE = 32
    const val KC_TAB = 9
    const val KC_BACKSPACE = 8
    const val KC_DELETE = 127
    const val KC_HOME = 1073741898
    const val KC_END = 1073741901
    const val KC_PAGE_UP = 1073741899
    const val KC_PAGE_DOWN = 1073741902
    const val KC_RIGHT = 1073741903
    const val KC_LEFT = 1073741904
    const val KC_DOWN = 1073741905
    const val KC_UP = 1073741906
    const val KC_A = 97
    const val KC_C = 99
    const val KC_V = 118
    const val KC_X = 120

    const val MOD_SHIFT = 0x0003
    const val MOD_CTRL = 0x00C0
    const val MOD_ALT = 0x0300
    const val MOD_CMD = 0x0C00

    const val MOUSE_LEFT = 1
    const val MOUSE_MIDDLE = 2
    const val MOUSE_RIGHT = 3

    fun isSelection(physical: Int) = physical == SC_ENTER || physical == SC_SPACE || physical == SC_KP_ENTER
    fun isArrowPhysical(physical: Int) = physical in SC_RIGHT..SC_UP

    fun tabDigitIndex(physical: Int): Int? = when (physical) {
        in SC_1..SC_9 -> physical - SC_1
        SC_0 -> 9
        in SC_KP_1..SC_KP_9 -> physical - SC_KP_1
        SC_KP_0 -> 9
        else -> null
    }

    fun hasShift(mods: Int) = (mods and MOD_SHIFT) != 0
    fun hasAlt(mods: Int) = (mods and MOD_ALT) != 0
    fun hasControl(mods: Int, isMac: Boolean = false) = (mods and (if (isMac) MOD_CMD else MOD_CTRL)) != 0

    fun isClipboardShortcut(layout: Int, mods: Int, expected: Int, isMac: Boolean = false) =
        layout == expected && hasControl(mods, isMac) && !hasShift(mods) && !hasAlt(mods)

    fun isSelectAll(layout: Int, mods: Int, isMac: Boolean = false) = isClipboardShortcut(layout, mods, KC_A, isMac)
    fun isCopy(layout: Int, mods: Int, isMac: Boolean = false) = isClipboardShortcut(layout, mods, KC_C, isMac)
    fun isPaste(layout: Int, mods: Int, isMac: Boolean = false) = isClipboardShortcut(layout, mods, KC_V, isMac)
    fun isCut(layout: Int, mods: Int, isMac: Boolean = false) = isClipboardShortcut(layout, mods, KC_X, isMac)

    fun fromKeyCode(code: KeyCodes, mods: Int = 0, repeat: Boolean = false, isMac: Boolean = false, layoutKey: KeyCodes = code): WidgetKeyEvent {
        val physical = when (code) {
            KeyCodes.KEY_ENTER -> SC_ENTER
            KeyCodes.KEY_KP_ENTER -> SC_KP_ENTER
            KeyCodes.KEY_SPACE -> SC_SPACE
            KeyCodes.KEY_ESCAPE -> SC_ESCAPE
            KeyCodes.KEY_TAB -> SC_TAB
            KeyCodes.KEY_RIGHT -> SC_RIGHT
            KeyCodes.KEY_LEFT -> SC_LEFT
            KeyCodes.KEY_DOWN -> SC_DOWN
            KeyCodes.KEY_UP -> SC_UP
            KeyCodes.KEY_1 -> SC_1
            KeyCodes.KEY_2 -> SC_1 + 1
            KeyCodes.KEY_3 -> SC_1 + 2
            KeyCodes.KEY_4 -> SC_1 + 3
            KeyCodes.KEY_5 -> SC_1 + 4
            KeyCodes.KEY_6 -> SC_1 + 5
            KeyCodes.KEY_7 -> SC_1 + 6
            KeyCodes.KEY_8 -> SC_1 + 7
            KeyCodes.KEY_9 -> SC_9
            KeyCodes.KEY_0 -> SC_0
            KeyCodes.KEY_KP_1 -> SC_KP_1
            KeyCodes.KEY_KP_2 -> SC_KP_1 + 1
            KeyCodes.KEY_KP_3 -> SC_KP_1 + 2
            KeyCodes.KEY_KP_4 -> SC_KP_1 + 3
            KeyCodes.KEY_KP_5 -> SC_KP_1 + 4
            KeyCodes.KEY_KP_6 -> SC_KP_1 + 5
            KeyCodes.KEY_KP_7 -> SC_KP_1 + 6
            KeyCodes.KEY_KP_8 -> SC_KP_1 + 7
            KeyCodes.KEY_KP_9 -> SC_KP_9
            KeyCodes.KEY_KP_0 -> SC_KP_0
            else -> 0
        }
        val layout = when (layoutKey) {
            KeyCodes.KEY_ENTER -> KC_ENTER
            KeyCodes.KEY_KP_ENTER -> KC_KP_ENTER
            KeyCodes.KEY_SPACE -> KC_SPACE
            KeyCodes.KEY_TAB -> KC_TAB
            KeyCodes.KEY_BACKSPACE -> KC_BACKSPACE
            KeyCodes.KEY_DELETE -> KC_DELETE
            KeyCodes.KEY_HOME -> KC_HOME
            KeyCodes.KEY_END -> KC_END
            KeyCodes.KEY_PAGE_UP -> KC_PAGE_UP
            KeyCodes.KEY_PAGE_DOWN -> KC_PAGE_DOWN
            KeyCodes.KEY_RIGHT -> KC_RIGHT
            KeyCodes.KEY_LEFT -> KC_LEFT
            KeyCodes.KEY_DOWN -> KC_DOWN
            KeyCodes.KEY_UP -> KC_UP
            KeyCodes.KEY_A -> KC_A
            KeyCodes.KEY_C -> KC_C
            KeyCodes.KEY_V -> KC_V
            KeyCodes.KEY_X -> KC_X
            else -> 0
        }
        return WidgetKeyEvent(physical, layout, mods, repeat, isMac)
    }
}

data class WidgetKeyEvent(
    val physical: Int,
    val layout: Int,
    val mods: Int = 0,
    val repeat: Boolean = false,
    val isMac: Boolean = false,
) {
    val shift get() = WidgetKeys.hasShift(mods)
    val alt get() = WidgetKeys.hasAlt(mods)
    val control get() = WidgetKeys.hasControl(mods, isMac)
    val isSelection get() = WidgetKeys.isSelection(physical)
    val isSelectAll get() = WidgetKeys.isSelectAll(layout, mods, isMac)
    val isCopy get() = WidgetKeys.isCopy(layout, mods, isMac)
    val isPaste get() = WidgetKeys.isPaste(layout, mods, isMac)
    val isCut get() = WidgetKeys.isCut(layout, mods, isMac)
}

enum class InputType {
    NONE,
    MOUSE,
    KEYBOARD_ARROW,
    KEYBOARD_TAB,
    KEYBOARD_SELECTION;

    val isKeyboard get() = this == KEYBOARD_ARROW || this == KEYBOARD_TAB || this == KEYBOARD_SELECTION
}

data class ScissorRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun contains(x: Int, y: Int) = x >= left && x < right && y >= top && y < bottom
}

class WidgetInputTracker(
    var clockMs: () -> Long = System::currentTimeMillis,
) {
    var inputType: InputType = InputType.NONE
        private set
    var cursorHidden: Boolean = false
        private set
    var anchorX: Double = 0.0
        private set
    var anchorY: Double = 0.0
        private set
    var mouseX: Double = 0.0
        private set
    var mouseY: Double = 0.0
        private set

    /** The next movement sets the anchor instead of being measured against it. */
    private var anchorPending = false

    /** A mouse button was released under the reload overlay: the screen missed it, and motion drags nothing until the next press. */
    var releaseMissed = false
        private set

    private var lastClickMs: Long = Long.MIN_VALUE
    /** Weak: a closed screen can hold a whole world */
    private var lastClickScreen = WeakReference<Any>(null)
    private var lastClickButton: Int = -1

    fun setType(type: InputType) {
        if (type.isKeyboard && !inputType.isKeyboard) {
            cursorHidden = true
            anchor()
        } else if (type == InputType.MOUSE) {
            cursorHidden = false
        }
        inputType = type
    }

    /** A screen opens: the distance that ends a keyboard mode counts from the resting pointer. */
    fun anchor() {
        anchorX = mouseX
        anchorY = mouseY
    }

    /** The GUI size changed, which moves the resting pointer to ([guiX], [guiY]). */
    fun onResize(guiX: Double, guiY: Double) {
        mouseX = guiX
        mouseY = guiY
        anchor()
        anchorPending = true
    }

    fun onMouseEnter() {
        anchorPending = true
    }

    fun onScreenOpened(hadScreenOpen: Boolean) {
        if (!hadScreenOpen) setType(InputType.MOUSE)
    }

    fun onKeyEvent(event: WidgetKeyEvent, screenOpen: Boolean, focusedCapturesText: Boolean) {
        if (!screenOpen) return
        if (event.physical == WidgetKeys.SC_TAB) {
            setType(InputType.KEYBOARD_TAB)
            return
        }
        if (event.repeat || focusedCapturesText) return
        when {
            WidgetKeys.isSelection(event.physical) -> setType(InputType.KEYBOARD_SELECTION)
            WidgetKeys.isArrowPhysical(event.physical) -> setType(InputType.KEYBOARD_ARROW)
        }
    }

    fun onMouseButton() = setType(InputType.MOUSE)

    /** A mouse button changed under the reload overlay, which the screen does not see. */
    fun onHiddenButton(pressed: Boolean, screenOpen: Boolean) {
        releaseMissed = !pressed
        if (screenOpen) onMouseButton()
    }

    fun onButtonPressed() {
        releaseMissed = false
    }

    fun onMouseWheel() = setType(InputType.MOUSE)

    fun onMouseMove(guiX: Double, guiY: Double, grabbed: Boolean = false) {
        mouseX = guiX
        mouseY = guiY
        if (anchorPending) {
            anchorPending = false
            anchor()
        }
        if (inputType != InputType.MOUSE && !grabbed) {
            val dx = guiX - anchorX
            val dy = guiY - anchorY
            if (dx * dx + dy * dy > ANCHOR_RADIUS_SQ) setType(InputType.MOUSE)
        }
    }

    fun checkAndRecordClick(screen: Any, button: Int, consumed: Boolean): Boolean {
        val isDouble = isDoubleClick(screen, button)
        if (consumed) recordClick(screen, button)
        return isDouble
    }

    /** A press less than 250 ms after the last accepted press on the same screen with the same button (ui/controls statement 20). */
    fun isDoubleClick(screen: Any, button: Int) = lastClickScreen.refersTo(screen) && lastClickButton == button && (clockMs() - lastClickMs) < DOUBLE_CLICK_WINDOW_MS

    fun recordClick(screen: Any, button: Int) {
        lastClickMs = clockMs()
        lastClickScreen = WeakReference(screen)
        lastClickButton = button
    }

    fun isHighlighted(hovered: Boolean, focused: Boolean): Boolean = when (inputType) {
        InputType.MOUSE -> hovered
        InputType.NONE -> false
        else -> focused
    }

    fun computeHover(rect: Rect, mouseX: Double, mouseY: Double, outermostScissor: ScissorRect? = null): Boolean {
        if (inputType != InputType.MOUSE) return false
        val ix = mouseX.toInt()
        val iy = mouseY.toInt()
        if (outermostScissor != null && !outermostScissor.contains(ix, iy)) return false
        return ix >= rect.x && ix < rect.x + rect.width && iy >= rect.y && iy < rect.y + rect.height
    }

    companion object {
        const val DOUBLE_CLICK_WINDOW_MS = 250L
        const val ANCHOR_RADIUS_SQ = 49.0

        fun scaleMouse(cursorX: Double, cursorY: Double, screenWidth: Int, screenHeight: Int, guiWidth: Int, guiHeight: Int): Pair<Double, Double> {
            val sx = if (screenWidth > 0) cursorX * guiWidth / screenWidth else cursorX
            val sy = if (screenHeight > 0) cursorY * guiHeight / screenHeight else cursorY
            return Pair(sx, sy)
        }
    }
}
