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

package org.libreblock.gui.rendering.shader.pack.model

import it.unimi.dsi.fastutil.ints.Int2ObjectMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.libreblock.gui.rendering.RenderContext

/** The [PackPlace] of each uploaded texture by its shader id, on any thread */
class PackPlaces(private val context: RenderContext) {
    private class Places(val revision: Int, val places: Int2ObjectMap<PackPlace>)

    @Volatile
    private var current: Places? = null

    fun get(): Int2ObjectMap<PackPlace> {
        val static = context.textures.static
        val revision = static.revision
        current?.let { if (it.revision == revision) return it.places }
        val places = Int2ObjectOpenHashMap<PackPlace>()
        for (texture in static.uploaded()) if (texture.uploaded) places.put(texture.shaderId, PackPlace.of(texture))
        current = Places(revision, places)
        return places
    }
}
