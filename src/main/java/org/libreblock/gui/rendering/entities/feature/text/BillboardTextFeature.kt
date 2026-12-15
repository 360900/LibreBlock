/*
 * LibreBlock
 * Copyright (C) 2020 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.feature.text

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.EntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.DepthFunctions
import org.libreblock.gui.rendering.util.mesh.Mesh
import kotlin.time.Duration

/**
 * An entity name tag or score line (other/gaps-14): the see-through look draws an opaque, lit [solid] pass with the solid entity features and a faded,
 * unlit [faded] pass on its background in the see-through layer; the discrete look draws only the [faded] pass, lit and depth tested, with the translucent features.
 */
open class BillboardTextFeature(
    renderer: EntityRenderer<*>,
    text: ChatComponent?,
    offset: Float = DEFAULT_OFFSET,
) : EntityRenderFeature(renderer) {
    var text: ChatComponent? = text
        set(value) {
            if (field == value) return
            field = value
            obfuscated = value != null && TextLayout.obfuscated(value)
            revision++
        }
    private var obfuscated = text != null && TextLayout.obfuscated(text)
    private var revision = 0
    private var pending = false
    private var fonts = -1
    private var width = 0.0f

    /** The step above the attachment point along the entity frame's vertical: a name above a score line is [NameTagLogic.STEP] higher (statement 4). */
    var offset: Float = offset

    /** The discrete flag captured once, such as by an item pickup animation (Edge case 9); null takes the entity's flag every frame. */
    var capturedDiscrete: Boolean? = null

    /** Statements 2 and 3: the sneak key flag selects the depth-tested look. */
    val discrete: Boolean get() = capturedDiscrete ?: renderer.entity.isSneaking

    /** A line submitted right before this one, such as the score line before the name (statement 10). */
    var below: BillboardTextFeature? = null

    val solid = Pass(true)
    val faded = Pass(false)

    /** The pose of each copy this frame, one per copy offset of the renderer (Edge case 7). */
    var matrices: Array<MMat4f> = emptyArray()
        private set

    /** The squared camera distance to the text origin (statement 11). */
    var origin2 = 0.0
        private set

    override fun updateVisibility(level: EntityVisibilityLevels) {
        val level = if (level >= EntityVisibilityLevels.VISIBLE && !isInRenderDistance()) EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE else level
        super.updateVisibility(level)
        solid.updateVisibility(level)
        faded.updateVisibility(level)
    }

    protected open fun isInRenderDistance(): Boolean {
        return NameTagLogic.within(renderer.nameDistance2, RENDER_DISTANCE)
    }

    override fun update(delta: Duration) {
        val text = this.text?.takeIf { it.length > 0 } ?: return
        val context = renderer.renderer.context
        if (obfuscated || pending || fonts != context.fontRevision) revision++
        fonts = context.fontRevision
        val chat = renderer.renderer.session.profiles.gui.chat
        val opacity = NameTagLogic.opacity(chat.backgroundForChatOnly, chat.textBackgroundOpacity)
        faded.prepare(text, NameTagLogic.textAlpha(opacity), NameTagLogic.background(opacity))
        if (!discrete) solid.prepare(text, 0xFF, 0)
        pending = TextLayout.pending(text, context.font)
        updateMatrix()
    }

    private fun updateMatrix() {
        val context = renderer.renderer.context
        val offset = context.camera.offset.offset
        val position = renderer.positionOverride ?: renderer.entity.renderInfo.position
        val base = MMat4f().apply {
            translateAssign(Vec3f((position.x - offset.x).toFloat(), (position.y - offset.y).toFloat(), (position.z - offset.z).toFloat()))
            renderer.display?.let { this *= it.transform }
        }.unsafe
        val rotation = context.camera.view.view.rotation
        val render = renderer.renderOffset
        val y = render.y + NameTagLogic.height(renderer.entity.dimensions.y, this.offset)
        val penX = NameTagLogic.penX(width)
        val penY = NameTagLogic.penY(renderer.nameTagEars)
        val copies = renderer.copyOffsets
        matrices = Array(copies.size) { NameTagLogic.matrix(base, render.x + copies[it].x, y + copies[it].y, render.z + copies[it].z, rotation.yaw, rotation.pitch, penX, penY) }
        val eye = context.camera.view.view.eyePosition
        val first = copies.firstOrNull() ?: Vec3f.EMPTY
        origin2 = NameTagLogic.origin2(base, render.x + first.x, y + first.y, render.z + first.z, Vec3f((eye.x - offset.x).toFloat(), (eye.y - offset.y).toFloat(), (eye.z - offset.z).toFloat()))
    }

    /** Statement 10: pass 1 before pass 2. */
    fun submit(drawer: EntityDrawer) {
        if (text.let { it == null || it.length == 0 } || matrices.isEmpty()) return
        if (!discrete) drawer += solid
        drawer += faded
    }

    override fun collect(drawer: EntityDrawer) {
        below?.takeIf { it.isVisible() }?.submit(drawer)
        submit(drawer)
    }

    override fun enqueueUnload() {
        solid.enqueueUnload()
        faded.enqueueUnload()
    }

    @Deprecated("What, why and how?")
    override fun invalidate() {
        solid.invalidate()
        faded.invalidate()
    }

    override fun unload() {
        solid.unload()
        faded.unload()
    }

    /** One pass of the text: [opaque] is pass 1 of the see-through look (statement 6), otherwise pass 2 (statement 7) or the discrete pass (statement 8). */
    inner class Pass(val opaque: Boolean) : MeshedFeature<Mesh>(renderer) {
        private var built = -1
        private var key = 0L

        private val seeThrough get() = !opaque && !discrete

        override val layer get() = when {
            opaque -> EntityLayer.OpaqueText
            discrete -> EntityLayer.Translucent
            else -> EntityLayer.SeeThrough
        }
        override val priority get() = if (seeThrough) EntityLayer.SeeThrough.KEY else PRIORITY
        override val sort get() = if (seeThrough) EntityLayer.SeeThrough.KEY else PRIORITY

        /** Statements 11 and 12: the see-through pass is sorted by the origin distance, the depth-tested phases keep submission order. */
        override val distance2 get() = if (seeThrough) origin2 else 0.0

        fun prepare(text: ChatComponent, alpha: Int, background: Int) {
            val key = (alpha.toLong() shl 32) or (background.toLong() and 0xFFFFFFFFL)
            if (mesh != null && !unload && built == revision && key == this.key) return
            this.built = revision
            this.key = key
            mesh = build(text, alpha, background)
        }

        private fun build(text: ChatComponent, alpha: Int, background: Int): Mesh {
            val context = renderer.renderer.context
            val mesh = BillboardTextMeshBuilder(context, 1.0f)
            mesh.ensureSize(ChatComponentRenderer.calculatePrimitiveCount(text) + 1)
            width = render(context.font, text, alpha, background, mesh)
            return mesh.bake()
        }

        override fun draw(mesh: Mesh) {
            val seeThrough = seeThrough
            val context = renderer.renderer.context
            if (opaque) context.renderer[SkyRenderer]?.prepareSolidText()
            context.system.reset(
                blending = true,
                sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                sourceAlpha = BlendingFunctions.ONE,
                destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                depth = if (seeThrough) DepthFunctions.ALWAYS else DepthFunctions.GREATER_OR_EQUAL,
                depthMask = !seeThrough,
                faceCulling = false,
            )
            val shader = renderer.renderer.features.text.shader
            shader.use()
            shader.tint = if (seeThrough) ChatColors.WHITE.rgb() else renderer.renderer.context.light.map.buffer[light(opaque).index]
            shader.fogged = if (seeThrough) 0 else 1
            for (matrix in matrices) {
                shader.matrix = matrix.unsafe
                super.draw(mesh)
            }
        }
    }

    /** Statements 6 and 8: the entity light (a spawner's display takes the block's, statement 19.4), at least 2 per channel in pass 1. */
    fun light(opaque: Boolean): LightLevel {
        val light = renderer.display?.light ?: renderer.light
        return if (opaque) NameTagLogic.solidLight(light) else light
    }

    companion object {
        /** rendering/text 30 and 32: the background rectangle, then the glyphs, in the draw colour white with [alpha], in text units from the pen; returns the text width. */
        fun render(font: FontManager, text: ChatComponent, alpha: Int, background: Int, consumer: CharVertexConsumer): Float {
            val properties = NAME_PROPERTIES.copy(fallbackColor = RGBAColor(0xFF, 0xFF, 0xFF, alpha))
            val info = TextRenderInfo(MAX)
            ChatComponentRenderer.render(TextOffset(), font, properties, info, null, null, text)
            info.rewind()
            val width = info.size.x
            if (background ushr 24 != 0) consumer.addQuad(Vec2f(-1.0f, -1.0f), Vec2f(width, 9.0f), RGBAColor((background ushr 16) and 0xFF, (background ushr 8) and 0xFF, background and 0xFF, background ushr 24), null)
            ChatComponentRenderer.render(TextOffset(), font, properties, info, consumer, null, text)
            return width
        }

        val PROPERTIES = TextRenderProperties(allowNewLine = false, shadow = false, charSpacing = CharSpacing(top = 1.0f, bottom = 1.0f))
        val MAX_SIZE = Vec2f(300.0f, PROPERTIES.lineHeight)

        /** One line, white unless the style says otherwise, no drop shadow (statements 6 to 9). */
        private val NAME_PROPERTIES = TextRenderProperties(allowNewLine = false, wordWrap = false, shadow = false, charSpacing = CharSpacing(top = 0.0f, bottom = 1.0f))
        private val MAX = Vec2f(Float.MAX_VALUE, NAME_PROPERTIES.lineHeight)
        const val DEFAULT_OFFSET = 0.0f
        const val RENDER_DISTANCE = 64.0
        const val PRIORITY = 10000
    }
}
