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

package org.libreblock.gui.rendering.textures.atlas

import org.libreblock.assets.AssetsManager
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** The twelve sprite atlases of one resource load, with the texture file each sprite came from. */
class TextureAtlasRegistry(val atlases: Map<TextureAtlasType, BuiltTextureAtlas>) {
    private val types: MutableMap<ResourceLocation, TextureAtlasType> = HashMap()
    private val files: Map<ResourceLocation, AtlasSprite> = buildMap {
        for (type in LOOKUP_ORDER) {
            val atlas = atlases[type] ?: continue
            for ((id, sprite) in atlas.sprites) {
                if (id == MissingTexture.ID) continue
                if (putIfAbsent(sprite.file, sprite) == null) types[sprite.file] = type
            }
        }
    }

    val missing: AtlasSprite? get() = atlases[TextureAtlasType.BLOCKS]?.missingSprite

    operator fun get(type: TextureAtlasType): BuiltTextureAtlas? = atlases[type]

    /** The sprite loaded from the texture [file] (`ns:textures/<path>.png`), items and blocks atlases first. */
    operator fun get(file: ResourceLocation): AtlasSprite? = files[file]

    /** The atlas the sprite of [get] belongs to. */
    fun type(file: ResourceLocation): TextureAtlasType? = types[file]

    /** Rule 42: the sprite a block or item model texture [id] names, null for the blocks atlas missing sprite. */
    fun model(id: ResourceLocation): AtlasSprite? {
        if (id == MissingTexture.ID) return null
        return atlases[TextureAtlasType.ITEMS]?.sprites?.get(id) ?: atlases[TextureAtlasType.BLOCKS]?.sprites?.get(id)
    }

    companion object {
        private val LOOKUP_ORDER = listOf(TextureAtlasType.ITEMS, TextureAtlasType.BLOCKS) + TextureAtlasType.ALL.filter { it != TextureAtlasType.ITEMS && it != TextureAtlasType.BLOCKS }

        fun file(id: ResourceLocation) = ResourceLocation(id.namespace, "textures/${id.path}.png")

        fun build(assets: AssetsManager, requestedMipLevel: Int, filtering: TextureFiltering, anisotropy: Int, maxSide: Int): TextureAtlasRegistry {
            val start = System.nanoTime()
            val atlases = TextureAtlasType.ALL.parallelStream().map { type ->
                try {
                    type to BuiltTextureAtlas.build(type, assets, requestedMipLevel, filtering, anisotropy, maxSide, type.vanillaSources, composite = false)
                } catch (error: Throwable) {
                    throw IllegalStateException("Failed to build atlas ${type.atlasId}", error)
                }
            }.toList().toMap()
            Log.log(LogMessageType.LOADING, LogLevels.INFO) { "Built ${atlases.size} texture atlases with ${atlases.values.sumOf { it.sprites.size }} sprites in ${(System.nanoTime() - start) / 1_000_000} ms" }
            return TextureAtlasRegistry(atlases)
        }
    }
}
