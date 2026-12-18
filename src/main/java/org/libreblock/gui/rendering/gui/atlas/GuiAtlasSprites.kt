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

package org.libreblock.gui.rendering.gui.atlas

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.widgets.GuiSpriteScaling
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import java.util.WeakHashMap

/** Sprites of the GUI atlas that the resource packs' atlas definitions build, as GUI elements. */
object GuiAtlasSprites {
    private class Cache(val atlases: TextureAtlasRegistry) {
        val elements: MutableMap<Pair<ResourceLocation, Vec2i?>, AtlasElement> = HashMap()
    }

    private val cache = WeakHashMap<GUIRenderer, Cache>()

    fun contains(gui: GUIRenderer, id: ResourceLocation) = gui.context.textures.atlases?.get(TextureAtlasType.GUI)?.sprites?.containsKey(id)

    /** Sprite [id], or the atlas's missing sprite when it lacks [id], drawn as [size] (the sprite's own size when null); null before the atlases are built. Its texture may still be uploading. */
    operator fun get(gui: GUIRenderer, id: ResourceLocation, size: Vec2i? = null): AtlasElement? {
        val context = gui.context
        val atlases = context.textures.atlases ?: return null
        val atlas = atlases[TextureAtlasType.GUI] ?: return null
        val element = synchronized(cache) {
            val entry = cache[gui]?.takeIf { it.atlases === atlases } ?: Cache(atlases).also { cache[gui] = it }
            entry.elements.getOrPut(id to size) {
                val sprite = atlas[id]
                val texture = context.textures.static.sprite(TextureAtlasType.GUI, sprite.id)
                AtlasElement(texture, Vec2f(0.0f, 0.0f), Vec2f(1.0f, 1.0f), size ?: Vec2i(sprite.width, sprite.height), null, null, GuiSpriteScaling.of(sprite.metadata.gui.scaling), sprite.metadata.animation?.frameTime)
            }
        }
        if (!element.texture.uploaded && context.preparing == null) context.queue += { context.textures.static.load(null); context.textures.static.upload(null) }
        return element
    }
}
