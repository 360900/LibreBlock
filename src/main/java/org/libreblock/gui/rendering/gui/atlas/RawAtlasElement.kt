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

package org.libreblock.gui.rendering.gui.atlas

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.atlas.textures.AtlasTextureManager
import org.libreblock.gui.rendering.gui.widgets.GuiSpriteScaling
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureMetadataParser
import org.libreblock.gui.rendering.util.vec.vec2.Vec2iUtil.toVec2i
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import it.unimi.dsi.fastutil.ints.Int2ObjectMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

class RawAtlasElement(
    val texture: ResourceLocation,
    val resolution: Vec2i = RESOLUTION,
    val start: Vec2i = START,
    val end: Vec2i = resolution,
    val slots: Int2ObjectMap<AtlasArea>?,
    val areas: Map<String, AtlasArea>?,
    val assets: AssetsManager, // used for caching
    val scaling: GuiSpriteScaling = GuiSpriteScaling.Stretch,
) {

    fun load(textures: AtlasTextureManager): AtlasElement {
        val part = textures.add(texture, assets, start, end, resolution)
        val missing = part === textures.missing || texture == MissingTexture.TEXTURE
        return AtlasElement(part.texture, part.uvStart, part.uvEnd, end - start, slots, areas, if (missing) GuiSpriteScaling.Stretch else scaling)
    }

    companion object {
        val RESOLUTION = Vec2i(256, 256)
        val START = Vec2i(0, 0)


        private fun Any.toAreas(): Map<String, AtlasArea> {
            if (this !is Map<*, *>) throw IllegalArgumentException("Not a JsonObject!")
            val areas: MutableMap<String, AtlasArea> = HashMap()

            for ((name, data) in this) {
                areas[name.toString()] = AtlasArea.deserialize(data.unsafeCast())
            }
            return areas
        }

        private fun Any.toSlots(): Int2ObjectMap<AtlasArea> {
            if (this !is Map<*, *>) throw IllegalArgumentException("Not a JsonObject!")
            val areas = Int2ObjectOpenHashMap<AtlasArea>()

            for ((id, data) in this) {
                areas[id.toInt()] = AtlasArea.deserialize(data.unsafeCast())
            }
            return areas
        }

        fun deserialize(texture: ResourceLocation, assets: AssetsManager, data: JsonObject): RawAtlasElement {
            val resolution = data["resolution"]?.toVec2i() ?: RESOLUTION
            val start = data["start"]?.toVec2i() ?: START
            val end = data["end"]?.toVec2i() ?: resolution

            val slots = data["slots"]?.toSlots()
            val areas = data["areas"]?.toAreas()

            val scaling = if (start == START && end == resolution) readScaling(texture, assets) else GuiSpriteScaling.Stretch

            return RawAtlasElement(texture, resolution, start, end, slots, areas, assets, scaling)
        }

        private fun readScaling(texture: ResourceLocation, assets: AssetsManager): GuiSpriteScaling = try {
            GuiSpriteScaling.of(TextureMetadataParser.parseGuiScaling(assets.getOrNull("$texture.mcmeta".toResourceLocation())?.use { it.readBytes() }))
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Invalid GUI scaling of $texture: $error" }
            GuiSpriteScaling.Stretch
        }
    }
}
