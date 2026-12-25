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
package org.libreblock.gui.rendering.chunk.entities.renderer.sign

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshBuilder
import org.libreblock.gui.rendering.font.WorldCharConsumer
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.shader.pack.text.PackText
import org.libreblock.gui.rendering.shader.pack.text.PackTextCorners
import org.libreblock.gui.rendering.shader.pack.text.PackTextQuads
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh
import kotlin.math.ceil

/** Front and back text of signs and hanging signs (rendering/block-entity-models, behaviors 27 to 33). */
class SignTextRenderer(entity: SignBlockEntity, context: RenderContext) : MeshBlockEntityRenderer<SignBlockEntity>(entity, context) {
    private val path = entity.state.block.identifier.path
    private val hanging = "hanging" in path
    private val wall = "wall" in path
    private var sides: Any? = null
    private var dynamic = BooleanArray(0)
    private var objects = BooleanArray(0)
    private val blank = HashMap<Any, Any>()

    override fun draw(system: BlockEntityRenderSystem) {
        val camera = context.requireSession().camera.entity.renderInfo.position
        val dx = camera.x - (entity.position.x + 0.5)
        val dy = camera.y - (entity.position.y + 0.5)
        val dz = camera.z - (entity.position.z + 0.5)
        val outline = BlockEntityRenderLogic.signOutlineVisible(dx * dx + dy * dy + dz * dz) || system.scoping
        val filtering = context.requireSession().account.textFiltering
        val front = side(entity.front, filtering)
        val back = side(entity.back, filtering)
        val sides = Pair(front, back)
        val lines = front.first + back.first
        if (sides != this.sides) {
            this.sides = sides
            dynamic = BooleanArray(lines.size) { obfuscated(listOf(lines[it])) }
            objects = BooleanArray(lines.size) { TextLayout.pieces(lines[it]).any { piece -> piece is ObjectComponent } }
        }
        val keys = lineKeys(listOf(front, back, outline, light, context.camera.offset.offset, entity.state, context.fontRevision, alignment), BooleanArray(lines.size) { dynamic[it] || (objects[it] && TextLayout.pending(lines[it], context.font)) })
        val outlines = ArrayList<Mesh>(lines.size)
        val texts = ArrayList<Mesh>(lines.size)
        for ((index, line) in lines.withIndex()) {
            val side = if (index < front.first.size) front else back
            val properties = if (side === front) entity.front else entity.back
            val number = if (side === front) index else index - front.first.size
            line(Pair(index, true), keys[index]) { build(properties, side, line, number, side === back, outline, true) }?.let { outlines += it }
            line(Pair(index, false), keys[index]) { build(properties, side, line, number, side === back, outline, false) }?.let { texts += it }
        }
        if (texts.isEmpty()) return
        context.renderer[SkyRenderer]?.prepareSolidText()
        system.text.use()
        if (outlines.isNotEmpty()) {
            context.system.set(OUTLINE)
            draw(outlines)
        }
        context.system.set(TEXT)
        draw(texts)
        context.system.reset()
    }

    override fun unload() {
        super.unload()
        blank.clear()
    }

    /** The mesh of a line slot; a line that draws nothing is not built again until its key changes. */
    private fun line(slot: Any, key: Any, build: () -> Mesh?): Mesh? {
        if (blank[slot] == key) return null
        return mesh(slot, key, build).also { if (it == null) blank[slot] = key else blank -= slot }
    }

    /** One line of one side: its outline copies (normal mode) or its fill (polygon offset mode), rendering/text statement 35; null when it draws nothing. */
    private fun build(properties: SignBlockEntity.SignTextProperties, side: Triple<List<ChatComponent>, *, Boolean>, line: ChatComponent, index: Int, back: Boolean, outlineVisible: Boolean, outline: Boolean): Mesh? {
        val colors = BlockEntityRenderLogic.signText(properties.dye, side.third, outlineVisible)
        val passes = BlockEntityRenderLogic.signPasses(colors).filter { it.outline == outline }
        if (passes.isEmpty()) return null
        if (line === EmptyComponent) return null
        val measured = ChatComponentRenderer.render3d(context, PROPERTIES.copy(measure = true), Vec2f.MAX, Measure, line, null)
        val lineWidth = ceil(measured.size.x).toInt()
        if (lineWidth <= 0) return null
        val light = if (colors.fullBright) LightLevel.MAX.index else this.light.index
        val transform = transform(back)
        val x = BlockEntityRenderLogic.signLineX(lineWidth, alignment, maxWidth).toFloat()
        val y = BlockEntityRenderLogic.signLineY(index, hanging)
        val builder = ChunkMeshBuilder(context, 16)
        val pack = if (context.packText == null) null else HeapFloatList(16 * 4 * PackTextQuads.FLOATS)
        for (pass in passes) {
            val text = if (pass.outline) PROPERTIES.copy(forcedColor = argb(pass.color), outline = Vec2f(pass.dx, pass.dy)) else PROPERTIES.copy(fallbackColor = argb(pass.color))
            line(WorldCharConsumer(builder, matrix(transform, x, y), light, pack), text, line)
        }
        if (builder._data == null || builder.data.isEmpty) { // only spaces, or sprites that still load
            builder.drop()
            return null
        }
        val quads = pack?.let { PackTextQuads.Builder(context, PackTextCorners.CLOCKWISE_GLYPH, PackTextCorners.CLOCKWISE_RECTANGLE).build(it.toArray()) }
        return LineMesh(builder.bake().buffer, quads, PackText.light(LightLevel(light.toByte())))
    }

