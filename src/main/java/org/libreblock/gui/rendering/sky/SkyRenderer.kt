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

package org.libreblock.gui.rendering.sky

import de.bixilon.kmath.mat.mat3.f.Mat3f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.CameraMatrixChangeEvent
import org.libreblock.gui.rendering.framebuffer.IntegratedFramebuffer
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.sky.box.SkyboxRenderer
import org.libreblock.gui.rendering.sky.planet.MoonRenderer
import org.libreblock.gui.rendering.sky.planet.SunRenderer
import org.libreblock.gui.rendering.sky.planet.scatter.SunScatterRenderer
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.phases.PreDrawable
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession

class SkyRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : Renderer, PreDrawable, AsyncRenderer {
    override val framebuffer: IntegratedFramebuffer? = null
    private val renderer: MutableList<SkyChildRenderer> = mutableListOf()
    var effects by observed(session.world.dimension.effects)
    var matrix by observed(Mat4f())
    val profile = context.environment.profiles.rendering.sky
    var time = session.world.time
        private set
    private var updateTime: Boolean = true

    val box = SkyboxRenderer(this)
    val sun = SunRenderer(this)
    val sunScatter = SunScatterRenderer(this, sun)
    val moon = MoonRenderer(this)

    override fun init(latch: AbstractLatch) {
        box.register()
        sunScatter.register()
        sun.register()
        moon.register()

        for (renderer in renderer) {
            renderer.init()
        }
    }

    override fun postInit(latch: AbstractLatch) {
        for (renderer in renderer) {
            renderer.postInit()
        }
        session.world::time.observe(this) { updateTime = true }
        context.environment.events.listen<CameraMatrixChangeEvent> {
            matrix = it.projectionMatrix * Mat4f(Mat3f(it.viewMatrix))
        }
        session.world::dimension.observe(this) { effects = it.effects }
    }

    override fun prepareDrawAsync() {
        if (updateTime) {
            this.time = session.world.time
            for (renderer in renderer) {
                renderer.onTimeUpdate(time)
            }
            updateTime = false
        }
        for (renderer in renderer) {
            renderer.updateAsync()
        }
    }

    override fun postPrepareDraw() {
        for (renderer in renderer) {
            renderer.update()
        }
    }

    override fun drawPre() {
        context.system.reset(depth = DepthFunctions.LESS_OR_EQUAL, depthMask = false)
        for (renderer in renderer) {
            renderer.draw()
        }
    }

    private fun <T : SkyChildRenderer> T.register(): T {
        renderer += this
        return this
    }

    companion object : RendererBuilder<SkyRenderer> {

        override fun build(session: PlaySession, context: RenderContext): SkyRenderer {
            return SkyRenderer(session, context)
        }
    }
}
