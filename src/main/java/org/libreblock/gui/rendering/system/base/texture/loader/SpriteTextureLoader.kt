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

package org.libreblock.gui.rendering.system.base.texture.loader

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType

/** Sprite [id] of [atlas] in the current atlases, or always [bound]; a null [atlas] looks up a model texture. */
data class SpriteTextureLoader(val atlas: TextureAtlasType?, val id: ResourceLocation, private val bound: AtlasSprite? = null) : TextureLoader {

    fun sprite(context: RenderContext, atlases: TextureAtlasRegistry?, levels: Int = context.textures.static.mipmaps): AtlasSprite {
        if (bound != null) return bound
        val sprite = if (atlas == null) atlases?.model(id) ?: atlases?.missing else atlases?.get(atlas)?.get(id)
        return sprite ?: MissingTexture.sprite(levels)
    }

    override fun load(context: RenderContext) = load(context, context.textures.atlases)

    fun load(context: RenderContext, atlases: TextureAtlasRegistry?) = sprite(context, atlases).let { TextureLoaderResult(it.mipChain[0], it.metadata.texture) }

    override fun toString() = if (atlas == null) id.toString() else "${atlas.atlasId}:$id"
}
