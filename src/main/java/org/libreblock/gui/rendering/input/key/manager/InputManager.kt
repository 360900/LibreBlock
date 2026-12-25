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

package org.libreblock.gui.rendering.input.key.manager

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.enums.BitEnumSet
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.FileDropEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.events.input.MouseScrollEvent
import org.libreblock.gui.rendering.frame.LostFocusPause
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.input.key.DefaultKeyBindings
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugChartsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugCrash
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugOverlayToggle
import org.libreblock.gui.rendering.gui.widgets.WidgetInputTracker
import org.libreblock.gui.rendering.input.CameraInput
import org.libreblock.gui.rendering.input.PendingPaste
import org.libreblock.gui.rendering.input.interaction.InteractionManagerKeys
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.input.controls.ScrollInput
import org.libreblock.modding.EventPriorities
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.util.MonotonicClock
import java.util.*
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class InputManager(
    val context: RenderContext,
) {
    private var time = now()
    private var ctrlRightClick = false
    lateinit var cameraInput: CameraInput
    val bindings = BindingsManager(this)
    val handler = InputHandlerManager(this)
    val pendingPaste = PendingPaste({ MonotonicClock.millis }) { handler.handler?.let { context.renderer[GUIRenderer]?.gui?.elementOrder?.firstOrNull() ?: it } }
    lateinit var interaction: InteractionManagerKeys


    private val pressed: BitEnumSet<KeyCodes> = KeyCodes.set()
    private val times: EnumMap<KeyCodes, ValueTimeMark> = EnumMap(KeyCodes::class.java)
    private var pressOrder: EnumMap<KeyCodes, Long>? = null
    private var pressSequence = 0L

    var mousePosition: Vec2f = Vec2f.EMPTY
        private set
    var lastKeybindSelectionMs = 0L
    var lastKeyCode: KeyCodes = KeyCodes.UNKNOWN
        private set

    private val focusPause = LostFocusPause()

    /** A mouse button was pressed and none released since: pointer motion drags with it. Like [pointerMoved] as of the arrival of the events, also of those a paste holds back. */
    private var dragging = false
    private var pointerMoved = false

    /** A debug action ran while the debug modifier (F3) was held since it was pressed */
    var debugModifierUsed = false

    /** Set by a global key that handled the current press, which then reaches nothing else. */
    var globalKeyHandled = false

    /** Not saved and kept across worlds, so it resets only at launch. */
    var smoothCamera = false

    private val debugOverlay = DebugOverlayToggle()
    var onDebugOverlayToggle: (() -> Unit)? = null

    /** The F3 + C crash hold, updated first by every key event */
    val debugCrash = DebugCrash(this)

    val activity = InputActivity()

    private var debugActionRan = false

    /** Called after each key that ran debug actions, once all its actions ran. */
    private var debugActionsListeners: MutableSet<() -> Unit>? = null

    fun markDebugUsed() {
        debugModifierUsed = true
        debugActionRan = true
        debugOverlay.markChord()
    }

    /** A started crash hold marks F3 as used as a modifier when it is also the overlay key; it is no debug action. */
    private fun markCrashHold() {
        if (bindings.debugModifierKey() != bindings.debugOverlayKey()) return
        debugModifierUsed = true
        debugOverlay.markChord()
    }

    /** Calls [listener] after each key that ran debug actions, until [removeDebugActionsListener]; adding it again has no effect. */
    fun addDebugActionsListener(listener: () -> Unit) {
        val listeners = debugActionsListeners ?: LinkedHashSet<() -> Unit>().also { debugActionsListeners = it }
        listeners += listener
    }

    fun removeDebugActionsListener(listener: () -> Unit) {
        debugActionsListeners?.remove(listener)
    }

    private fun notifyDebugActions() {
        if (!debugActionRan) return
        debugActionRan = false
        for (listener in debugActionsListeners?.toTypedArray() ?: return) listener()
    }

    fun isDebugModifierDown() = bindings.isDebugModifierDown()

    fun isDebugModifierKey(code: KeyCodes) = bindings.isDebugModifierKey(code)

    private val overlayShown get() = context.overlayActive

    fun init() {
        context.events.listen<CharInputEvent> { event -> pendingPaste.input(closed = ::clearComposition) { onChar(event.char) } }
        context.events.listen<KeyInputEvent> { event ->
            val release = event.change == KeyChangeTypes.RELEASE
            if (MouseButtons[event.code] != null) dragging = !release
            if (event.code == KeyCodes.KEY_ESCAPE && !release) pendingPaste.cancel()
            pendingPaste.input(release, closed = { pressed += event.code }) { onKey(event.code, event.change) }
        }
        context.events.listen<MouseScrollEvent>(priority = EventPriorities.LOW) { event -> pendingPaste.input { scroll(event.offset) } }
        context.events.listen<MouseMoveEvent> {
            val delta = if (context.window.focused) it.delta else Vec2f.EMPTY
            if (delta.x != 0.0f || delta.y != 0.0f) pointerMoved = true
            pendingPaste.move(delta, it.position, ::onMouse)
        }
        context.events.listen<FileDropEvent> { input() }
    }

    fun initPlay() {
        cameraInput = CameraInput(context, context.camera.matrix)
        interaction = InteractionManagerKeys(this, context.requireSession().camera.interactions)
        interaction.register()
        cameraInput.init()
    }

    fun unloadPlay() {
        pressed.clear()
        times.clear()
        pressOrder?.clear()
        // both reach the session (camera matrix, interactions), the manager outlives it
        this::cameraInput.forceSet(unsafeNull())
        this::interaction.forceSet(unsafeNull())
    }

    fun clear() {
        times.clear()
        pressOrder?.clear()
        bindings.clear()
    }

    private fun onMouse(delta: Vec2f, position: Vec2f) {
        this.mousePosition = position
        if (delta.x != 0.0f || delta.y != 0.0f) input()
        if (overlayShown) {
            if (context.session != null) cameraInput.move(delta)
            if (handler.handler != null) context.renderer[GUIRenderer]?.onMouseMove(position)
            return
        }
        if (handler.onMouse(position)) return
        if (context.session == null) return
        cameraInput.move(delta)
    }

    private fun mouseButton(code: KeyCodes, change: KeyChangeTypes): KeyCodes {
        if (code != KeyCodes.MOUSE_BUTTON_LEFT) return code
        val right = when (change) {
            KeyChangeTypes.PRESS -> OptionsSpec.ctrlClickEmulatesRightClick(GameOptionsManager.options.ctrlClickEmulatesRightClick.value, PlatformInfo.OS == OSTypes.MAC, isKeyDown(ModifierKeys.CONTROL)).also { ctrlRightClick = it }
            KeyChangeTypes.RELEASE -> ctrlRightClick.also { ctrlRightClick = false }
            KeyChangeTypes.REPEAT -> false
        }
        return if (right) KeyCodes.MOUSE_BUTTON_RIGHT else code
    }

    private fun onKey(code: KeyCodes, change: KeyChangeTypes) {
        val code = mouseButton(code, change)
        val crash = debugCrash.onKeyEvent(code, change)
        // after the routing: the F3 press that starts a hold resets the mark
        try {
            route(code, change)
        } finally {
            if (crash) markCrashHold()
        }
    }

    private fun route(code: KeyCodes, change: KeyChangeTypes) {
        input()
        if (overlayShown && MouseButtons[code] != null) return hiddenButton(code, change)
        lastKeyCode = code
        val handler = this.handler.handler
        if (handler == null && MouseButtons[code] != null) widgetInput()?.onMouseButton()
        // The global hotkeys run before the screen sees the key, so a focused text field can not swallow them.
        if (change == KeyChangeTypes.PRESS) {
            globalKeyHandled = false
            bindings.onKey(code, true, null, now(), only = DefaultKeyBindings.HOTKEYS)
            if (globalKeyHandled) {
                this.pressed += code
                return
            }
            if (MouseButtons[code] != null && this.handler.capture() && this::interaction.isInitialized) interaction.draw()
        }
        val time = now()
        val layoutKey = context.window.layoutKey(code)
        val pressed = change != KeyChangeTypes.RELEASE
        val repeat = change == KeyChangeTypes.REPEAT
        if (!pressed) this.pressed -= code else if (repeat) this.pressed += code
        bindings.onKey(code, pressed, handler, time, repeat, only = NARRATOR_BINDING, layoutKey = layoutKey)
        val consumed = this.handler.onKey(code, change)
        if (repeat) {
            bindings.onKey(code, true, handler, time, repeat = true, except = EARLY_BINDINGS, layoutKey = layoutKey)
            if (handler != null) screenChords(code, true, consumed, time, repeat = true)
            if (!consumed) navigateProfiler(code)
            notifyDebugActions()
            return
        }

        if (pressed) {
            if (isDebugModifierKey(code)) debugModifierUsed = false
            this.pressed += code
        }

        // the overlay toggles first, so chords on the same key see the new visibility
        debugOverlay.modifierKey = bindings.debugModifierKey()
        debugOverlay.toggleKey = bindings.debugOverlayKey()
        if (!consumed && debugOverlay.onKey(code, pressed)) onDebugOverlayToggle?.invoke()

        bindings.onKey(code, pressed, handler, time, except = EARLY_BINDINGS, layoutKey = layoutKey)
        if (handler != null) screenChords(code, pressed, consumed, time)
        if (pressed && !consumed) navigateProfiler(code)
        notifyDebugActions()
        // a release the screen took still ends F3's use as a modifier
        if (consumed && !pressed && code == bindings.debugModifierKey()) {
            debugModifierUsed = false
            debugOverlay.clearChord()
        }

        if (pressed) {
            times[code] = time
            (pressOrder ?: EnumMap<KeyCodes, Long>(KeyCodes::class.java).also { pressOrder = it })[code] = ++pressSequence
        }

        this.handler.checkSkip(code, handler)
    }

    /** A mouse button under an overlay reaches neither the screen nor a binding, so a button that held a binding keeps holding it. */
    private fun hiddenButton(code: KeyCodes, change: KeyChangeTypes) {
        if (change == KeyChangeTypes.RELEASE) pressed -= code else pressed += code
        widgetInput()?.onHiddenButton(change != KeyChangeTypes.RELEASE, handler.handler != null)
    }

    private fun navigateProfiler(code: KeyCodes) {
        if (context.session == null || isDebugModifierDown()) return
        context.renderer[GUIRenderer]?.hud?.get(DebugChartsElement)?.layout?.navigate(code)
    }

    /** With a screen open, the debug chords get the keys it did not take. */
    private fun screenChords(code: KeyCodes, pressed: Boolean, consumed: Boolean, time: ValueTimeMark, repeat: Boolean = false) {
        if (pressed && consumed) return
        bindings.onKey(code, pressed, null, time, repeat = repeat, only = bindings.screenChords())
        if (!consumed && isDebugModifierKey(code) && (!pressed || MouseButtons[code] == null)) {
            bindings.onKey(code, pressed && !debugActionRan, null, time, repeat = repeat, only = DEBUG_MODIFIER_BINDING)
        }
    }

    private fun clearComposition() {
        context.renderer[GUIRenderer]?.preedit?.route(null)
    }

    private fun onChar(char: Int) {
        clearComposition()
        if (overlayShown) return
        input()
        handler.onChar(char)
    }

    fun input() = activity.input()

    /** Mouse buttons and the wheel set the input type even with no screen open (ui/widgets 6). */
    private fun widgetInput(): WidgetInputTracker? {
        val renderer: RendererManager? = context.renderer
        return renderer?.get(GUIRenderer)?.widgetInput
    }

    private fun scroll(scrollOffset: Vec2f) {
        input()
        if (overlayShown) {
            widgetInput()?.onMouseWheel()
            return
        }
        val mouse = context.environment.profiles.controls.mouse
        if (handler.handler == null) widgetInput()?.onMouseWheel()
        handler.onScroll(Vec2f(ScrollInput.scale(scrollOffset.x.toDouble(), mouse.scrollSensitivity, mouse.discreteScroll).toFloat(), ScrollInput.scale(scrollOffset.y.toDouble(), mouse.scrollSensitivity, mouse.discreteScroll).toFloat()))
    }

    fun areKeysDown(vararg keys: KeyCodes): Boolean {
        for (key in keys) {
            if (key !in pressed) {
                return false
            }
        }
        return true
    }

    fun areKeysDown(keys: Collection<KeyCodes>): Boolean {
        for (key in keys) {
            if (key !in pressed) {
                return false
            }
        }
        return true
    }

    fun isKeyDown(vararg keys: KeyCodes): Boolean {
        for (key in keys) {
            if (key in pressed) {
                return true
            }
        }
        return false
    }

    fun isKeyDown(modifier: ModifierKeys): Boolean {
        return isKeyDown(*modifier.codes)
    }

    /** Whether [key] is down; a left or right modifier key also counts as down while the key on the other side is. */
    fun isModifierDown(key: KeyCodes): Boolean {
        if (key in pressed) return true
        return ModifierKeys.of(key)?.let { isKeyDown(it) } ?: false
    }

    /** Whether all [keys] of a binding's modifier are down, either side of a modifier key counting. */
    fun areModifiersDown(keys: Collection<KeyCodes>) = keys.all { isModifierDown(it) }

    /** Before the ticks of a frame: the input that waited for a paste, then the keys they move with. */
    fun sample() {
        pendingPaste.update()
        if (context.session != null && this::cameraInput.isInitialized) cameraInput.updateInput(Duration.ZERO)
    }

    /** At most one drag per frame, however many motion events it had. */
    private fun dragPointer() {
        val moved = pointerMoved
        pointerMoved = false
        if (!moved || !dragging || !context.window.focused) return
        pendingPaste.input { if (!overlayShown) handler.handler?.onPointerDrag() }
    }

    fun draw() {
        dragPointer()
        pauseOnLostFocus()
        bindings.runOverlayHeld()
        if (context.session == null) return
        val now = now()
        val delta = now - this.time
        this.time = now
        cameraInput.updateInput(delta)
        cameraInput.updateMouse(delta.toDouble(DurationUnit.SECONDS))
        interaction.draw()
    }

    private fun pauseOnLostFocus() {
        if (!focusPause.shouldPause(MonotonicClock.millis, context.window.focused, context.environment.profiles.controls.pauseOnLostFocus)) return
        context.renderer[GUIRenderer]?.gui?.pauseRequest()
    }

    fun getLastPressed(key: KeyCodes) = times[key]

    fun pressedOtherSince(codes: Set<KeyCodes>, code: KeyCodes): Boolean {
        val order = pressOrder?.get(code)
        if (order != null) {
            return pressOrder!!.any { (key, value) -> key !in codes && value > order }
        }
        val since = times[code] ?: return false
        return times.any { (key, value) -> key !in codes && value > since }
    }

    private companion object {
        val NARRATOR_BINDING = setOf(BindingsManager.NARRATOR)
        val EARLY_BINDINGS = DefaultKeyBindings.HOTKEYS + NARRATOR_BINDING
        val DEBUG_MODIFIER_BINDING = setOf(BindingsManager.DEBUG_MODIFIER)
    }
}
