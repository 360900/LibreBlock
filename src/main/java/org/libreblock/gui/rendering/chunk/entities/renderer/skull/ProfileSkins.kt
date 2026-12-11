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
import org.libreblock.gui.rendering.system.base.texture.skin.ExpiringCache
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.minutes

object ProfileSkins {
    private val cache = ExpiringCache<Any, CompletableFuture<PlayerSkin?>?>(5.minutes)

    /** The texture a profile's player head draws once loaded: its `texture` override, else its skin (unsigned textures accepted); null when it has neither or it is still loading. */
    fun resolve(context: RenderContext, profile: Any?): DynamicTexture? {
        BlockEntityRenderLogic.profileOverride(profile)?.let { file ->
            val path = ResourceLocation.of(file)
            return context.textures.dynamic.push(path) { context.environment.assets[path].readTexture() }
        }
        if (profile == null) return null
        return cache.getOrPut(profile) { lookup(context, profile) }?.getNow(null)?.texture
    }

    private fun lookup(context: RenderContext, profile: Any): CompletableFuture<PlayerSkin?>? {
        val properties = (profile as? Map<*, *>)?.get("properties") as? List<*> ?: return null
        val property = properties.firstOrNull { (it as? Map<*, *>)?.get("name") == PlayerProperties.TEXTURE_PROPERTIES } as? Map<*, *> ?: return null
        val textures = runCatching { PlayerTextures.of(property["value"].toString(), property["signature"]?.toString()) }.getOrNull()?.takeIf { it.skin != null } ?: return null
        return context.textures.skins.lookup(BlockEntityRenderLogic.profileUuid(profile), textures)
    }
}
