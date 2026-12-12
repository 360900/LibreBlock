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
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshBuilder
import org.libreblock.gui.rendering.font.WorldCharConsumer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh

/** Front and back text of signs and hanging signs (rendering/block-entity-models, behaviors 27 to 33). */
class SignTextRenderer(entity: SignBlockEntity, context: RenderContext) : MeshBlockEntityRenderer<SignBlockEntity>(entity, context) {
    private val path = entity.state.block.identifier.path
    private val hanging = "hanging" in path
    private val wall = "wall" in path
    private var sides: Any? = null
    private var obfuscated = false
    private var objects = false

    override fun draw(system: BlockEntityRenderSystem) {
        val camera = context.requireSession().camera.entity.renderInfo.position
        val dx = camera.x - (entity.position.x + 0.5)
        val dy = camera.y - (entity.position.y + 0.5)
        val dz = camera.z - (entity.position.z + 0.5)
        val outline = BlockEntityRenderLogic.signOutlineVisible(dx * dx + dy * dy + dz * dz) || system.scoping
        val filtering = context.requireSession().profiles.gui.chat.textFiltering
        val front = side(entity.front, filtering)
        val back = side(entity.back, filtering)
        val sides = Pair(front, back)
        if (sides != this.sides) {
            this.sides = sides
            obfuscated = obfuscated(front.first, back.first)
            objects = (front.first + back.first).any { line -> TextLayout.pieces(line).any { it is ObjectComponent } }
        }
        val obfuscated = obfuscated || (objects && (front.first + back.first).any { TextLayout.pending(it, context.font) })
        val key = meshKey(listOf(front, back, outline, light, context.camera.offset.offset, entity.state, context.fontRevision), obfuscated)
        val outlines = mesh("outline", key) { build(front, back, outline, true) }
        val text = mesh("text", key) { build(front, back, outline, false) } ?: return
        system.text.use()
        if (outlines != null) {
            context.system.reset(blending = true, faceCulling = false, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA)
            outlines.draw()
        }
        context.system.reset(blending = true, faceCulling = false, sourceRGB = BlendingFunctions.SOURCE_ALPHA, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, polygonOffset = true, polygonOffsetFactor = 1.0f, polygonOffsetUnit = 10.0f)
        text.draw()
        context.system.reset()
    }

    /** The outline copies of both sides (normal mode) or their fills (polygon offset mode), rendering/text statement 35. */
    private fun build(front: Triple<List<ChatComponent>, *, Boolean>, back: Triple<List<ChatComponent>, *, Boolean>, outlineVisible: Boolean, outline: Boolean): Mesh? {
        val builder = ChunkMeshBuilder(context, 64)
        val drawn = build(builder, entity.front, front, outlineVisible, false, outline) or build(builder, entity.back, back, outlineVisible, true, outline)
        return if (drawn) builder.bake() else builder.drop().let { null }
    }

    private fun side(text: SignBlockEntity.SignTextProperties, filtering: Boolean) = Triple((if (filtering) text.filtered else text.text).toList(), text.dye, text.glowing)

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

    private fun build(builder: ChunkMeshBuilder, properties: SignBlockEntity.SignTextProperties, side: Triple<List<ChatComponent>, *, Boolean>, outlineVisible: Boolean, back: Boolean, outline: Boolean): Boolean {
        val colors = BlockEntityRenderLogic.signText(properties.dye, properties.glowing, outlineVisible)
        val passes = BlockEntityRenderLogic.signPasses(colors).filter { it.outline == outline }
        if (passes.isEmpty()) return false
        val light = if (colors.fullBright) LightLevel.MAX.index else this.light.index
        val height = if (hanging) 9 else 10
        val width = if (hanging) 60 else 90
        val transform = transform(back)
        var drawn = false
        for ((index, line) in side.first.withIndex()) {
            val measured = ChatComponentRenderer.render3d(context, PROPERTIES, Vec2f(width.toFloat(), height.toFloat()), Measure, line, null)
            val lineWidth = measured.size.x.toInt()
            if (lineWidth <= 0) continue
            val x = BlockEntityRenderLogic.signLineX(lineWidth).toFloat()
            val y = BlockEntityRenderLogic.signLineY(index, hanging)
            for (pass in passes) {
                val properties = if (pass.outline) PROPERTIES.copy(forcedColor = argb(pass.color), outline = Vec2f(pass.dx, pass.dy)) else PROPERTIES.copy(fallbackColor = argb(pass.color))
                line(builder, transform, x, y, light, properties, width, height, line)
            }
            drawn = true
        }
        return drawn
    }

    private fun line(builder: ChunkMeshBuilder, transform: Mat4f, x: Float, y: Float, light: Int, properties: TextRenderProperties, width: Int, height: Int, text: ChatComponent) {
        val matrix = MMat4f(transform).apply {
            translateAssign(Vec3f(x, y, 0.0f))
            scaleAssign(Vec3f(ChatComponentRenderer.TEXT_BLOCK_RESOLUTION.toFloat(), -ChatComponentRenderer.TEXT_BLOCK_RESOLUTION.toFloat(), 1.0f))
            translateAssign(Vec3f(0.0f, 0.0f, -1.0f))
        }
        ChatComponentRenderer.render3d(context, properties, Vec2f(width.toFloat(), height.toFloat()), WorldCharConsumer(builder, matrix.unsafe, light), text, null)
    }

    private object Measure : CharVertexConsumer {
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    companion object {
        /** No vertical char spacing: the glyphs start at the line's Y (behavior 31) and fit the 9 and 10 pixel line heights. */
        val PROPERTIES = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = false, allowNewLine = false)

        /** Lines with obfuscated text get new glyphs every frame (rendering/text statement 31), so their mesh is rebuilt every frame */
        fun obfuscated(vararg sides: List<ChatComponent>) = sides.any { side -> side.any { TextLayout.obfuscated(it) } }

        /** The mesh key of [key]; a new one every call when [obfuscated], so the text mesh is never reused */
        fun meshKey(key: Any, obfuscated: Boolean): Any = if (obfuscated) Any() else key

        private fun rad(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()
        private fun argb(argb: Int) = RGBAColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)
    }
}
