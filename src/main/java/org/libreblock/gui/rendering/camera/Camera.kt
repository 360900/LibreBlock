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

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.camera.frustum.FrustumCulling
import org.libreblock.gui.rendering.camera.occlusion.WorldOcclusionManager
import org.libreblock.gui.rendering.camera.view.ViewManager
import org.libreblock.gui.rendering.camera.visibility.WorldVisibility

class Camera(
    val context: RenderContext,
) {
    val fog = FogManager(context)
    val matrix = MatrixHandler(context, this)

    val frustum = FrustumCulling(this, matrix, context.requireSession().world)
    val occlusion = WorldOcclusionManager(context, this)
    val visibility = WorldVisibility(this)

    val view = ViewManager(this)

    val offset = WorldOffset(this)

    val ticker = CameraTicker()

    fun init() {
        matrix.init()
        view.init()
        context.requireSession().camera::entity.observe(this) { context.requireSession().camera.entity = it }
        context.requireSession().ticker += Runnable { ticker.tick(context.requireSession().camera.entity.eyeHeight, matrix.fovTarget()) }
    }

    fun draw() {
        val entity = context.requireSession().camera.entity
        context.profiler("tick") { (entity.attachment.getRootVehicle() ?: entity).tryTick() } // TODO
        val time = now()
        if (entity is LocalPlayerEntity) {
            context.profiler("draw") { entity._draw(time) }
        } else {
            entity.draw(time)
        }
        matrix.updateFov()
        view.draw()
        matrix.draw()
        val latch = SimpleLatch(2)
        context.profiler("occlusion") { context.runAsync { occlusion.draw(); latch.dec() } }
        context.profiler("target") { context.runAsync { context.requireSession().camera.target.update(); latch.dec() } }
        fog.draw()
        context.profiler("await") { latch.await() }
    }
}
