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

package org.libreblock.gui.rendering.map

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapRecord
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer.Companion.addWhiteRectangle
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import kotlin.math.cos
import kotlin.math.sin

object GuiMapDrawer {

    fun decorationScreenQuad(
        pin: MapPin,
        offsetX: Float,
        offsetY: Float,
        mapScale: Float,
    ): FloatArray {
        val cx = pin.centerX
        val cy = pin.centerY
        val rad = Math.toRadians(pin.angleDegrees.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()

        fun tx(a: Float, b: Float) = offsetX + (cx + a * c - b * s) * mapScale
        fun ty(a: Float, b: Float) = offsetY + (cy + a * s + b * c) * mapScale

        return floatArrayOf(
            tx(-4.5f, -3.5f), ty(-4.5f, -3.5f),
            tx(3.5f, -3.5f), ty(3.5f, -3.5f),
            tx(3.5f, 4.5f), ty(3.5f, 4.5f),
            tx(-4.5f, 4.5f), ty(-4.5f, 4.5f),
        )
    }

    /** Behavior 25: v1 on the top edge, v0 on the bottom edge, in the corner order of [decorationScreenQuad]. */
    fun decorationUV(u0: Float, v0: Float, u1: Float, v1: Float) = PackedUVArray(floatArrayOf(PackedUV(u0, v1).raw, PackedUV(u1, v1).raw, PackedUV(u1, v0).raw, PackedUV(u0, v0).raw))

    fun draw(
        context: RenderContext,
        consumer: GuiVertexConsumer,
        options: GUIVertexOptions?,
        offsetX: Float,
        offsetY: Float,
        scale: Float,
        mapId: Int,
        record: MapRecord,
    ) {
        val session = context.session ?: return
        val entry = session.world.maps.textures.extract(mapId, record)
        val mapTexture = GpuMapTextureBackend.textureOf(entry)?.takeIf { it.state == DynamicTextureState.LOADED } ?: return

        val size = MapRecord.SIZE * scale
        consumer.addQuad(offsetX, offsetY, offsetX + size, offsetY + size, mapTexture, 0.0f, 0.0f, 1.0f, 1.0f, ChatColors.WHITE, options)

        val atlas = context.mapAtlas
        val visible = MapGeometry.visibleDecorations(record, frameOnly = true)
        for (pin in visible) {
            val sprite = atlas.sprite(pin.type)
            val positions = decorationScreenQuad(pin, offsetX, offsetY, scale)
            consumer.addQuad(positions, decorationUV(sprite.transformU(0.0f), sprite.transformV(0.0f), sprite.transformU(1.0f), sprite.transformV(1.0f)), sprite, ChatColors.WHITE, options)

            val name = pin.displayName ?: continue
            val info = TextRenderInfo(MapMeshBuilder.MAX_LABEL_SIZE)
            ChatComponentRenderer.render(TextOffset(), context.font, MapMeshBuilder.LABEL_PROPERTIES, info, null, null, name)
            val layout = MapGeometry.decorationLabel(pin, info.size.x)

            val labelOriginX = offsetX + layout.originX * scale
            val labelOriginY = offsetY + layout.originY * scale
            val labelScale = layout.scale * scale

            consumer.addWhiteRectangle(
                Vec2f(labelOriginX + layout.bgMinX * labelScale, labelOriginY + layout.bgMinY * labelScale),
                Vec2f(labelOriginX + layout.bgMaxX * labelScale, labelOriginY + layout.bgMaxY * labelScale),
                MapMeshBuilder.LABEL_BG_COLOR,
                context.font.whiteGlyph,
                options,
            )

            info.rewind()
            info.size.x = MapMeshBuilder.MAX_LABEL_SIZE.x
            val scaledConsumer = ScaledGuiCharConsumer(consumer, labelOriginX, labelOriginY, labelScale, options)
            ChatComponentRenderer.render(TextOffset(), context.font, MapMeshBuilder.LABEL_PROPERTIES, info, scaledConsumer, options, name)
        }
    }

    private class ScaledGuiCharConsumer(
        private val delegate: GuiVertexConsumer,
        private val originX: Float,
        private val originY: Float,
        private val scale: Float,
        private val defaultOptions: GUIVertexOptions?,
    ) : CharVertexConsumer {
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            delegate.addChar(
                Vec2f(originX + start.x * scale, originY + start.y * scale),
                Vec2f(originX + end.x * scale, originY + end.y * scale),
                texture, uvStart, uvEnd, topShift * scale, bottomShift * scale, tint, options ?: defaultOptions,
            )
        }

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            delegate.addQuad(
                Vec2f(originX + start.x * scale, originY + start.y * scale),
                Vec2f(originX + end.x * scale, originY + end.y * scale),
                tint, options ?: defaultOptions,
            )
        }
    }
}
