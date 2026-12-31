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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.assets.session.packRevision
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.text.formatting.color.Colors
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
    lateinit var main: Framebuffer
        private set

    private var worldInitialized = false
    private var worldPostInitialized = false
    private var menu: Framebuffer? = null
    private var blurred = false
    /** What [menu] shows blurred since an earlier frame, null when that is not known. */
    private var still: Still? = null

    /** Whether the world was drawn this frame; its level can load in the middle of one. */
    var worldDrawn = false
    private val drawsWorld get() = worldDrawn && worldInitialized

    /** Drawn once this frame onto the composited world, below the gui layer, so it can blend with the scene (ui/hud statement 2b). */
    var overWorld: (() -> Unit)? = null


    fun init() {
        val window = context.window
        main = createMain(mainSize())
        val pixels = window.framebufferSize
        if (main.size != pixels) {
            window.fullscreen = false
            GameOptionsManager.options.fullscreen.set(window.fullscreen)
            window.resizeFramebuffer(main.size)
            window.showError("The display framebuffer is ${pixels.x}×${pixels.y}, but LibreBlock can render at ${main.size.x}×${main.size.y}.")
        }
        if (context.session != null) initWorld()
        gui.init()
        post.init()

        context.window::size.observe(this, true) {
            world.size = it
            gui.size = it
        }
    }

    private fun mainSize(): Vec2i {
        val size = context.window.framebufferSize
        val limit = context.system.maxTextureSize
        return Vec2i(size.x.coerceIn(1, limit), size.y.coerceIn(1, limit))
    }

    private fun createMain(size: Vec2i) = context.system.createFramebuffer(size, 1.0f, texture = TextureModes.NEAREST).apply { init() }

    fun unloadMain() {
        if (this::main.isInitialized) main.delete()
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

    fun count(): Int = if (worldInitialized) 3 else 2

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
        context.system.framebuffer = main
        context.system.clear(IntegratedBufferTypes.COLOR_BUFFER, IntegratedBufferTypes.DEPTH_BUFFER)
    }

    fun update() {
        val size = mainSize()
        if (main.size != size) {
            val previous = main
            main = createMain(size)
            previous.delete()
        }
        if (context.session != null && worldInitialized) world.update()
        gui.update()
    }

    fun present() = context.system.blitColor(main, null)


    /**
     * Menu background blur: everything drawn so far (world and gui) is blurred, later gui draws stay sharp.
     * [picture] identifies what was drawn if it is the same in every frame, see [reuseBlur].
     */
    fun blurMenu(picture: Any? = null) {
        check(!blurred) { "Menu background blur was already requested this frame" }
        blurred = true
        still = null
        val world = drawsWorld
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
            context.system.blitColor(main, menu)
        }
        gui.composite()
        if (post.blur(menu) && picture != null) still = still(picture)
        gui.bind()
        context.system.clear(IntegratedBufferTypes.COLOR_BUFFER)
    }

    /** Shows the blurred [picture] of an earlier frame again, so that it is neither drawn nor blurred in this one; false when it has to be. */
    internal fun reuseBlur(picture: Any): Boolean {
        if (blurred || still == null || menu?.size != context.window.size || still != still(picture)) return false
        blurred = true
        gui.bind()
        return true
    }

    private fun still(picture: Any): Still {
        val profiles = context.environment.profiles
        return Still(picture, context.environment.assets.packRevision, profiles.gui.menuBackgroundBlur, profiles.rendering.glint.strength, profiles.rendering.textures.filtering)
    }

    /** The [picture] and everything else the blur program reads without a world. */
    private data class Still(val picture: Any, val packs: Any?, val blur: Int, val glint: Float, val filtering: TextureFiltering)

    override fun draw() {
        val menu = this.menu?.takeIf { blurred }
        val level = drawsWorld
        if (level && menu == null) world.finish()
        context.system.framebuffer = main
        context.system.polygonMode = PolygonModes.FILL
        if (!level) {
            post.clear()
            clearMain()
        }
        when {
            menu != null && level -> world.present(menu)

            menu != null -> {
                context.system.reset(blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
                menu.bindTexture()
                gui.shader.use()
                gui.mesh.draw()
            }

            level -> {
                world.composite()
                drawOverWorld()
            }
        }
        gui.composite()
        blurred = false
        overWorld = null
        world.endFrame()
    }

    /** The GUI alone; the world target was not drawn this frame, so no effect or thumbnail may take it */
    fun drawGui() {
        post.clear()
        context.system.framebuffer = main
        context.system.polygonMode = PolygonModes.FILL
        clearMain()
        gui.composite()
        blurred = false
        overWorld = null
    }

    private fun clearMain() {
        context.system.clearColor = Colors.TRANSPARENT
        context.system.framebuffer = main
        context.system.clear(IntegratedBufferTypes.COLOR_BUFFER, IntegratedBufferTypes.DEPTH_BUFFER)
    }

    private fun drawOverWorld() {
        val draw = overWorld ?: return
        overWorld = null
        draw()
    }
}
