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
import java.util.concurrent.ConcurrentHashMap

/** The twelve sprite atlases of one resource load, built from [assets]. */
class TextureAtlasRegistry(val atlases: Map<TextureAtlasType, BuiltTextureAtlas>, val assets: AssetsManager? = null) {
    val missing: AtlasSprite? get() = atlases[TextureAtlasType.BLOCKS]?.missingSprite

    private val kept = ConcurrentHashMap<Any, Any>()

    /** What [owner] made from these atlases; it is kept here, so that the texels of its sprites go with the atlases */
    @Suppress("UNCHECKED_CAST")
    fun <T : Any> kept(owner: Any, create: () -> T): T = kept.computeIfAbsent(owner) { create() } as T

    operator fun get(type: TextureAtlasType): BuiltTextureAtlas? = atlases[type]

    /** Rule 42: the sprite a block or item model texture [id] names, null for the blocks atlas missing sprite. */
    fun model(id: ResourceLocation): AtlasSprite? {
        if (id == MissingTexture.ID) return null
        return atlases[TextureAtlasType.ITEMS]?.sprites?.get(id) ?: atlases[TextureAtlasType.BLOCKS]?.sprites?.get(id)
    }

    /** Gives up the texels the GPU has as well, once another registry is about to replace this one */
    fun release() {
        for (atlas in atlases.values) for (sprite in atlas.sprites.values) sprite.release()
    }

    /** The atlas holding the sprite [id], in model lookup order. */
    fun spriteAtlas(id: ResourceLocation): TextureAtlasType? {
        for (type in LOOKUP_ORDER) if (atlases[type]?.sprites?.containsKey(id) == true) return type
        return null
    }

    companion object {
        private val LOOKUP_ORDER = listOf(TextureAtlasType.ITEMS, TextureAtlasType.BLOCKS) + TextureAtlasType.ALL.filter { it != TextureAtlasType.ITEMS && it != TextureAtlasType.BLOCKS }

        fun file(id: ResourceLocation) = ResourceLocation(id.namespace, "textures/${id.path}.png")

        /** Every id is missing: what a session draws with until the recovery of a failed [build] replaced it. */
        fun empty(assets: AssetsManager) = TextureAtlasRegistry(TextureAtlasType.ALL.associateWith { BuiltTextureAtlas.buildFromLoaded(it, listOf(SpriteLoader.createMissingSprite()), composite = false) }, assets)

        fun build(assets: AssetsManager, requestedMipLevel: Int, filtering: TextureFiltering, anisotropy: Int, maxSide: Int, memory: TextureMemory = TextureMemory()): TextureAtlasRegistry {
            val start = System.nanoTime()
            val atlases = ParallelLoad.map(TextureAtlasType.ALL, { "Failed to build atlas ${it.atlasId}" }) { type ->
                type to BuiltTextureAtlas.build(type, assets, requestedMipLevel, filtering, anisotropy, maxSide, type.vanillaSources, composite = false, memory)
            }.toMap()
            Log.log(LogMessageType.LOADING, LogLevels.INFO) { "Built ${atlases.size} texture atlases with ${atlases.values.sumOf { it.sprites.size }} sprites in ${(System.nanoTime() - start) / 1_000_000} ms" }
            return TextureAtlasRegistry(atlases, assets)
        }
    }
}
