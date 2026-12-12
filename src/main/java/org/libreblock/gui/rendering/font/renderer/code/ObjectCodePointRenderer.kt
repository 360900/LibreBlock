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
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.atlas.TextureLookups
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

    /** Whether a layer still waits for its texture; such a glyph has to be drawn again later. */
    val pending get() = layers.any { !it.ready }

    private fun render(x: Float, y: Float, color: RGBAColor, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        val start = Vec2f(x, y + topOffset * scale)
        val end = Vec2f(x + SIZE * scale, y + (topOffset + SIZE) * scale)
        for (layer in layers) {
            if (!layer.ready) continue
            consumer.addChar(start, end, layer.texture, layer.uvStart, layer.uvEnd, 0.0f, 0.0f, color, options)
        }
    }

    /** A region of a texture, in fractions of the image; a static texture maps them into its array layer. */
    class Layer(val texture: ShaderTexture, private val start: Vec2f, private val end: Vec2f) {
        val ready
            get() = when (texture) {
                is DynamicTexture -> texture.state == DynamicTextureState.LOADED
                is Texture -> texture.uploaded
                else -> true
            }
        val uvStart get() = if (texture is Texture) texture.transformUV(start) else start
        val uvEnd get() = if (texture is Texture) texture.transformUV(end) else end
    }

    /** Resolves object sprites against the client's atlases (rendering/textures rule 43); unknown atlases give the missing glyph. */
    class Provider(private val context: RenderContext) {
        private val cache: MutableMap<ObjectComponent.ObjectSprite, CodePointRenderer> = ConcurrentHashMap()
        private var atlases: TextureAtlasRegistry? = null

        operator fun get(sprite: ObjectComponent.ObjectSprite): CodePointRenderer {
            val atlases = context.textures.atlases
            if (atlases !== this.atlases) {
                cache.clear()
                this.atlases = atlases
            }
            if (sprite is ObjectComponent.AtlasSprite && atlases == null) return EMPTY
            return cache.getOrPut(sprite) { create(sprite, atlases) }
        }

        private fun create(sprite: ObjectComponent.ObjectSprite, atlases: TextureAtlasRegistry?): CodePointRenderer = when (sprite) {
            is ObjectComponent.AtlasSprite -> when (val resolved = TextureLookups.resolveTextSprite(atlases!!.atlases, sprite.atlas, sprite.sprite)) {
                is TextureLookups.TextSpriteResolution.Sprite -> ObjectCodePointRenderer(listOf(Layer(texture(atlases, resolved.atlas, resolved.sprite), START, END)))
                TextureLookups.TextSpriteResolution.MissingGlyph -> MISSING
            }

            is ObjectComponent.PlayerSprite -> {
                val skin = texture((sprite.texture ?: ObjectComponent.defaultSkin(sprite.defaultSkin)).texture())
                ObjectCodePointRenderer(if (skin == null) emptyList() else listOfNotNull(Layer(skin, FACE_START, FACE_END), if (sprite.hat) Layer(skin, HAT_START, HAT_END) else null))
            }
        }

        /** The static texture of an atlas sprite, uploaded with the next frame when it is new. */
        private fun texture(atlases: TextureAtlasRegistry, atlas: TextureAtlasType, sprite: AtlasSprite): Texture {
            val textures = context.textures
            if (sprite.id == MissingTexture.ID) return textures.debugTexture
            val texture = if (atlases[sprite.file] === sprite) textures.static.create(sprite.file) else textures.static.create(ResourceLocation(sprite.id.namespace, "text_object/${atlas.atlasId.path}/${sprite.id.path}"), loader = SpriteTextureLoader(sprite))
            if (!texture.uploaded) context.queue += { textures.static.load(null); textures.static.upload(null) }
            return texture
        }

        private fun texture(path: ResourceLocation): DynamicTexture? {
            val data = context.environment.assets.getOrNull(path)?.use { it.readBytes() } ?: return null
            return context.textures.dynamic.push("text-object:$path", async = true) { ByteArrayInputStream(data).readTexture() }
        }
    }

    companion object {
        const val SIZE = 8.0f
        val MISSING = EmptyCodeRenderer(MissingGlyph.ADVANCE)
        private val EMPTY = ObjectCodePointRenderer(emptyList())
        private val START = Vec2f(0.0f, 0.0f)
        private val END = Vec2f(1.0f, 1.0f)
        private val FACE_START = Vec2f(8.0f / 64, 8.0f / 64)
        private val FACE_END = Vec2f(16.0f / 64, 16.0f / 64)
        private val HAT_START = Vec2f(40.0f / 64, 8.0f / 64)
        private val HAT_END = Vec2f(48.0f / 64, 16.0f / 64)
    }
}
