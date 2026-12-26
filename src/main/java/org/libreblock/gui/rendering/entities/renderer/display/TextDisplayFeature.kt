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
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextMeshBuilder
import org.libreblock.gui.rendering.entities.feature.text.NameTagLogic
import org.libreblock.gui.rendering.entities.feature.text.WorldText
import org.libreblock.gui.rendering.entities.feature.text.WorldTextMesh
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.ContentCulling
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer.Companion.addWhiteRectangle
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import kotlin.time.Duration

/** Behavior 89: the background and the lines of a text display in text pixels, drawn at [transform] after the block offset. */
class TextDisplayFeature(renderer: EntityRenderer<*>) : MeshedFeature<WorldTextMesh>(renderer), WorldText {
    private var key: Key? = null
    private var matrix = MMat4f()
    var width = 0.0f
        private set
    var height = DisplayRenderLogic.height(1)
        private set

    private var fonts = -1
    private var revision = 0

    /** The mesh shows an older text, until the new one is built */
    private var outdated = false

    /** The lines of the text, kept through reloads until the text is set anew */
    private var lines: ChatComponent? = null
    private var lineFonts = -1
    private var waiting = emptyList<ObjectCodePointRenderer>()

    private var radius = 0.0f
    private var hidden = false
    private var empty = false

    /** Whether nothing is there to draw meanwhile. */
    private val missing get() = unload || mesh == null && !empty

    /** The camera-relative text pose; nothing is drawn while null. */
    var transform: MMat4f? = null

    private val seeThrough get() = key?.let { it.flags and DisplayRenderLogic.SEE_THROUGH != 0 } == true

    private val solid get() = key?.let { DisplayRenderLogic.solidText(it.alpha, it.background) } == true

    /** See-through text joins every other see-through world text, farthest first; translucent text follows the name tags, opaque text on a transparent background keeps submission order with the solid ones. */
    override val layer get() = if (seeThrough) EntityLayer.SeeThrough else if (solid) EntityLayer.OpaqueText else EntityLayer.Translucent
    override val priority get() = if (seeThrough) EntityLayer.SeeThrough.KEY else if (solid) BillboardTextFeature.PRIORITY else BillboardTextFeature.TEXT_PRIORITY
    override val sort get() = priority
    override val distance2: Double
        get() {
            val transform = transform?.takeIf { seeThrough } ?: return 0.0
            val camera = renderer.renderer.context.camera
            val eye = camera.view.view.eyePosition
            val offset = camera.offset.offset
            return NameTagLogic.origin2(transform.unsafe, 0.0f, 0.0f, 0.0f, Vec3f((eye.x - offset.x).toFloat(), (eye.y - offset.y).toFloat(), (eye.z - offset.z).toFloat()))
        }

    override val pages get() = mesh?.pages ?: emptyList()
    override val polygonOffset get() = true

    fun set(text: ChatComponent?, lineWidth: Int, flags: Int, background: Int, alpha: Int, revision: Int = 0) {
        val key = Key(text ?: EmptyComponent, lineWidth, flags, background, alpha)
        if ((revision != this.revision && lineFonts != renderer.renderer.context.fontRevision) || key.text != this.key?.text || lineWidth != this.key?.lineWidth) lines = null
        this.revision = revision
        if (key == this.key && lines != null) return
        this.key = key
        outdated = true
    }

    override fun update(delta: Duration) {
        super.update(delta)
        val key = this.key ?: return
        if (missing || outdated || key.obfuscated || fonts != renderer.renderer.context.fontRevision || waiting.any { !it.pending }) {
            renderer.renderer.buildText(renderer, urgent = missing || outdated) {
                createMesh(key)
                updateMatrix()
                compute()
            }
        }
        updateMatrix()
    }

    private fun updateMatrix() {
        val transform = this.transform ?: return
        val offset = DisplayRenderLogic.blockOffset(width, height)
        matrix = MMat4f(transform).apply { translateAssign(Vec3f(offset.x, offset.y, 0.0f)) }
    }

