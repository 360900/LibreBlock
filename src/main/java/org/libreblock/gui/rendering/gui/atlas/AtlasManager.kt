/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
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

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.atlas.textures.AtlasTextureManager

/** The GUI atlas elements of [source], the assets of the environment by default */
class AtlasManager(val context: RenderContext, private val source: AssetsManager? = null) {
    val assets: AssetsManager by lazy { source ?: context.environment.assets }
    private val atlas: Map<ResourceLocation, Atlas> = unsafeNull()
    private var loader: AtlasLoader? = AtlasLoader(context) { assets }

    /** The elements and their textures, whose pixels are read; [load] only hands them over */
    private var prepared: Pair<Map<ResourceLocation, Atlas>, AtlasTextureManager>? = null

    /** Reads and decodes everything, on any thread */
    fun prepare() {
        if (prepared == null) prepared = loader!!.prepare()
    }

    /** Makes the atlas usable once its textures are uploaded, on the render thread */
    fun load() {
        prepare()
        val (elements, textures) = prepared!!
        prepared = null
        loader!!.publish()
        textures.load()
        this::atlas.forceSet(elements)
        this.loader = null
    }

    fun load(name: ResourceLocation) {
        val loader = this.loader ?: run {
            if (atlas.containsKey(name)) return
            throw IllegalStateException("Can not load anymore! Is init stage done?")
        }
        loader.load(name)
    }

    fun load(name: ResourceLocation, data: JsonObject) {
        val loader = this.loader ?: run {
            if (atlas.containsKey(name)) return
            throw IllegalStateException("Can not load anymore! Is init stage done?")
        }
        loader.load(name, data)
    }

    operator fun get(atlas: ResourceLocation): Atlas? {
        if (loader != null) throw IllegalStateException("Atlas is still in loading phase!")
        return this.atlas[atlas]
    }

    fun getOrNull(atlas: ResourceLocation): Atlas? {
        if (loader != null) return null
        return this.atlas[atlas]
    }

    fun unload() {
        context.textures.static.unloadAtlas()
    }
}
