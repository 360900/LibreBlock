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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.MutableJsonObject
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil.extend
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.atlas.textures.AtlasTextureManager
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.AtlasStitcher
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class AtlasLoader(val context: RenderContext, private val source: () -> AssetsManager) {
    private val assets get() = source()
    private val raw: MutableMap<ResourceLocation, Map<String, RawAtlasElement>> = HashMap()

    /** The GUI atlas of [assets]; null when it can not be built, the sprite files are then drawn as they are */
    private val built = lazy {
        context.textures.atlases?.takeIf { it.assets === assets }?.get(TextureAtlasType.GUI) ?: try {
            BuiltTextureAtlas.build(TextureAtlasType.GUI, assets, maxSide = AtlasStitcher.computeMaxAtlasSide(context.system.maxTextureSize, context.system.maxSingleAllocationBytes), base = TextureAtlasType.GUI.vanillaSources, composite = false)
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not build the GUI atlas: $error" }
            null
        }
    }
    private val gui: BuiltTextureAtlas? by built

    /** Makes the GUI atlas the one whose animations run, if an element asked for it */
    fun publish() {
        if (built.isInitialized()) context.textures.gui = gui
    }

    private fun exists(texture: ResourceLocation) = texture == MissingTexture.TEXTURE || TextureAssetAccess.existsTop(assets, texture) || AtlasTextureManager.spriteId(texture)?.let { gui?.contains(it) } == true

    fun loadElement(data: JsonObject): RawAtlasElement? {
        val textureName = data["texture"]?.toResourceLocation()?.texture() ?: throw IllegalArgumentException("Missing texture!")

        if (!exists(textureName)) return null

        return RawAtlasElement.deserialize(textureName, assets, data)
    }

    fun loadElement(data: JsonObject, packFormat: Int): RawAtlasElement? {
        var previous: JsonObject? = null
        var previousFormat = -1
        for ((format, data) in data) {
            val format = format.toInt()
            if (format > packFormat) continue
            if (format < previousFormat) continue

            previousFormat = format
            previous = data.unsafeCast()
        }
        return previous?.let { loadElement(it) }
    }

    fun load(name: ResourceLocation, data: JsonObject) {
        val elements: MutableMap<String, RawAtlasElement> = hashMapOf()

        for ((id, element) in data) {
            elements[id] = loadElement(element.unsafeCast(), assets.properties!!.pack.format) ?: continue
        }

        raw[name] = elements
    }

    fun load(name: ResourceLocation) {
        val all = assets.getAllOrNull(name.atlas()) ?: return
        val data: MutableJsonObject = mutableMapOf()

        for (file in all) {
            data += file.readJsonObject()
        }

        load(name, data)
    }

    /** The elements by atlas, with the decoded textures they use */
    fun prepare(): Pair<Map<ResourceLocation, Atlas>, AtlasTextureManager> {
        val map: MutableMap<ResourceLocation, Atlas> = HashMap()
        val textures = AtlasTextureManager(context) { gui }

        for ((atlasName, atlas) in this.raw) {
            val data: MutableMap<String, AtlasElement> = HashMap()

            for ((elementName, element) in atlas) {
                if (!exists(element.texture)) continue // the packs changed since the element was registered
                data[elementName] = element.load(textures)
            }
            map[atlasName] = Atlas(data)
        }

        textures.prepare()

        return Pair(map, textures)
    }

    fun ResourceLocation.atlas(): ResourceLocation {
        return this.extend(prefix = "gui/atlas/", suffix = ".json")
    }
}
