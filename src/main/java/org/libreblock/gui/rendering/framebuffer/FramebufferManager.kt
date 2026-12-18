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

package org.libreblock.gui.rendering.framebuffer

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.gui.GUIFramebuffer
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.post.PostEffectManager
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes

class FramebufferManager(
    private val context: RenderContext,
) : Drawable {
    val world = WorldFramebuffer(context)
    val gui = GUIFramebuffer(context)
    val post = PostEffectManager(context)

    private var worldInitialized = false
    private var worldPostInitialized = false
    private var menu: Framebuffer? = null
    private var blurred = false

    /** Drawn once this frame onto the composited world, below the gui layer, so it can blend with the scene (ui/hud statement 2b). */
    var overWorld: (() -> Unit)? = null


    fun init() {
        if (context.session != null) initWorld()
        gui.init()
        post.init()

        context.window::size.observe(this, true) {
            world.size = it
            gui.size = it
        }
    }

    fun initWorld() {
        if (worldInitialized) return
        world.init()
        worldInitialized = true
    }

    fun unloadWorld() {
        if (!worldInitialized) return
        post.unload()
        world.unload()
        worldInitialized = false
        worldPostInitialized = false
    }

    fun count(): Int = if (worldInitialized) 2 else 1

    fun postInit() {
        postInitWorld()
        gui.postInit()
    }

    fun postInitWorld() {
        if (!worldInitialized || worldPostInitialized) return
        world.postInit()
        worldPostInitialized = true
    }


    fun clear() {
        // The world pass clears to this frame's fog colour once the camera has updated.
        gui.clear()
    }

    fun update() {
        if (context.session != null && worldInitialized) world.update()
        gui.update()
    }


    /**
     * Menu background blur: everything drawn so far (world and gui) is blurred, later gui draws stay sharp.
     */
    fun blurMenu() {
        check(!blurred) { "Menu background blur was already requested this frame" }
        blurred = true
        val world = context.session != null && worldInitialized
        if (world) this.world.finish() else post.clear()
        val size = context.window.size
        var menu = this.menu
        if (menu == null || menu.size != size) {
            menu?.delete()
            menu = context.system.createFramebuffer(size, 1.0f, texture = TextureModes.NEAREST)
            menu.init()
            this.menu = menu
        }
        context.system.framebuffer = menu
        if (world) {
            this.world.composite()
            drawOverWorld()
        } else {
            post.copyScreen(menu)
        }
        gui.composite()
        post.blur(menu)
        gui.bind()
        context.system.clear(IntegratedBufferTypes.COLOR_BUFFER)
    }

    override fun draw() {
        context.system.framebuffer = null
        context.system.polygonMode = PolygonModes.FILL

        val menu = this.menu?.takeIf { blurred }
        val level = context.session != null && worldInitialized
        if (level && (menu == null || context.screenshotTaker.thumbnailPending)) {
            world.draw()
            context.screenshotTaker.captureThumbnail()
        }
        when {
            menu != null && level -> world.present(menu)

            menu != null -> {
                context.system.reset(blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
                menu.bindTexture()
                gui.shader.use()
                gui.mesh.draw()
            }

            level -> drawOverWorld()

            else -> post.clear()
        }
        gui.draw()
        blurred = false
        overWorld = null
        world.endFrame()
    }

    private fun drawOverWorld() {
        val draw = overWorld ?: return
        overWorld = null
        draw()
    }
}
