/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.particle

import com.fasterxml.jackson.databind.JsonNode
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException

/** The texture list of every particle type, from the topmost `particles/<path>.json` of the packs. */
class ParticleDefinitions {
    @Volatile
    private var lists = ParticleSprites.DEFAULTS

    /** Every sprite a list names. */
    val names: Set<ResourceLocation> get() = lists.values.flatMapTo(LinkedHashSet()) { it.names }

    /** The list of [type]; null for a type that uses none. */
    operator fun get(type: ResourceLocation): ParticleSprites? = lists[type]

    fun require(type: ResourceLocation) = get(type) ?: throw IllegalStateException("No texture list for particle $type")

    /** Replaces the lists of the files that were read; a type without a file keeps its last list. */
    fun apply(read: Map<ResourceLocation, ParticleSprites>) {
        lists = lists + read
    }

    companion object {
        private const val DIRECTORY = "particles/"
        private const val SUFFIX = ".json"
        private const val TEXTURES = "textures"

        /** What is used where no renderer has its own lists. */
        val DEFAULT = ParticleDefinitions()
        private val MISSING = ParticleSprites(listOf(MissingTexture.ID))

        fun read(assets: AssetsManager): Map<ResourceLocation, ParticleSprites> {
            val lists = HashMap<ResourceLocation, ParticleSprites>()
            for (file in assets.listAssets(DIRECTORY, SUFFIX)) {
                val type = ResourceLocation(file.namespace, file.path.removePrefix(DIRECTORY).removeSuffix(SUFFIX))
                if (type !in ParticleSprites.DEFAULTS) {
                    Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Redundant texture list for particle: $type" }
                    continue
                }
                val bytes = try {
                    assets[file].use { it.readBytes() }
                } catch (error: IOException) {
                    throw IOException("Failed to load description for particle $type", error)
                }
                lists[type] = parse(bytes)
            }
            return lists
        }

        fun parse(json: ByteArray): ParticleSprites {
            val textures = TextureAssetAccess.parseStrictObject(json)[TEXTURES] ?: return MISSING
            if (!textures.isArray) throw IOException("$TEXTURES is not a list: $textures")
            if (textures.isEmpty) return MISSING
            return ParticleSprites(textures.map(::texture))
        }

        private fun texture(node: JsonNode): ResourceLocation {
            if (!node.isTextual && !node.isNumber && !node.isBoolean) throw IOException("Not a texture id: $node")
            return ResourceLocationUtil.identifier(node.asText())
        }

        /** One warning for the textures of [read] that are not among [sprites] of the particles atlas. */
        fun warnMissing(read: Map<ResourceLocation, ParticleSprites>, sprites: Set<ResourceLocation>) {
            val missing = read.values.flatMapTo(LinkedHashSet()) { it.names }.filter { it != MissingTexture.ID && it !in sprites }
            if (missing.isEmpty()) return
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Missing particle sprites: ${missing.sortedWith(TextureAssetAccess.ID_COMPARATOR).joinToString(",")}" }
        }
    }
}
