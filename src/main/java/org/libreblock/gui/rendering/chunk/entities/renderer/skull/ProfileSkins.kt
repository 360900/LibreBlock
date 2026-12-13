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

import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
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

    /** The texture a profile's player head draws once loaded: its `texture` override, else the skin of its resolved profile (unsigned textures accepted); null while loading. */
    fun resolve(context: RenderContext, profile: Any?): DynamicTexture? {
        BlockEntityRenderLogic.profileOverride(profile)?.let { file ->
            val path = ResourceLocation.of(file)
            return context.textures.dynamic.push(path) { context.environment.assets[path].readTexture() }
        }
        if (profile == null) return null
        return cache.getOrPut(profile) { lookup(context, profile) }?.getNow(null)?.texture
    }

    private fun lookup(context: RenderContext, profile: Any): CompletableFuture<PlayerSkin?>? {
        val resolvable = profile(profile) ?: return null
        return context.textures.skins.lookup(resolvable, context.session?.tabList)
    }

    /** The resolvable profile of a head: a name, or a profile with name, id and properties; dynamic with no properties and exactly one of name or id (rendering/skins-capes statement 13). */
    fun profile(profile: Any): ResolvableProfile? {
        if (profile is String) return ResolvableProfile(null, profile, emptyList(), dynamic = true)
        if (profile !is Map<*, *>) return null
        val uuid = BlockEntityRenderLogic.profileId(profile["id"] ?: profile["uuid"])
        val name = profile["name"] as? String
        val properties = (profile["properties"] as? List<*>)?.mapNotNull { property -> (property as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value } } ?: emptyList()
        return ResolvableProfile(uuid, name, properties, dynamic = profile["complete"] != true && properties.isEmpty() && (uuid == null) != (name == null))
    }
}
