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

package org.libreblock.gui.rendering.camera.view

import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.camera.view.person.ThirdPersonView
import org.libreblock.gui.rendering.input.key.DebugKeyBindings

class ViewManager(private val camera: Camera) {
    private val debug = DebugView(camera)
    private val firstPerson = FirstPersonView(camera)
    private val thirdPersonBack = ThirdPersonView(camera, true)
    private val thirdPersonFront = ThirdPersonView(camera, false)
    private val views = arrayOf(firstPerson, thirdPersonBack, thirdPersonFront)

    var view: CameraView by observed(firstPerson)
        private set

    private var isDebug = false
    private var index = 0

    /** First person, third person from the back or from the front. */
    var perspective: Int
        get() = index
        set(value) {
            index = value
            updateView()
        }


    fun init() {
        camera.context.input.bindings.register(
            libreblock("camera_debug_view"),
            KeyBinding(
                KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
                KeyActions.STICKY to setOf(KeyCodes.KEY_V),
            )
        ) {
            this.isDebug = it
            updateView()
            camera.context.requireSession().util.sendDebugMessage(DebugKeyBindings.state("debug.key.camera_view", it))
        }

        camera.context.input.bindings.register(
            libreblock("camera_third_person"),
            KeyBinding(
                KeyActions.STICKY to setOf(KeyCodes.KEY_F5),
            )
        ) {
            val first = this.index == 0
            this.index++
            if (this.index >= views.size) this.index = 0
            updateView()
            if (first != (this.index == 0)) {
                val session = camera.context.requireSession()
                session.camera.effect.choose(if (this.index == 0) session.camera.entity.type.identifier else null)
            }
        }

        view.onAttach(null)
    }


    private fun updateView(debug: Boolean = isDebug, index: Int = this.index) {
        val next = getView(debug, index)
        if (next == this.view) {
            return
        }
        val previous = this.view
        previous.onDetach(next)
        this.view = next
        this.view.onAttach(previous)
    }

    private fun getView(debug: Boolean, index: Int): CameraView {
        if (debug) return this.debug
        return views[index]
    }

    fun draw() {
        view.draw()
    }
}
