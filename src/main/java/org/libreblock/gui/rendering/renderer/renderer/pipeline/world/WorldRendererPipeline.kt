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

package org.libreblock.gui.rendering.renderer.renderer.pipeline.world

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer.OitPhase

class WorldRendererPipeline(val renderer: RendererManager) : Drawable {
    private val framebuffer = renderer.context.framebuffer.world
    private var elements: Array<PipelineElement> = emptyArray()
    private var classic: Array<PipelineElement> = emptyArray()
    private var classicTop: Array<PipelineElement> = emptyArray()
    private var improved: Array<PipelineElement> = emptyArray()
    private var improvedTop: Array<PipelineElement> = emptyArray()


    private fun build(): Array<PipelineElement> {
        val list: MutableList<PipelineElement> = mutableListOf()
        for (renderer in renderer) {
            if (renderer !is WorldRenderer) continue
            list += renderer.layers.elements
            renderer.layers.elements.clear() // TODO: replace WorldRenderer::layers with unsafeNull()
        }

        return list.sorted().toTypedArray()
    }

    fun rebuild() {
        this.elements = build()
        val (classicTop, classic) = elements.filter { it.layer.transparency.inOrder(false) }.partition { it.layer.oitPhase == OitPhase.ON_TOP }
        this.classic = classic.toTypedArray()
        this.classicTop = classicTop.toTypedArray()
        val improvedSorted = elements.filter { it.layer.transparency != LayerTransparency.CLASSIC }.sortedBy { it.layer.oitPhase }
        val (improvedTop, improved) = improvedSorted.partition { it.layer.oitPhase == OitPhase.ON_TOP }
        this.improved = improved.toTypedArray()
        this.improvedTop = improvedTop.toTypedArray()
    }

    fun clear() {
        this.elements = emptyArray()
        classic = emptyArray()
        classicTop = emptyArray()
        improved = emptyArray()
        improvedTop = emptyArray()
    }

    private fun drawOnTop(context: RenderContext, elements: Array<PipelineElement>) {
        if (elements.none { !it.skipped() }) return
        context.framebuffer.post.drawOnTop { for (element in elements) element.draw(context) }
    }

    override fun draw() {
        val context = renderer.context
        if (elements.isEmpty()) {
            context.framebuffer.post.clear()
            return
        }
        context.framebuffer.post.beginWorld()
        context.transparency.waterMask.pass(framebuffer.framebuffer)
        framebuffer.bind()
        if (!context.transparency.active) {
            for (element in classic) element.draw(context)
            drawOnTop(context, classicTop)
            return
        }

        context.transparency.prepare(improved)
        for (element in improved) if (element.layer.oitPhase == OitPhase.SOLID) element.draw(context)
        context.transparency.draw(improved)
        for (element in improved) if (element.layer.oitPhase >= OitPhase.SEE_THROUGH) element.draw(context)
        drawOnTop(context, improvedTop)
    }
}
