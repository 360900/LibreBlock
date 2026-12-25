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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.markers.GameTestHighlights
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.debug.GizmoMesh
import org.libreblock.gui.rendering.debug.LabelTexts
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextMeshBuilder
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.LineMeshBuilder

/** Game test highlight markers: a translucent filled box and always-on-top text per marker. */
class GameTestHighlightRenderer(override val context: RenderContext) : WorldRenderer {
    override val layers = LayerSettings()
    private val textShader get() = context.shaders.billboardTextShader

    private class Text(val mesh: Mesh, val width: Float)

    private var key: Any? = null
    private var fonts = -1
    private var highlights: List<GameTestHighlights.Highlight> = emptyList()
    private var boxes: Mesh? = null
    private val texts = HashMap<String, Text>()

    override fun postInit(latch: AbstractLatch) {
        // loads the shared text shader before the first frame
        context.shaders.billboardTextShader
    }

    override fun unload() {
        boxes?.unload()
        boxes = null
        texts.values.forEach { it.mesh.unload() }
        texts.clear()
        key = null
    }

    override fun registerLayers() {
        layers.register(FillLayer, context.shaders.genericColorShader, this::drawBoxes, skip = { boxes == null })
        layers.register(TextLayer, null, this::drawTexts, skip = { highlights.isEmpty() })
    }

    override fun prePrepareDraw() {
        val highlights = context.requireSession().debugSubscriber.highlights()
        val offset = context.camera.offset.offset
        val key = Triple(highlights.map { it.absolute to it.text }, offset, context.fontRevision)
        if (key == this.key) return
        val fonts = key.third == this.fonts
        this.fonts = key.third
        this.key = key
        this.highlights = highlights
        boxes?.unload()
        boxes = null
        val used = highlights.map { it.text }.toSet()
        texts.keys.filter { !fonts || it !in used }.forEach { texts.remove(it)?.mesh?.unload() }
        if (highlights.isEmpty()) return
        val builder = LineMeshBuilder(context)
        for (highlight in highlights) builder.drawLazyAABB(highlight.box, color(GameTestHighlights.COLOR))
        boxes = builder.bake().apply { load() }
        for (highlight in highlights) texts.getOrPut(highlight.text) { text(highlight.text) }
    }

    private fun text(text: String): Text {
        val builder = BillboardTextMeshBuilder(context)
        val info = ChatComponentRenderer.render3d(context, BillboardTextFeature.PROPERTIES, BillboardTextFeature.MAX_SIZE, builder, ChatComponent.of(text), null)
        return Text(builder.bake().apply { load() }, info.size.x)
    }

    private fun drawBoxes() {
        context.system.set(TRANSLUCENT)
        context.shaders.genericColorShader.useLayered(context)
        boxes?.draw()
    }

    private fun drawTexts() {
        context.system.set(TEXT)
        val textShader = textShader
        textShader.use()
        // the shared shader keeps the fog flag of the last labels drawn with it, these are never fogged
        textShader.fogged = 0
        val rotation = context.camera.view.view.rotation
        val offset = context.camera.offset.offset
        for (highlight in highlights) {
            val text = texts[highlight.text] ?: continue
            val matrix = textMatrix(highlight.textPosition.let { Vec3f((it.x - offset.x).toFloat(), (it.y - offset.y).toFloat(), (it.z - offset.z).toFloat()) }, rotation, text.width)
            LabelTexts.draw(context, textShader, text.mesh, matrix, RGBColor(GameTestHighlights.TEXT_COLOR and 0xFFFFFF))
        }
    }

    private fun color(argb: Int) = RGBAColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)

    private object FillLayer : RenderLayer {
        override val settings = TRANSLUCENT
        override val priority get() = GizmoMesh.PRIORITY
        override val transparency get() = LayerTransparency.TRANSLUCENT
    }

    private object TextLayer : RenderLayer {
        override val settings = TEXT
        override val priority get() = 10000
        override val oitPhase get() = RenderLayer.OitPhase.ON_TOP
    }

    companion object : RendererBuilder<GameTestHighlightRenderer> {
        private val TRANSLUCENT = RenderSettings(faceCulling = false, depthMask = false, blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
        internal val TEXT = TRANSLUCENT.copy(depth = DepthFunctions.ALWAYS)

        /** Always on top marker text of [width] centered at the camera relative [position], facing the camera with [rotation]. */
        fun textMatrix(position: Vec3f, rotation: EntityRotation, width: Float, scale: Float = GameTestHighlights.TEXT_SCALE) = MMat4f().apply {
            translateAssign(position)
            rotateYAssign((EntityRotation.HALF_CIRCLE_DEGREE - rotation.yaw).rad)
            rotateXAssign((180.0f - rotation.pitch).rad)
            scaleAssign(scale / 16.0f / BillboardTextMeshBuilder.SCALE)
            translateXAssign(width / -2.0f * BillboardTextMeshBuilder.SCALE)
        }.unsafe

        override fun build(context: RenderContext) = GameTestHighlightRenderer(context)
    }
}
