/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.collections.CollectionUtil.synchronizedListOf
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.elements.CustomHUDElement
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil

/** Frame and tick charts of the debug overlay. */
class DebugChartsElement(guiRenderer: GUIRenderer) : CustomHUDElement(guiRenderer) {
    private val data = FloatListUtil.direct(120_000, false)
    private val index = IntListUtil.direct(60_000, false)
    private val frames = synchronizedListOf<Float>()
    private val ticks = synchronizedListOf<Float>()
    private var mesh: Mesh? = null
    private var dirty = true

    override fun tick() {
        val debug = guiRenderer.hud?.get(DebugHUDElement)?.enabled == true
        if (!debug) return
        add(frames, guiRenderer.context.renderStats.avgFrameTime.avg.inWholeMilliseconds.toFloat())
        add(ticks, 1000.0f / 20.0f)
        dirty = true
    }

    private fun add(list: MutableList<Float>, value: Float) {
        list += value
        if (list.size > 240) list.removeAt(0)
    }

    override fun draw() {
        val debug = guiRenderer.hud?.get(DebugHUDElement)?.enabled == true
        if (!debug) return
        if (dirty) rebuild()
        val mesh = mesh ?: return
        context.system.reset()
        guiRenderer.shader.use()
        mesh.draw()
    }

    private fun rebuild() {
        mesh?.unload()
        val width = minOf(242, guiRenderer.scaledSize.x.toInt() / 2)
        val bottom = guiRenderer.scaledSize.y.toInt()
        val top = bottom - 60
        val builder = GuiMeshBuilder(context, guiRenderer.halfSize, data, index)
        chart(builder, 0, top, width, bottom, frames)
        chart(builder, guiRenderer.scaledSize.x.toInt() - width, top, width, bottom, ticks)
        builder.fixIndex()
        mesh = builder.bake().apply { load() }
        dirty = false
    }

    private fun chart(builder: GuiMeshBuilder, left: Int, top: Int, width: Int, bottom: Int, samples: List<Float>) {
        fill(builder, left, top, left + width, bottom, 0x90505050.toInt())
        val visible = samples.takeLast(width - 2)
        for ((offset, sample) in visible.withIndex()) {
            val height = HudSpec.debugBarSampleHeight(sample, 1000.0f / 20.0f).coerceAtMost(200)
            val x = left + 1 + offset
            fill(builder, x, bottom - height, x + 1, bottom, HudSpec.fpsSampleColor(sample))
        }
        fill(builder, left, top, left + width, top + 1, 0xFFFFFFFF.toInt())
        fill(builder, left, bottom - 1, left + width, bottom, 0xFFFFFFFF.toInt())
        fill(builder, left, top, left + 1, bottom, 0xFFFFFFFF.toInt())
        fill(builder, left + width - 1, top, left + width, bottom, 0xFFFFFFFF.toInt())
    }

    private fun fill(builder: GuiMeshBuilder, startX: Int, startY: Int, endX: Int, endY: Int, color: Int) {
        builder.addQuad(Vec2f(startX.toFloat(), startY.toFloat()), Vec2f(endX.toFloat(), endY.toFloat()), RGBAColor(color), null)
    }

    override fun unload() {
        mesh?.unload()
        data.free()
        index.free()
    }

    companion object : HUDBuilder<DebugChartsElement> {
        override val identifier = libreblock("debug_charts")

        override fun build(guiRenderer: GUIRenderer): DebugChartsElement {
            return DebugChartsElement(guiRenderer)
        }
    }
}
