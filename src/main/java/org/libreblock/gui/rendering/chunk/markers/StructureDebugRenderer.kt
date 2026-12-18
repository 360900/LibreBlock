/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.markers

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.config.StaticConfiguration
import org.libreblock.data.debug.DebugSubscriber
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.shader.generic.LineShader
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.ScreenLineMeshBuilder

/** Draws the debug structure subscription's outer and piece bounding boxes. */
class StructureDebugRenderer(override val context: RenderContext) : WorldRenderer {
    override val layers = LayerSettings()
    private val shader = context.system.shader.create(libreblock("generic/line"), ::LineShader)
    private var key: Any? = null
    private var mesh: Mesh? = null

    override fun postInit(latch: AbstractLatch) {
        shader.load()
    }

    override fun registerLayers() {
        layers.register(StructureLayer, shader, this::draw, skip = { mesh == null })
    }

    override fun prePrepareDraw() {
        val session = context.session ?: return
        val enabled = StaticConfiguration.DEBUG_MODE && context.debug.isEnabled(DebugEntries.STRUCTURES)
        session.requestDebugSubscription(DebugSubscriber.STRUCTURES, enabled)
        val structures = if (enabled) session.debugSubscriber.structures() else emptyList()
        val offset = context.camera.offset.offset
        val key = Pair(structures, offset)
        if (key == this.key) return
        this.key = key
        mesh?.unload()
        mesh = null
        if (!enabled || structures.isEmpty()) return
        val builder = ScreenLineMeshBuilder(context)
        for (info in structures) {
            for (cuboid in GizmoLogic.structures(info, true)) {
                val min = Vec3f((cuboid.box.min.x - offset.x).toFloat(), (cuboid.box.min.y - offset.y).toFloat(), (cuboid.box.min.z - offset.z).toFloat())
                val max = Vec3f((cuboid.box.max.x - offset.x).toFloat(), (cuboid.box.max.y - offset.y).toFloat(), (cuboid.box.max.z - offset.z).toFloat())
                builder.addBox(min, max, 1.0f, color(cuboid.color))
            }
        }
        mesh = builder.bake().apply { load() }
    }

    override fun unload() {
        mesh?.unload()
        mesh = null
        key = null
    }

    private fun draw() {
        val mesh = mesh ?: return
        shader.useGizmo(context, GizmoLogic.STROKE_WIDTH)
        mesh.draw()
    }

    private fun color(argb: Int) = RGBAColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)

    private object StructureLayer : RenderLayer {
        override val settings = RenderSettings(faceCulling = false)
        override val priority get() = 1480
    }

    companion object : RendererBuilder<StructureDebugRenderer> {
        override fun build(context: RenderContext) = StructureDebugRenderer(context)
    }
}
