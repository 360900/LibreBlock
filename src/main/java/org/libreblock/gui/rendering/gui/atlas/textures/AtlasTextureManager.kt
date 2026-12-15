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
import org.libreblock.gui.rendering.textures.TextureUtil.decodeTexture
import org.libreblock.gui.rendering.textures.TextureUtil.rethrowIfInterrupted
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException

class AtlasTextureManager(private val context: RenderContext) {
    // A null entry is a failed decode, shared by all aliases for this load only.
    private val cache: MutableMap<ResourceLocation, TextureBuffer?> = HashMap()
    private val textures: MutableList<AtlasTexture> = mutableListOf()
    internal var missing: CodeTexturePart? = null
        private set

    private fun readTexture(texture: ResourceLocation, assets: AssetsManager): TextureBuffer? {
        if (texture == MissingTexture.TEXTURE && texture !in assets) return null

        val bytes = assets[texture].use { it.readBytes() }
        return try {
            bytes.decodeTexture()
        } catch (error: IOException) {
            error.rethrowIfInterrupted()
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Failed to decode GUI texture $texture, using the missing sprite: $error" }
            null
        }
    }

    private fun missingSprite(): CodeTexturePart {
        missing?.let { return it }
        val image = MissingTexture.createImage()
        return request(image.size).put(image, Vec2i.EMPTY, image.size).also { missing = it }
    }

    fun add(texture: ResourceLocation, assets: AssetsManager, start: Vec2i, end: Vec2i, resolution: Vec2i): CodeTexturePart {
        if (texture !in cache) cache[texture] = readTexture(texture, assets)
        val buffer = cache[texture] ?: return missingSprite()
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
