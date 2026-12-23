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

package org.libreblock.gui.rendering.framebuffer.world

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.FramebufferMeshBuilder
import org.libreblock.gui.rendering.framebuffer.FramebufferShader
import org.libreblock.gui.rendering.framebuffer.IntegratedFramebuffer
import org.libreblock.gui.rendering.framebuffer.world.`fun`.FunEffectManager
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayManager
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.base.settings.RenderSettings

class WorldFramebuffer(
    override val context: RenderContext,
) : IntegratedFramebuffer, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val overlay = OverlayManager(context)
    val `fun` = FunEffectManager(context)
    private val defaultShader = context.system.shader.create(libreblock("framebuffer/world")) { FramebufferShader(it) }
    override val shader: FramebufferShader
        get() = `fun`.shader ?: defaultShader
    override var framebuffer: Framebuffer = unsafeNull()
    override val mesh = FramebufferMeshBuilder(context).bake()
    override var polygonMode: PolygonModes = PolygonModes.DEFAULT

    override var size = Vec2i(1, 1)
    override var scale = 1.0f
    private var initialized = false
    private var finished = false

    override fun init() {
        if (!initialized) {
            super.init() // TODO: init defaultShader
            initialized = true
            context.environment.profiles.rendering.quality.resolution::worldScale.observe(this, instant = true) { this.scale = it }
        } else {
            framebuffer = create()
            framebuffer.init()
        }

        overlay.init()
    }

    fun unload() {
        overlay.unload()
        `fun`.reset()
        framebuffer.delete()
        polygonMode = PolygonModes.DEFAULT
    }

    fun toggleWireframe() {
        polygonMode = if (polygonMode == PolygonModes.LINE) PolygonModes.FILL else PolygonModes.LINE
    }

    fun persistentShaders() = setOf(defaultShader)

    override fun create() = context.system.createFramebuffer(this.size, this.scale, texture = TextureModes.NEAREST, depth = DepthModes.DEPTH32F, depthTexture = true)

    override fun postInit() {
        super.postInit()
        overlay.postInit()
    }

    /**
     * Draws the screen effects and runs the outline and post effects on the world framebuffer, once per frame.
     */
    fun finish() {
        if (finished) return
        finished = true
        bind(PolygonModes.FILL) // Screen effects draw into the world target, even when its geometry is wireframe.
        context.framebuffer.post.screenEffects { overlay.draw(world = true) }
        context.screenshotTaker.captureThumbnail(framebuffer.size.let { if (framebuffer.scale == 1.0f) it else Vec2i((it.x * framebuffer.scale).toInt(), (it.y * framebuffer.scale).toInt()) })
        context.framebuffer.post.screenEffects { overlay.draw(world = false) }
        context.framebuffer.post.drawWorld(framebuffer)
        shader.use()
        `fun`.preDraw()
    }

    fun endFrame() {
        finished = false
    }

    override fun composite() = present(framebuffer, shader)

    /** The world already includes its background. Its alpha is an input to effects, not coverage over the window. */
    internal fun present(source: Framebuffer, shader: FramebufferShader = defaultShader) {
        context.system.polygonMode = PolygonModes.FILL
        context.system.set(PRESENT)
        source.bindTexture()
        shader.use()
        mesh.draw()
    }

    companion object {
        internal val PRESENT = RenderSettings(depthTest = false, depthMask = false)
    }
}
