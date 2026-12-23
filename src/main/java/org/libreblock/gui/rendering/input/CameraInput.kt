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

package org.libreblock.gui.rendering.input

import org.libreblock.data.tutorial.Tutorial
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.camera.MatrixHandler
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.SpyglassOverlay
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.input.camera.MovementInputActions
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.input.controls.MouseTurn
import kotlin.time.Duration

class CameraInput(
    private val context: RenderContext,
    val matrixHandler: MatrixHandler,
) {
    private val controlsProfile = context.environment.profiles.controls

    private var changeFly = false

    private val turn = MouseTurn()
    private var dx = 0.0
    private var dy = 0.0

    private fun registerKeyBindings() {
        context.input.bindings.registerCheck(
            MOVE_SPRINT_KEYBINDING to KeyBinding(
                KeyActions.CHANGE to setOf(KeyCodes.KEY_LEFT_CONTROL),
            ),
            MOVE_FORWARDS_KEYBINDING to KeyBinding(
                KeyActions.CHANGE to setOf(KeyCodes.KEY_W),
            ),
            MOVE_BACKWARDS_KEYBINDING to KeyBinding(
                KeyActions.CHANGE to setOf(KeyCodes.KEY_S),
            ),
            MOVE_LEFT_KEYBINDING to KeyBinding(
                KeyActions.CHANGE to setOf(KeyCodes.KEY_A),
            ),
            MOVE_RIGHT_KEYBINDING to KeyBinding(
                KeyActions.CHANGE to setOf(KeyCodes.KEY_D),
            ),
            FLY_UP_KEYBINDING to KeyBinding(
                KeyActions.CHANGE to setOf(KeyCodes.KEY_SPACE),
            ),
            FLY_DOWN_KEYBINDING to KeyBinding(
                KeyActions.CHANGE to setOf(KeyCodes.KEY_LEFT_SHIFT),
            ),
            JUMP_KEYBINDING to KeyBinding(
                KeyActions.CHANGE to setOf(KeyCodes.KEY_SPACE),
            ),
            SNEAK_KEYBINDING to KeyBinding(
                KeyActions.CHANGE to setOf(KeyCodes.KEY_LEFT_SHIFT),
            ),
            CHANGE_FLY_KEYBINDING to KeyBinding(
                KeyActions.DOUBLE_PRESS to setOf(KeyCodes.KEY_SPACE),
            ),
            START_ELYTRA_FLY_KEYBINDING to KeyBinding(
                KeyActions.PRESS to setOf(KeyCodes.KEY_SPACE),
            ),
        )


        context.input.bindings.register(
            ZOOM_KEYBINDING, KeyBinding(
                KeyActions.CHANGE to setOf(KeyCodes.KEY_C),
            )
        ) { matrixHandler.zoom = if (it) 2.0f else 0.0f }

        context.input.bindings.register(SMOOTH_CAMERA_KEYBINDING, KeyBinding()) { if (it) context.input.smoothCamera = !context.input.smoothCamera }
    }

    fun init() {
        registerKeyBindings()
    }

    fun updateInput(delta: Duration) {
        val input = PlayerMovementInput(
            forward = MOVE_FORWARDS_KEYBINDING in context.input.bindings,
            backward = MOVE_BACKWARDS_KEYBINDING in context.input.bindings,
            left = MOVE_LEFT_KEYBINDING in context.input.bindings,
            right = MOVE_RIGHT_KEYBINDING in context.input.bindings,
            jump = JUMP_KEYBINDING in context.input.bindings,
            sneak = SNEAK_KEYBINDING in context.input.bindings,
            sprint = MOVE_SPRINT_KEYBINDING in context.input.bindings,
            flyDown = FLY_DOWN_KEYBINDING in context.input.bindings,
            flyUp = FLY_UP_KEYBINDING in context.input.bindings,
        )

        val changeFly = CHANGE_FLY_KEYBINDING in context.input.bindings
        val startElytraFly = START_ELYTRA_FLY_KEYBINDING in context.input.bindings
        val inputActions = MovementInputActions(
            toggleFly = changeFly != this.changeFly,
            startElytraFly = startElytraFly,
        )
        this.changeFly = changeFly

        context.camera.view.view.onInput(input, inputActions, delta)
    }

    fun move(delta: Vec2f) {
        dx += delta.x
        dy += delta.y
    }

    /**
     * Applies the pointer motion accumulated since the previous frame; [time] is the frame time in seconds
     */
    fun updateMouse(time: Double) {
        val dx = this.dx
        val dy = this.dy
        this.dx = 0.0
        this.dy = 0.0
        val captured = context.window.cursorMode == CursorModes.DISABLED || !RenderingOptions.cursorCatch && context.input.handler.handler == null
        if (!context.window.focused || !captured) return
        val session = context.session ?: return
        val mouse = controlsProfile.mouse
        val turn = turn.turn(dx, dy, time, mouse.sensitivity, context.input.smoothCamera, SpyglassOverlay.scoping(context, session.player), mouse.invertX, mouse.invertY)
        Tutorial.instance.mouse(turn[0], turn[1])
        if (turn[0] == 0.0 && turn[1] == 0.0) return
        context.camera.view.view.onMouse(Vec2f(turn[0].toFloat(), turn[1].toFloat()))
    }

    fun calculateRotation(turn: Vec2f, rotation: EntityRotation): EntityRotation {
        return MouseTurn.rotate(rotation, turn.x.toDouble(), turn.y.toDouble())
    }

    private companion object {
        private val MOVE_SPRINT_KEYBINDING = libreblock("move_sprint")
        private val MOVE_FORWARDS_KEYBINDING = libreblock("move_forward")
        private val MOVE_BACKWARDS_KEYBINDING = libreblock("move_backwards")
        private val MOVE_LEFT_KEYBINDING = libreblock("move_left")
        private val MOVE_RIGHT_KEYBINDING = libreblock("move_right")

        private val SNEAK_KEYBINDING = libreblock("move_sneak")
        private val JUMP_KEYBINDING = libreblock("move_jump")

        private val START_ELYTRA_FLY_KEYBINDING = libreblock("move_start_elytra_fly")

        private val CHANGE_FLY_KEYBINDING = libreblock("move_change_fly")
        private val FLY_UP_KEYBINDING = libreblock("move_fly_up")
        private val FLY_DOWN_KEYBINDING = libreblock("move_fly_down")

        private val ZOOM_KEYBINDING = libreblock("zoom")
        private val SMOOTH_CAMERA_KEYBINDING = libreblock("smooth_camera")
    }
}
