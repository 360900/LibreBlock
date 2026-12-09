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
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.system.base.PolygonModes

class FramebufferManager(
    private val context: RenderContext,
) : Drawable {
    val world = WorldFramebuffer(context)
    val gui = GUIFramebuffer(context)

    private var worldInitialized = false
    private var worldPostInitialized = false


    fun init() {
        if (context.session != null) initWorld()
        gui.init()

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
        if (context.session != null && worldInitialized) world.clear()
        gui.clear()
    }

    fun update() {
        if (context.session != null && worldInitialized) world.update()
        gui.update()
    }


    override fun draw() {
        context.system.framebuffer = null
        context.system.polygonMode = PolygonModes.FILL

        if (context.session != null && worldInitialized) world.draw()
        gui.draw()
    }
}
