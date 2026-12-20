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

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.camera.frustum.FrustumCulling
import org.libreblock.gui.rendering.camera.view.ViewManager

class Camera(
    val context: RenderContext,
) {
    /** Eye-height and field-of-view smoothing of the client, kept across worlds and sessions. */
    val ticker get() = context.cameraTicker
    private val session = context.requireSession()
    private val tick = Runnable { ticker.tick(session.camera.entity.eyeHeight, matrix.fovTarget()) }

    val fog = FogManager(context)
    val matrix = MatrixHandler(context, this)

    val frustum = FrustumCulling(this, matrix, context.requireSession().world)

    val view = ViewManager(this)

    val offset = WorldOffset(this)

    fun init() {
        matrix.init()
        view.init()
        session.camera::entity.observe(this) { session.camera.entity = it }
        session.ticker.registerRenderer(tick)
    }

    /** Stops the renderer tick of this camera, so a session attached again does not tick a detached camera. */
    fun unload() {
        session.ticker -= tick
    }

    fun draw() {
        val entity = context.requireSession().camera.entity
        if (entity is LocalPlayerEntity) {
            context.profiler("draw") { entity._draw() }
        } else {
            entity.draw()
        }
        context.requireSession().camera.target.draw()
        matrix.updateFov()
        view.draw()
        matrix.draw()
        fog.draw()
    }
}
