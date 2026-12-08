/*
 * OpenBlock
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

package org.openblock.gui.rendering.input.key.manager

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.enums.BitEnumSet
import de.bixilon.kutil.time.TimeUtil.now
import org.openblock.config.key.KeyCodes
import org.openblock.gui.rendering.RenderContext
import org.openblock.gui.rendering.events.input.CharInputEvent
import org.openblock.gui.rendering.events.input.KeyInputEvent
import org.openblock.gui.rendering.events.input.MouseMoveEvent
import org.openblock.gui.rendering.events.input.MouseScrollEvent
import org.openblock.gui.rendering.gui.input.ModifierKeys
import org.openblock.gui.rendering.input.CameraInput
import org.openblock.gui.rendering.input.interaction.InteractionManagerKeys
import org.openblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.openblock.gui.rendering.system.window.KeyChangeTypes
import org.openblock.modding.EventPriorities
import org.openblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.openblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class InputManager(
    val context: RenderContext,
) {
    private var time = now()
    val session: PlaySession = context.session
    val cameraInput = CameraInput(context, context.camera.matrix)
    val bindings = BindingsManager(this)
    val handler = InputHandlerManager(this)
    val interaction = InteractionManagerKeys(this, session.camera.interactions)


    private val pressed: BitEnumSet<KeyCodes> = KeyCodes.set()
    private val times: EnumMap<KeyCodes, ValueTimeMark> = EnumMap(KeyCodes::class.java)

    var mousePosition: Vec2f = Vec2f.EMPTY
        private set


    fun init() {
        interaction.register()

        session.events.listen<CharInputEvent> { onChar(it.char) }
        session.events.listen<KeyInputEvent> { onKey(it.code, it.change) }
        session.events.listen<MouseScrollEvent>(priority = EventPriorities.LOW) { scroll(it.offset) }
        session.events.listen<MouseMoveEvent> { onMouse(it.delta, it.position) }

        cameraInput.init()
    }

    fun clear() {
        pressed.clear()
        times.clear()
        bindings.clear()
    }

    private fun onMouse(delta: Vec2f, position: Vec2f) {
        this.mousePosition = position
        if (handler.onMouse(position)) return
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
}
