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
package org.libreblock.gui.rendering.font.renderer.code

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.LAYER_MAIN
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/** One 8 × 8 sprite glyph of an `object` text component, made of texture layers drawn over each other. */
class ObjectCodePointRenderer(
    private val layers: List<Layer>,
) : CodePointRenderer {
    override val advance get() = SIZE
    override val isSprite get() = true
    override val topOffset get() = -1.0f
    override val quadWidth get() = SIZE
    override val quadHeight get() = SIZE

    override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        val y = position.y + properties.charSpacing.top * scale
        if (shadow != null) {
            consumer.layer(0.0f)
            render(position.x + shadowOffset * scale, y + shadowOffset * scale, shadow, scale, consumer, options)
        }
        consumer.layer(if (shadow != null) LAYER_MAIN else 0.0f)
        render(position.x, y, color, scale, consumer, options)
    }

    private fun render(x: Float, y: Float, color: RGBAColor, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        val start = Vec2f(x, y + topOffset * scale)
        val end = Vec2f(x + SIZE * scale, y + (topOffset + SIZE) * scale)
        for (layer in layers) {
            if (layer.texture.state != DynamicTextureState.LOADED) continue
            consumer.addChar(start, end, layer.texture, layer.uvStart, layer.uvEnd, 0.0f, 0.0f, color, options)
        }
    }

    class Layer(val texture: DynamicTexture, val uvStart: Vec2f, val uvEnd: Vec2f)

    /** Resolves object sprites against the client's assets; unknown atlases give the missing glyph. */
    class Provider(private val context: RenderContext) {
        private val cache: MutableMap<ObjectComponent.ObjectSprite, CodePointRenderer> = ConcurrentHashMap()

        operator fun get(sprite: ObjectComponent.ObjectSprite) = cache.getOrPut(sprite) { create(sprite) }

        private fun create(sprite: ObjectComponent.ObjectSprite): CodePointRenderer = when (sprite) {
            is ObjectComponent.AtlasSprite -> {
                val assets = context.environment.assets
                if (assets.getOrNull(ResourceLocation(sprite.atlas.namespace, "atlases/${sprite.atlas.path}.json")) == null) MISSING
                else ObjectCodePointRenderer(listOfNotNull(texture(sprite.sprite.texture())?.let { Layer(it, Vec2f(0.0f, 0.0f), Vec2f(1.0f, 1.0f)) }))
            }

            is ObjectComponent.PlayerSprite -> {
                val skin = texture((sprite.texture ?: ObjectComponent.defaultSkin(sprite.defaultSkin)).texture())
                ObjectCodePointRenderer(if (skin == null) emptyList() else listOfNotNull(Layer(skin, FACE_START, FACE_END), if (sprite.hat) Layer(skin, HAT_START, HAT_END) else null))
            }
        }

        private fun texture(path: ResourceLocation): DynamicTexture? {
            val data = context.environment.assets.getOrNull(path)?.use { it.readBytes() } ?: return null
            return context.textures.dynamic.push("text-object:$path", async = true) { ByteArrayInputStream(data).readTexture() }
        }
    }

    companion object {
        const val SIZE = 8.0f
        val MISSING = EmptyCodeRenderer(MissingGlyph.ADVANCE)
        private val FACE_START = Vec2f(8.0f / 64, 8.0f / 64)
        private val FACE_END = Vec2f(16.0f / 64, 16.0f / 64)
        private val HAT_START = Vec2f(40.0f / 64, 8.0f / 64)
        private val HAT_END = Vec2f(48.0f / 64, 16.0f / 64)
    }
}
