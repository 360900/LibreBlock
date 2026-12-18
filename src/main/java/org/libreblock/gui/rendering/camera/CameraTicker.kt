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


package org.libreblock.gui.rendering.camera

import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.entities.entities.Entity
import org.libreblock.gui.rendering.camera.fov.FieldOfView
import org.libreblock.gui.rendering.camera.view.person.CameraPlacement
import org.libreblock.protocol.network.session.play.tick.TickTimer

/** Renderer tick state of spec rendering/camera, rules 7 and 21: both start at 0 and are never reset. */
class CameraTicker {
    var eye0 = 0.0f
        private set
    var eye = 0.0f
        private set
    var fov0 = 0.0f
        private set
    var fov = 0.0f
        private set
    private var last = now()

    val partial: Float get() = TickTimer.GAME.since(now() - last)

    fun tick(eyeHeight: Float, fovTarget: Float) {
        eye0 = eye
        eye += (eyeHeight - eye) * EYE_SMOOTHING
        fov0 = fov
        fov = FieldOfView.smooth(fov, fovTarget)
        last = now()
    }

    fun eye(partial: Float) = FieldOfView.lerp(partial, eye0, eye)

    fun fov(partial: Float) = FieldOfView.lerp(partial, fov0, fov)

    /** The field of view of the camera [entity] this frame, at partial tick 1 while the tick rate freezes it. */
    fun fov(entity: Entity) = fov(CameraPlacement.partial(entity.isFrozen, partial))

    companion object {
        const val EYE_SMOOTHING = 0.5f
    }
}
