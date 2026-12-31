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

package org.libreblock.gui.rendering.renderer.renderer.pipeline

import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.renderer.renderer.pipeline.world.WorldRendererPipeline
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.phases.PostDrawable
import org.libreblock.gui.rendering.system.base.phases.PreDrawable

class RendererPipeline(private val renderer: RendererManager) : Drawable {
    val world = WorldRendererPipeline(renderer)

    private val other: MutableList<Drawable> = mutableListOf()

    private val pre: MutableList<PreDrawable> = mutableListOf()
    private val post: MutableList<PostDrawable> = mutableListOf()

    private val system = renderer.context.system
    private val framebuffer = renderer.context.framebuffer


    private fun RenderSystem.set(renderer: Renderer) {
        val framebuffer = renderer.framebuffer
        if (framebuffer == null) {
            this.framebuffer = renderer.context.framebuffer.main
            this.polygonMode = PolygonModes.DEFAULT
        } else {
            framebuffer.bind()
        }
    }

    private fun drawOther() {
        for (renderer in other) {
            renderer as Renderer
            if (renderer.skip) continue

            system.set(renderer)
            renderer.draw()
        }
    }

    private fun drawPre() {
        for (renderer in pre) {
            if (renderer.skip) continue
            system.set(renderer)
            renderer.drawPre()
        }
    }

    private fun drawPost() {
        for (renderer in post) {
            if (renderer.skip) continue
            system.set(renderer)
            renderer.drawPost()
        }
    }


    override fun draw() {
        if (renderer.context.applyingReload) return drawReload()
        framebuffer.worldDrawn = renderer.context.inWorld && !renderer.context.withoutWorld
        if (framebuffer.worldDrawn) renderer.context.profiler("world") { world.draw() }
        renderer.context.profiler("pre") { drawPre() }
        renderer.context.profiler("other") { drawOther() }

        renderer.context.profiler("framebuffer") { framebuffer.draw() }
        renderer.context.profiler("post") { drawPost() }
    }

    /** The overlay alone: what the others draw is being replaced */
    private fun drawReload() {
        renderer.context.profiler("other") {
            val gui = renderer[GUIRenderer] ?: return@profiler
            system.set(gui)
            gui.draw()
        }
        renderer.context.profiler("framebuffer") { framebuffer.drawGui() }
    }

    operator fun plusAssign(renderer: Renderer) {
        if (renderer is WorldRenderer) {
            return world.rebuild()
        }
        if (renderer is Drawable) {
            other += renderer
            // TODO: sort for framebuffer
        }
        if (renderer is PreDrawable) pre += renderer
        if (renderer is PostDrawable) post += renderer
    }

    fun moveToEnd(renderer: Renderer) {
        if (renderer !is Drawable) return
        if (!other.remove(renderer)) return
        other += renderer
    }

    fun remove(renderer: Renderer) {
        if (renderer is Drawable) other.remove(renderer)
        if (renderer is PreDrawable) pre.remove(renderer)
        if (renderer is PostDrawable) post.remove(renderer)
    }
}
