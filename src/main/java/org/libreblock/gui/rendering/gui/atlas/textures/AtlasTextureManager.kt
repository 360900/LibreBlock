/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.atlas.textures

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.LoadedSprite
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.PendingSprite
import org.libreblock.gui.rendering.textures.atlas.SpriteLoader
import org.libreblock.gui.rendering.textures.atlas.SpriteMetadata
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.atlas.TextureMetadataParser
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class AtlasTextureManager(private val context: RenderContext, private val atlas: (() -> BuiltTextureAtlas?)? = null) {
    // null: no sprite, drawn as the missing sprite
    private val cache: MutableMap<ResourceLocation, LoadedSprite?> = HashMap()
    private val textures: MutableList<AtlasTexture> = mutableListOf()
    private val missing: MutableMap<TextureSampler, CodeTexturePart> = HashMap()
    private val sprites: MutableMap<ResourceLocation, Pair<Texture, AtlasSprite>> = HashMap()

    private fun missingSprite(sampler: TextureSampler): CodeTexturePart {
        missing[sampler]?.let { return it }
        val image = MissingTexture.createImage()
        return request(image.size, sampler).put(image, Vec2i.EMPTY, image.size).also { missing[sampler] = it }
    }

    /** The image of [texture] with its metadata from its own or a higher layer, or null when it yields no sprite */
    fun sprite(texture: ResourceLocation, assets: AssetsManager): LoadedSprite? {
        if (texture !in cache) cache[texture] = if (isGuiSprite(texture)) SpriteLoader.loadSprite(PendingSprite.File(texture, texture), assets, readsGuiMeta = true) else standalone(texture, assets)
        return cache[texture]
    }

    /** The GUI atlas sprite the file [texture] names, showing its current frame; null when it names none */
    fun gui(texture: ResourceLocation): Pair<Texture, AtlasSprite>? {
        val id = spriteId(texture) ?: return null
        val sprite = atlas?.invoke()?.get(id) ?: return null
        return sprites.getOrPut(id) { Pair(Texture(SpriteTextureLoader(TextureAtlasType.GUI, sprite.id, sprite), 0), sprite) }
    }

    /** GUI atlas sprite files; everything else is a standalone texture */
    private fun isGuiSprite(texture: ResourceLocation) = spriteId(texture) != null

    /** A standalone texture reads only its metadata's texture section; the missing sprite needs no file */
    private fun standalone(texture: ResourceLocation, assets: AssetsManager): LoadedSprite? {
        val resource = TextureAssetAccess.getTopWithMeta(assets, texture) ?: return null.also { if (texture != MissingTexture.TEXTURE) Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Missing GUI texture $texture, using the missing sprite" } }
        return try {
            val metadata = SpriteMetadata(texture = TextureMetadataParser.parseTextureOnly(resource.meta))
            val sheet = TextureAssetAccess.decodePngRgba(resource.data)
            LoadedSprite(texture, texture, sheet, sheet.size.x, sheet.size.y, metadata, null)
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Failed to load GUI texture $texture, using the missing sprite: $error" }
            null
        }
    }

    fun add(sprite: LoadedSprite?, texture: ResourceLocation, start: Vec2i, end: Vec2i, resolution: Vec2i): CodeTexturePart {
        val sampler = when {
            isGuiSprite(texture) -> TextureSampler.GUI
            sprite != null -> TextureSampler.of(sprite.metadata.texture)
            else -> TextureSampler.STANDALONE
        }
        val buffer = sprite?.sheet ?: return missingSprite(sampler)
        val (realStart, size) = region(buffer.size, start, end, resolution)

        val target = request(size, sampler)

        return target.put(buffer, realStart, size)
    }

    private fun request(size: Vec2i, sampler: TextureSampler): Target {
        for (texture in textures) {
            val offset = texture.request(size) ?: continue
            return Target(texture, offset)
        }

        val target = createTarget(size, sampler)
        this.textures += target.texture

        return target
    }

    private fun createTarget(minSize: Vec2i, sampler: TextureSampler): Target {
        // TODO: create larger atlases to optimize space
        return Target(AtlasTexture(minSize, sampler), Vec2i.EMPTY)
    }

    /** Decodes the textures; their animations start with [load] */
    fun prepare() {
        (textures.map { it.texture } + sprites.values.map { it.first }).parallelStream().forEach { it.prepare(context) }
    }

    fun load() {
        for ((texture, _) in sprites.values) texture.animation?.let(context.textures.static.animator::add)
        for (texture in textures) {
            context.textures.static.pushAtlas(texture.texture)
        }
        for ((texture, _) in sprites.values) context.textures.static.pushAtlas(texture)
        this.sprites.clear()
        this.cache.clear()
        this.missing.clear()
        this.textures.clear()
    }

    companion object {
        private const val SPRITES = "textures/gui/sprites/"
        private const val EFFECTS = "textures/mob_effect/"

        /** The id the GUI atlas gives the file [texture], null for a standalone texture */
        fun spriteId(texture: ResourceLocation): ResourceLocation? {
            val path = texture.path.removeSuffix(".png")
            return when {
                path.startsWith(SPRITES) -> ResourceLocation(texture.namespace, path.removePrefix(SPRITES))
                path.startsWith(EFFECTS) -> ResourceLocation(texture.namespace, path.removePrefix("textures/"))
                else -> null
            }
        }

        /** The start and size in a [texture] sized image of the part [start] to [end] of an image declared as [resolution], in proportion, so an image smaller than declared still maps to whole pixels. */
        fun region(texture: Vec2i, start: Vec2i, end: Vec2i, resolution: Vec2i): Pair<Vec2i, Vec2i> {
            val realStart = start * texture / resolution
            return Pair(realStart, end * texture / resolution - realStart)
        }
    }

    private data class Target(
        val texture: AtlasTexture,
        val offset: Vec2i,
    ) {

        fun put(source: TextureBuffer, start: Vec2i, size: Vec2i): CodeTexturePart {
            return texture.put(offset, source, start, size)
        }
    }
}