    private fun createMesh(key: Key) {
        val context = renderer.renderer.context
        outdated = false
        fonts = context.fontRevision
        val properties = properties(key.flags)
        val text = lines?.takeIf { waiting.isEmpty() } ?: layout(key.text, key.lineWidth, context.font).also {
            lines = it
            lineFonts = fonts
        }
        val info = TextRenderInfo(Vec2f.MAX)
        ChatComponentRenderer.renderVisual(TextOffset(), context.font, properties, info, null, null, text)
        info.rewind()
        width = info.size.x
        height = DisplayRenderLogic.height(info.lines.size)
        waiting = TextLayout.waiting(key.text, context.font)

        val mesh = BillboardTextMeshBuilder(context, 1.0f)
        mesh.ensureSize(ChatComponentRenderer.calculatePrimitiveCount(key.text) + 1)
        if (key.background ushr 24 != 0) {
            val (start, end) = DisplayRenderLogic.backgroundCorners(width, height)
            mesh.layer(FormattingProperties.LAYER_BACKGROUND)
            mesh.addWhiteRectangle(start, end, DisplayRenderLogic.argb(key.background), context.font.whiteGlyph, null)
        }
        ChatComponentRenderer.renderVisual(TextOffset(), context.font, properties, info, Alpha(mesh, key.alpha), null, text)
        radius = mesh.radius()
        empty = mesh.data.isEmpty
        this.mesh = if (empty) mesh.drop().let { null } else mesh.bake()
    }

    override fun compute() {
        hidden = renderer.cullsContent && !ContentCulling.visible(renderer.renderer.context, matrix.unsafe, radius)
    }

    override fun collect(drawer: EntityDrawer) {
        if (mesh != null && !hidden) super.collect(drawer)
    }

    override fun draw(page: Int) {
        val mesh = mesh ?: return
        if (transform == null) return
        prepareDraw()
        if (pack(mesh, page)) return
        bind()
        mesh.draw(page)
    }

    override fun draw(mesh: WorldTextMesh) {
        if (transform == null) return
        prepareDraw()
        if (pack(mesh, null)) return
        bind()
        super.draw(mesh)
    }

    private fun prepareDraw() {
        val context = renderer.renderer.context
        if (layer === EntityLayer.OpaqueText) context.renderer[SkyRenderer]?.prepareSolidText()
        context.system.set(settings(seeThrough))
    }

    private fun pack(mesh: WorldTextMesh, page: Int?) = mesh.draw(renderer.renderer.context, page, matrix.unsafe, renderer.light, seeThrough)

    private fun bind() {
        val seeThrough = seeThrough
        val shader = renderer.renderer.features.text.shader
        shader.use()
        shader.matrix = matrix.unsafe
        shader.tint = if (seeThrough) ChatColors.WHITE.rgb() else renderer.lightColor
        shader.fogged = if (seeThrough) 0 else 1
    }

    private data class Key(val text: ChatComponent, val lineWidth: Int, val flags: Int, val background: Int, val alpha: Int) {
        val obfuscated = TextLayout.obfuscated(text)
    }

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
        const val POLYGON_OFFSET_FACTOR = 1.0f
        const val POLYGON_OFFSET_UNIT = 10.0f

        /** The see-through or the polygon offset display mode */
        fun settings(seeThrough: Boolean) = RenderSettings(
            depthTest = !seeThrough,
            blending = true,
            sourceRGB = BlendingFunctions.SOURCE_ALPHA,
            destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
            sourceAlpha = BlendingFunctions.ONE,
            destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
            depth = DepthFunctions.GREATER_OR_EQUAL,
            depthMask = !seeThrough,
            polygonOffset = !seeThrough,
            polygonOffsetFactor = POLYGON_OFFSET_FACTOR,
            polygonOffsetUnit = POLYGON_OFFSET_UNIT,
        )

        /** The lines of [text] split at [width] by the font, each in visual order, joined by line feeds. */
        fun layout(text: ChatComponent, width: Int, fonts: FontManager): ChatComponent {
            val language = fonts.language()?.takeUnless { it.preReload }
            val result = BaseComponent()
            for ((index, line) in TextLayout.split(text, width.toFloat(), fonts).withIndex()) {
                if (index > 0) result += TextComponent("\n")
                val pieces = line.text.parts.filterIsInstance<TextComponent>()
                for (piece in if (language != null) TextLayout.visualOrder(pieces, language.rightToLeft) else pieces) result += piece
            }
            return result
        }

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
