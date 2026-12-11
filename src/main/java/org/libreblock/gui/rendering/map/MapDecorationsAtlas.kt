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

package org.libreblock.gui.rendering.map

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture

class MapDecorationsAtlas(private val context: RenderContext) {
    private val sprites = HashMap<ResourceLocation, Texture>()
    lateinit var background: Texture
        private set
    lateinit var backgroundCheckerboard: Texture
        private set
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        val static = context.textures.static
        background = static.create(BACKGROUND, mipmaps = false)
        backgroundCheckerboard = static.create(BACKGROUND_CHECKERBOARD, mipmaps = false)

        for (type in MapPinTypes.VALUES) {
            val spriteId = type.spriteId
            if (spriteId in sprites) continue
            val path = minecraft("map/decorations/${type.asset}").texture()
            sprites[spriteId] = static.create(path, mipmaps = false)
        }
    }

    fun sprite(id: ResourceLocation): Texture = sprites[id] ?: context.textures.debugTexture

    fun sprite(type: MapPinTypes): Texture = sprite(type.spriteId)

    fun unload() {
        sprites.clear()
        loaded = false
    }

    companion object {
        val BACKGROUND = minecraft("map/map_background").texture()
        val BACKGROUND_CHECKERBOARD = minecraft("map/map_background_checkerboard").texture()
    }
}
