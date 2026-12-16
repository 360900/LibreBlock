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
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.textures.atlas.LoadedSprite
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.PendingSprite
import org.libreblock.gui.rendering.textures.atlas.SpriteLoader
import org.libreblock.gui.rendering.textures.atlas.SpriteMetadata
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import org.libreblock.gui.rendering.textures.atlas.TextureMetadataParser
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class AtlasTextureManager(private val context: RenderContext) {
    // null: no sprite, drawn as the missing sprite
    private val cache: MutableMap<ResourceLocation, LoadedSprite?> = HashMap()
    private val textures: MutableList<AtlasTexture> = mutableListOf()
    private var missing: CodeTexturePart? = null

    private fun missingSprite(): CodeTexturePart {
        missing?.let { return it }
        val image = MissingTexture.createImage()
        return request(image.size).put(image, Vec2i.EMPTY, image.size).also { missing = it }
    }

    /** The image of [texture] with its metadata from its own or a higher layer, or null when it yields no sprite */
    fun sprite(texture: ResourceLocation, assets: AssetsManager): LoadedSprite? {
        if (texture !in cache) cache[texture] = if (texture.isGuiSprite()) SpriteLoader.loadSprite(PendingSprite.File(texture, texture), assets, readsGuiMeta = true) else standalone(texture, assets)
        return cache[texture]
    }

    /** GUI atlas sprite files; everything else is a standalone texture */
    private fun ResourceLocation.isGuiSprite() = path.startsWith("textures/gui/sprites/") || path.startsWith("textures/mob_effect/")

    /** A standalone texture reads only its metadata's texture section */
    private fun standalone(texture: ResourceLocation, assets: AssetsManager): LoadedSprite? {
        val resource = TextureAssetAccess.getTopWithMeta(assets, texture) ?: return null.also { Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Missing GUI texture $texture, using the missing sprite" } }
        return try {
            val metadata = SpriteMetadata(texture = TextureMetadataParser.parseTextureOnly(resource.meta))
            val sheet = TextureAssetAccess.decodePngRgba(resource.data)
            LoadedSprite(texture, texture, sheet, sheet.size.x, sheet.size.y, metadata, null)
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Failed to load GUI texture $texture, using the missing sprite: $error" }
            null
        }
    }

    fun add(sprite: LoadedSprite?, start: Vec2i, end: Vec2i, resolution: Vec2i): CodeTexturePart {
        val buffer = sprite?.sheet ?: return missingSprite()
        val (realStart, size) = region(buffer.size, start, end, resolution)

        val target = request(size)

        return target.put(buffer, realStart, size)
    }

    private fun request(size: Vec2i): Target {
        for (texture in textures) {
            val offset = texture.request(size) ?: continue
            return Target(texture, offset)
        }

        val target = createTarget(size)
        this.textures += target.texture

        return target
    }

    private fun createTarget(minSize: Vec2i): Target {
        // TODO: create larger atlases to optimize space
        return Target(AtlasTexture(minSize), Vec2i.EMPTY)
    }


    fun load() {
        for (texture in textures) {
            context.textures.static.pushAtlas(texture.texture)
        }
        this.cache.clear()
        this.missing = null
        this.textures.clear()
    }

    companion object {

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
