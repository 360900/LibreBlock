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

package org.libreblock.gui.rendering.chunk.entities.renderer.skull

import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.entities.entities.player.properties.textures.PlayerTextures
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture

object ProfileSkins {

    /** The texture a profile's player head draws once loaded: its `texture` override, else its signed skin; null when it has neither. */
    fun resolve(context: RenderContext, profile: Any?): DynamicTexture? {
        BlockEntityRenderLogic.profileOverride(profile)?.let { file ->
            val path = ResourceLocation.of(file)
            return context.textures.dynamic.push(path) { context.environment.assets[path].readTexture() }
        }
        val (value, signature) = BlockEntityRenderLogic.profileTextures(profile) ?: return null
        val textures = runCatching { PlayerTextures.of(value, signature) }.getOrNull()?.takeIf { it.skin != null } ?: return null
        return context.textures.skins.getSkin(BlockEntityRenderLogic.profileUuid(profile), PlayerProperties(textures), fetch = false)?.texture
    }
}
