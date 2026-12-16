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


package org.libreblock.gui.rendering.entities.renderer.display

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextMeshBuilder
import org.libreblock.gui.rendering.entities.feature.text.NameTagLogic
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import kotlin.time.Duration

/** Behavior 89: the background and the lines of a text display in text pixels, drawn at [transform] after the block offset. */
class TextDisplayFeature(renderer: EntityRenderer<*>) : MeshedFeature<Mesh>(renderer) {
    private var key: Key? = null
    private var matrix = MMat4f()
    var width = 0.0f
        private set
    var height = DisplayRenderLogic.height(1)
        private set

    private var fonts = -1
    private var waiting = emptyList<ObjectCodePointRenderer>()

    /** The camera-relative text pose; nothing is drawn while null. */
    var transform: MMat4f? = null

    private val seeThrough get() = key?.let { it.flags and DisplayRenderLogic.SEE_THROUGH != 0 } == true

    private val solid get() = key?.let { DisplayRenderLogic.solidText(it.alpha, it.background) } == true

    /** other/gaps-14 statements 8.3 and 11: see-through text joins every other see-through world text, farthest first; other text follows the name tags, opaque text on a transparent background with the solid ones. */
    override val layer get() = if (seeThrough) EntityLayer.SeeThrough else if (solid) EntityLayer.OpaqueText else EntityLayer.Translucent
    override val priority get() = if (seeThrough) EntityLayer.SeeThrough.KEY else BillboardTextFeature.PRIORITY + 1
    override val sort get() = if (seeThrough) EntityLayer.SeeThrough.KEY else super.sort
    override val distance2: Double
        get() {
            val transform = transform?.takeIf { seeThrough } ?: return super.distance2
            val camera = renderer.renderer.context.camera
            val eye = camera.view.view.eyePosition
            val offset = camera.offset.offset
            return NameTagLogic.origin2(transform.unsafe, 0.0f, 0.0f, 0.0f, Vec3f((eye.x - offset.x).toFloat(), (eye.y - offset.y).toFloat(), (eye.z - offset.z).toFloat()))
        }

    fun set(text: ChatComponent?, lineWidth: Int, flags: Int, background: Int, alpha: Int) {
        val key = Key(text ?: EmptyComponent, lineWidth, flags, background, alpha)
        if (key == this.key) return
        this.key = key
        unload = true
    }

    override fun update(delta: Duration) {
        super.update(delta)
        val key = this.key ?: return
        if (unload || this.mesh == null || fonts != renderer.renderer.context.fontRevision || waiting.any { !it.pending }) createMesh(key)
        val transform = this.transform ?: return
        val offset = DisplayRenderLogic.blockOffset(width, height)
        matrix = MMat4f(transform).apply { translateAssign(Vec3f(offset.x, offset.y, 0.0f)) }
    }

    private fun createMesh(key: Key) {
        val context = renderer.renderer.context
        fonts = context.fontRevision
        val properties = properties(key.flags)
        val info = TextRenderInfo(Vec2f(key.lineWidth.toFloat(), Float.MAX_VALUE))
        ChatComponentRenderer.render(TextOffset(), context.font, properties, info, null, null, key.text)
        info.rewind()
        width = info.size.x
        height = DisplayRenderLogic.height(info.lines.size)
        waiting = TextLayout.waiting(key.text, context.font)

        val mesh = BillboardTextMeshBuilder(context, 1.0f)
        mesh.ensureSize(ChatComponentRenderer.calculatePrimitiveCount(key.text) + 1)
        if (key.background ushr 24 != 0) {
            val (start, end) = DisplayRenderLogic.backgroundCorners(width, height)
            mesh.addQuad(start, end, DisplayRenderLogic.argb(key.background), null)
        }
        ChatComponentRenderer.render(TextOffset(), context.font, properties, info, Alpha(mesh, key.alpha), null, key.text)
        this.mesh = mesh.bake()
    }

    override fun draw(mesh: Mesh) {
        if (transform == null) return
        val seeThrough = seeThrough
        val context = renderer.renderer.context
        if (layer === EntityLayer.OpaqueText) context.renderer[SkyRenderer]?.prepareSolidText()
        context.system.reset(
            blending = true,
            sourceRGB = BlendingFunctions.SOURCE_ALPHA,
            destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
            sourceAlpha = BlendingFunctions.SOURCE_ALPHA,
            destinationAlpha = BlendingFunctions.DESTINATION_ALPHA,
            depth = if (seeThrough) DepthFunctions.ALWAYS else DepthFunctions.GREATER_OR_EQUAL,
            depthMask = !seeThrough,
            polygonOffset = !seeThrough,
            polygonOffsetFactor = POLYGON_OFFSET,
            polygonOffsetUnit = POLYGON_OFFSET,
            faceCulling = false,
        )
        val shader = renderer.renderer.features.text.shader
        shader.use()
        shader.matrix = matrix.unsafe
        shader.tint = renderer.lightColor
        shader.fogged = 0
        super.draw(mesh)
    }

    private data class Key(val text: ChatComponent, val lineWidth: Int, val flags: Int, val background: Int, val alpha: Int)

    /** Replaces the alpha of every glyph and decoration with the text alpha. */
    private class Alpha(val target: CharVertexConsumer, val alpha: Int) : CharVertexConsumer {
        override fun ensureSize(primitives: Int) = target.ensureSize(primitives)

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = target.addQuad(start, end, tint.with(alpha = alpha), options)

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) =
            target.addChar(start, end, texture, uvStart, uvEnd, topShift, bottomShift, tint.with(alpha = alpha), options)

        override fun layer(z: Float) = target.layer(z)
    }

    companion object {
        /** A 9 pixel font line plus 1 pixel spacing: 10 pixels per line. */
        val SPACING = CharSpacing(top = 0.0f, bottom = 1.0f)
        const val POLYGON_OFFSET = 1.0f

        /** Alignment and drop shadow from the flags, white text, no per-line background. */
        fun properties(flags: Int) = TextRenderProperties(
            alignment = DisplayRenderLogic.alignment(flags),
            charSpacing = SPACING,
            lineSpacing = (DisplayRenderLogic.LINE_HEIGHT - 9).toFloat(),
            shadow = flags and DisplayRenderLogic.SHADOW != 0,
            fallbackColor = ChatColors.WHITE,
        )
    }
}
