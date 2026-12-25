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

import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapRecord
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.Mesh

/** The meshes of the maps drawn last, one for all frames that show the same map. Only used on the render thread. */
class MapMeshes(private val context: RenderContext, private val atlas: MapDecorationsAtlas) {
    private val meshes = LinkedHashMap<Key, Entry>(16, 0.75f, true)

    private data class Key(val mapId: Int?, val frameOnly: Boolean, val handBackground: Boolean)

    /** What the [mesh] was built from; the colors are only in the texture. */
    private class Entry(val mesh: Mesh, val record: Boolean, val decorations: List<MapPin>?, val texture: Int?, val fonts: Int, val changing: Boolean)

    fun get(mapId: Int?, record: MapRecord?, texture: ShaderTexture?, frameOnly: Boolean, handBackground: Boolean): Mesh {
        val key = Key(mapId, frameOnly, handBackground)
        val decorations = record?.decorations
        val shaderId = texture?.shaderId
        val fonts = context.fontRevision
        meshes[key]?.let { if (!it.changing && it.record == (record != null) && it.texture == shaderId && it.fonts == fonts && it.decorations == decorations) return it.mesh }

        val changing = decorations?.any { pin -> pin.displayName?.let { TextLayout.obfuscated(it) || TextLayout.pending(it, context.font) } == true } == true
        val mesh = MapMeshBuilder(context).apply { addMapContent(record, texture, atlas, frameOnly, handBackground) }.bake()
        mesh.load()
        meshes.put(key, Entry(mesh, record != null, decorations, shaderId, fonts, changing))?.mesh?.unload()
        if (meshes.size > MAX) meshes.pollFirstEntry()!!.value.mesh.unload()
        return mesh
    }

    fun unload() {
        for (entry in meshes.values) entry.mesh.unload()
        meshes.clear()
    }

    companion object {
        const val MAX = 4096
    }
}
