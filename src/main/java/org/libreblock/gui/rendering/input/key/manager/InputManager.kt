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
import de.bixilon.kutil.enums.BitEnumSet
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.events.input.MouseScrollEvent
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.input.CameraInput
import org.libreblock.gui.rendering.input.interaction.InteractionManagerKeys
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.EventPriorities
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import java.util.*
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class InputManager(
    val context: RenderContext,
) {
    private var time = now()
    lateinit var cameraInput: CameraInput
    val bindings = BindingsManager(this)
    val handler = InputHandlerManager(this)
    lateinit var interaction: InteractionManagerKeys


    private val pressed: BitEnumSet<KeyCodes> = KeyCodes.set()
    private val times: EnumMap<KeyCodes, ValueTimeMark> = EnumMap(KeyCodes::class.java)
    private var pressOrder: EnumMap<KeyCodes, Long>? = null
    private var pressSequence = 0L

    var mousePosition: Vec2f = Vec2f.EMPTY
        private set


    fun init() {
        context.events.listen<CharInputEvent> { onChar(it.char) }
        context.events.listen<KeyInputEvent> { onKey(it.code, it.change) }
        context.events.listen<MouseScrollEvent>(priority = EventPriorities.LOW) { scroll(it.offset) }
        context.events.listen<MouseMoveEvent> { onMouse(it.delta, it.position) }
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
    }

    fun clear() {
        pressed.clear()
        times.clear()
        pressOrder?.clear()
        bindings.clear()
    }

    private fun onMouse(delta: Vec2f, position: Vec2f) {
        this.mousePosition = position
        if (handler.onMouse(position)) return
        if (context.session == null) return
        cameraInput.updateMouse(delta)
    }

    private fun onKey(code: KeyCodes, change: KeyChangeTypes) {
        val handler = this.handler.handler
        this.handler.onKey(code, change)

        val pressed = when (change) {
            KeyChangeTypes.PRESS -> true
            KeyChangeTypes.RELEASE -> false
            KeyChangeTypes.REPEAT -> return
        }

        val time = now()


        if (pressed) {
            this.pressed += code
        } else {
            this.pressed -= code
        }

        bindings.onKey(code, pressed, handler, time)

        if (pressed) {
            times[code] = time
            (pressOrder ?: EnumMap<KeyCodes, Long>(KeyCodes::class.java).also { pressOrder = it })[code] = ++pressSequence
        }

        this.handler.checkSkip(code, pressed, handler)
    }

    private fun onChar(char: Int) {
        handler.onChar(char)
    }

    private fun scroll(scrollOffset: Vec2f) {
        if (!handler.onScroll(scrollOffset)) return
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

    fun draw() {
        val now = now()
        val delta = now - this.time
        this.time = now
        cameraInput.updateInput(delta)
        interaction.draw()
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
}
