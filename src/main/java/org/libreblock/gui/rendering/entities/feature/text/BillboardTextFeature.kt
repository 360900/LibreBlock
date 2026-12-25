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
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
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
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer.Companion.addWhiteRectangle
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.settings.RenderSettings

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
    val discrete: Boolean get() = capturedDiscrete ?: when (val entity = renderer.entity) {
        is LocalPlayerEntity -> entity.isSneaking
        else -> entity.data.get(Entity.FLAGS_DATA, 0) and 0x02 != 0
    }

    /** A line submitted right before this one, such as the score line before the name (statement 10). */
    var below: BillboardTextFeature? = null

    /** Each copy submits and sorts its own passes, including independent obfuscated glyphs. */
    private inner class Copy(index: Int) {
        val solid = Pass(true, index)
        val faded = Pass(false, index)
        var origin2 = 0.0
    }

    private val copies = mutableListOf(Copy(0))
    val solid get() = copies.first().solid
    val faded get() = copies.first().faded

    /** The pose of each copy this frame, one per copy offset of the renderer (Edge case 7). */
    var matrices: Array<MMat4f> = emptyArray()
        private set

    private inline fun forEachPass(action: (Pass) -> Unit) {
        for (copy in copies) {
            action(copy.solid)
            action(copy.faded)
        }
    }

    override fun updateVisibility(level: EntityVisibilityLevels) {
        super.updateVisibility(level)
        forEachPass { it.updateVisibility(level) }
    }

    protected open fun isInRenderDistance(): Boolean {
        return NameTagLogic.within(renderer.nameDistance2, RENDER_DISTANCE)
    }

    private fun prepare(text: ChatComponent, attachment: Double, offsets: Array<Vec3f>) {
        val context = renderer.renderer.context
        if (obfuscated || pending || fonts != context.fontRevision) revision++
        fonts = context.fontRevision
        val chat = renderer.renderer.session.profiles.gui.chat
        val opacity = NameTagLogic.opacity(chat.backgroundForChatOnly, chat.textBackgroundOpacity)
        while (copies.size < offsets.size) copies += Copy(copies.size)
        var outdated = false
        var missing = false
        fun forEachPass(action: (Pass, Int, Int) -> Unit) {
            for (i in offsets.indices) NameTagLogic.passes(discrete, opacity) { opaque, alpha, background ->
                action(if (opaque) copies[i].solid else copies[i].faded, alpha, background)
            }
        }
        forEachPass { pass, alpha, background ->
            if (!pass.outdated(alpha, background)) return@forEachPass
            outdated = true
            if (pass.missing) missing = true
        }
        val animated = obfuscated || pending
        pending = TextLayout.pending(text, context.font)
        updateMatrix(attachment, offsets) // the old text stays until the new one is built
        if (!outdated) return
        renderer.renderer.buildText(renderer, urgent = missing || !animated) {
            forEachPass { pass, alpha, background -> pass.update(text, alpha, background) }
            updateMatrix(attachment, offsets)
        }
    }

    private fun updateMatrix(attachment: Double, offsets: Array<Vec3f>) {
        val context = renderer.renderer.context
        val offset = context.camera.offset.offset
        val position = renderer.positionOverride ?: renderer.entity.renderInfo.position
        val base = MMat4f().apply {
            translateAssign(Vec3f((position.x - offset.x).toFloat(), (position.y - offset.y).toFloat(), (position.z - offset.z).toFloat()))
            renderer.display?.let { this *= it.transform }
        }.unsafe
        val rotation = context.camera.view.view.rotation
        val render = renderer.renderOffset
        val y = render.y + NameTagLogic.height(attachment, this.offset)
        val penX = NameTagLogic.penX(width)
        val penY = NameTagLogic.penY(renderer.nameTagEars)
        val eye = context.camera.view.view.eyePosition
        val camera = Vec3f((eye.x - offset.x).toFloat(), (eye.y - offset.y).toFloat(), (eye.z - offset.z).toFloat())
        matrices = Array(offsets.size) { i ->
            val copy = offsets[i]
            copies[i].origin2 = NameTagLogic.origin2(base, render.x + copy.x, y + copy.y, render.z + copy.z, camera)
            NameTagLogic.matrix(base, render.x + copy.x, y + copy.y, render.z + copy.z, rotation.yaw, rotation.pitch, penX, penY)
        }
    }

    private fun prepare() {
        val text = text
        if (text == null) {
            matrices = emptyArray()
            return
        }
        prepare(text, renderer.nameAttachment, renderer.copyOffsets)
    }

    /** Pass 1 before pass 2. */
    private fun submit(drawer: EntityDrawer, copy: Int) {
        if (copy >= matrices.size) return
        if (!discrete) drawer += copies[copy].solid
        drawer += copies[copy].faded
    }

    override fun compute() {
        below?.takeIf { it.isVisible() }?.prepare()
        prepare()
    }

    /** Per copy, the score line then the name. */
    override fun collect(drawer: EntityDrawer) {
        val below = below?.takeIf { it.isVisible() }
        for (i in 0 until maxOf(below?.matrices?.size ?: 0, matrices.size)) {
            below?.submit(drawer, i)
            submit(drawer, i)
        }
    }

    override fun enqueueUnload() = forEachPass { it.enqueueUnload() }

    @Deprecated("What, why and how?")
    override fun invalidate() = forEachPass { it.invalidate() }

    override fun unload() = forEachPass { it.unload() }

    /** One pass of the text: [opaque] is pass 1 of the see-through look (statement 6), otherwise pass 2 (statement 7) or the discrete pass (statement 8). */
    inner class Pass(val opaque: Boolean, private val index: Int) : MeshedFeature<WorldTextMesh>(renderer), WorldText {
        private var built = -1
        private var key = 0L
        private var empty = false

        private val seeThrough get() = !opaque && !discrete

        override val layer get() = when {
            opaque -> EntityLayer.OpaqueText
            discrete -> EntityLayer.Translucent
            else -> EntityLayer.SeeThrough
        }
        override val priority get() = if (seeThrough) EntityLayer.SeeThrough.KEY else PRIORITY
        override val sort get() = if (seeThrough) EntityLayer.SeeThrough.KEY else PRIORITY

        /** Statements 11 and 12: the see-through pass is sorted by the origin distance, the depth-tested phases keep submission order. */
        override val distance2 get() = if (seeThrough) copies[index].origin2 else 0.0

        override val pages get() = mesh?.pages ?: emptyList()
        override val polygonOffset get() = false

        /** Whether nothing is there to draw meanwhile. */
        val missing get() = unload || mesh == null && !empty

        private fun key(alpha: Int, background: Int) = (alpha.toLong() shl 32) or (background.toLong() and 0xFFFFFFFFL)

        fun outdated(alpha: Int, background: Int) = missing || built != revision || key(alpha, background) != key

        fun update(text: ChatComponent, alpha: Int, background: Int) {
            if (!outdated(alpha, background)) return
            this.built = revision
            this.key = key(alpha, background)
            mesh = build(text, alpha, background)
        }

        private fun build(text: ChatComponent, alpha: Int, background: Int): WorldTextMesh? {
            val context = renderer.renderer.context
            val mesh = BillboardTextMeshBuilder(context, 1.0f)
            mesh.ensureSize(ChatComponentRenderer.calculatePrimitiveCount(text) + 1)
            width = render(context.font, text, alpha, background, mesh)
            empty = mesh.data.isEmpty
            if (empty) {
                mesh.drop()
                return null
            }
            return mesh.bake()
        }

        override fun draw(page: Int) {
            val mesh = mesh ?: return
            prepareDraw()
            if (pack(mesh, page)) return
            bind()
            mesh.draw(page)
        }

        override fun draw(mesh: WorldTextMesh) {
            prepareDraw()
            if (pack(mesh, null)) return
            bind()
            super.draw(mesh)
        }

        private fun prepareDraw() {
            val context = renderer.renderer.context
            if (opaque) context.renderer[SkyRenderer]?.prepareSolidText()
            context.system.set(settings(seeThrough))
        }

        private fun pack(mesh: WorldTextMesh, page: Int?) = mesh.draw(renderer.renderer.context, page, matrices[index].unsafe, light(opaque), seeThrough)

        private fun bind() {
            val seeThrough = seeThrough
            val shader = renderer.renderer.features.text.shader
            shader.use()
            shader.tint = if (seeThrough) ChatColors.WHITE.rgb() else renderer.renderer.context.light.map.buffer[light(opaque).index]
            shader.fogged = if (seeThrough) 0 else 1
            shader.matrix = matrices[index].unsafe
        }
    }

    /** Statements 6 and 8: the entity light (a spawner's display takes the block's, statement 19.4), at least 2 per channel in pass 1. */
    fun light(opaque: Boolean): LightLevel {
        val light = renderer.display?.light ?: renderer.light
        return if (opaque) NameTagLogic.solidLight(light) else light
    }

    companion object {
        private val WORLD = RenderSettings(blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, sourceAlpha = BlendingFunctions.ONE, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
        private val SEE_THROUGH = WORLD.copy(depthTest = false, depthMask = false)

        /** The text pipelines: translucent blend with back faces culled; see-through text tests and writes no depth. */
        fun settings(seeThrough: Boolean) = if (seeThrough) SEE_THROUGH else WORLD

        /** rendering/text 30 and 32: the background rectangle, then the glyphs, in the draw colour white with [alpha], in text units from the pen; returns the text width. */
        fun render(font: FontManager, text: ChatComponent, alpha: Int, background: Int, consumer: CharVertexConsumer): Float {
            val properties = NAME_PROPERTIES.copy(fallbackColor = RGBAColor(0xFF, 0xFF, 0xFF, alpha))
            val info = TextRenderInfo(MAX)
            ChatComponentRenderer.render(TextOffset(), font, properties, info, null, null, text)
            info.rewind()
            val width = info.size.x
            consumer.layer(FormattingProperties.LAYER_BACKGROUND)
            if (background ushr 24 != 0) consumer.addWhiteRectangle(Vec2f(-1.0f, -1.0f), Vec2f(width, 9.0f), RGBAColor((background ushr 16) and 0xFF, (background ushr 8) and 0xFF, background and 0xFF, background ushr 24), font.whiteGlyph, null)
            ChatComponentRenderer.render(TextOffset(), font, properties, info, consumer, null, text)
            return width
        }

        val PROPERTIES = TextRenderProperties(allowNewLine = false, shadow = false, charSpacing = CharSpacing(top = 1.0f, bottom = 1.0f))
        val MAX_SIZE = Vec2f(Float.MAX_VALUE, PROPERTIES.lineHeight)

        /** One line, white unless the style says otherwise, no drop shadow (statements 6 to 9). */
        private val NAME_PROPERTIES = TextRenderProperties(allowNewLine = false, wordWrap = false, shadow = false, charSpacing = CharSpacing(top = 0.0f, bottom = 1.0f))
        private val MAX = Vec2f(Float.MAX_VALUE, NAME_PROPERTIES.lineHeight)
        const val DEFAULT_OFFSET = 0.0f
        const val RENDER_DISTANCE = 64.0
        const val PRIORITY = 10000

        /** The translucent groups after the name tags: the other world text, then untextured geometry. */
        const val TEXT_PRIORITY = PRIORITY + 1
        const val GEOMETRY_PRIORITY = PRIORITY + 2
    }
}