    /** A line and its quads for the text shader of a resource pack with their [light], null while there is none */
    private class LineMesh(buffer: VertexBuffer, val pack: PackTextQuads?, val light: Int) : Mesh(buffer)

    private fun draw(lines: List<Mesh>) {
        val text = context.packText ?: return lines.forEach { it.draw() }
        for ((light, group) in lines.groupBy { (it as LineMesh).light }) {
            val quads = group.mapNotNull { (it as LineMesh).pack }
            if (quads.size != group.size || !text.draw(quads, null, Mat4f(), light, false)) group.forEach { it.draw() }
        }
    }

    private val maxWidth get() = if (hanging) 60 else 90
    private val alignment get() = context.environment.profiles.block.rendering.entities.sign.fontAlignment

    private fun side(text: SignBlockEntity.SignTextProperties, filtering: Boolean) = Triple(text.drawn(filtering) { firstPiece(it, maxWidth, context.font) ?: EmptyComponent }, text.dye, text.glowing)

    private fun angle(): Float {
        val state = entity.state
        val rotation = state.getOrNull(BlockProperties.ROTATION)
        return if (rotation == null || wall) BlockEntityRenderLogic.chestFacingY(state.getFacing()) else 22.5f * rotation
    }

    private fun transform(back: Boolean): Mat4f = MMat4f().apply {
        translateAssign(system.camera(entity.position))
        val angle = rad(-angle())
        if (hanging) {
            translateAssign(Vec3f(0.5f, 0.9375f, 0.5f))
            rotateYAssign(angle)
            translateAssign(Vec3f(0.0f, -0.3125f, 0.0f))
            if (back) rotateYAssign(rad(180.0f))
            translateAssign(Vec3f(0.0f, -0.32f, 0.073f))
            scaleAssign(Vec3f(0.0140625f, -0.0140625f, 0.0140625f))
        } else {
            translateAssign(Vec3f(0.5f, 0.5f, 0.5f))
            rotateYAssign(angle)
            if (wall) translateAssign(Vec3f(0.0f, -0.3125f, -0.4375f))
            if (back) rotateYAssign(rad(180.0f))
            translateAssign(Vec3f(0.0f, 0.33333334f, 0.046666667f))
            scaleAssign(Vec3f(0.010416667f, -0.010416667f, 0.010416667f))
        }
    }.unsafe

    private fun matrix(transform: Mat4f, x: Float, y: Float) = MMat4f(transform).apply {
        translateAssign(Vec3f(x, y, 0.0f))
        scaleAssign(Vec3f(ChatComponentRenderer.TEXT_BLOCK_RESOLUTION.toFloat(), -ChatComponentRenderer.TEXT_BLOCK_RESOLUTION.toFloat(), 1.0f))
        translateAssign(Vec3f(0.0f, 0.0f, -1.0f))
    }.unsafe

    private fun line(consumer: WorldCharConsumer, properties: TextRenderProperties, text: ChatComponent) {
        ChatComponentRenderer.render3d(context, properties, Vec2f.MAX, consumer, text, null)
    }

    private object Measure : CharVertexConsumer {
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    companion object {
        /** The outline pass of glowing text, then the polygon offset text pass: translucent blend with back faces culled. */
        val OUTLINE = RenderSettings(blending = true, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
        val TEXT = OUTLINE.copy(polygonOffset = true, polygonOffsetFactor = 1.0f, polygonOffsetUnit = 10.0f)

        /** No vertical char spacing: the glyphs start at the line's Y (behavior 31) and fit the 9 and 10 pixel line heights. */
        val PROPERTIES = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = false, allowNewLine = false)

        /** The drawn part of a sign line: the first piece of the line split at the sign's maximum [width], null when it splits to nothing */
        fun firstPiece(line: ChatComponent, width: Int, fonts: FontManager): ChatComponent? = TextLayout.split(line, width.toFloat(), fonts).firstOrNull()?.text

        /** Lines with obfuscated text get new glyphs every frame (rendering/text statement 31), so the meshes of those lines are rebuilt every frame */
        fun obfuscated(vararg sides: List<ChatComponent>) = sides.any { side -> side.any { TextLayout.obfuscated(it) } }

        /** The mesh key of [key]; a new one every call when [obfuscated], so the text mesh is never reused */
        fun meshKey(key: Any, obfuscated: Boolean): Any = if (obfuscated) Any() else key

        /** The mesh keys of each line: only lines whose glyphs change every frame get a new key, the others keep theirs while [key] does */
        fun lineKeys(key: Any, dynamic: BooleanArray): List<Any> = List(dynamic.size) { meshKey(Pair(key, it), dynamic[it]) }

        private fun rad(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()
        private fun argb(argb: Int) = RGBAColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)
    }
}
