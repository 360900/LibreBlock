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

package org.libreblock.gui.rendering.gui.gui.screen.edit

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.atlas.AtlasManager

/** Book, page button and sign textures of the editor screens (spec ui/book-sign-edit, Data and identifiers). */
object EditScreenSprites {
    val ATLAS = libreblock("edit/sprites")
    val WOODS = listOf("oak", "spruce", "birch", "acacia", "cherry", "jungle", "dark_oak", "pale_oak", "poplar", "crimson", "warped", "mangrove", "bamboo")

    private fun element(texture: String, width: Int, height: Int, end: Pair<Int, Int> = Pair(width, height)): JsonObject =
        mapOf("0" to mapOf("texture" to texture, "resolution" to listOf(width, height), "start" to listOf(0, 0), "end" to listOf(end.first, end.second)))

    fun register(atlas: AtlasManager) {
        val data: MutableMap<String, Any> = HashMap()
        data["book"] = element("minecraft:gui/book", 256, 256, Pair(EditScreenSpec.BOOK_SIZE, EditScreenSpec.BOOK_SIZE))
        for (name in listOf("page_forward", "page_backward")) {
            data[name] = element("minecraft:gui/sprites/widget/$name", 23, 13)
            data["${name}_highlighted"] = element("minecraft:gui/sprites/widget/${name}_highlighted", 23, 13)
        }
        for (wood in WOODS) {
            data["sign/$wood"] = element("minecraft:${EditScreenSpec.signTexture(false, wood)}", 24, 26)
            data["sign/$wood/wall"] = element("minecraft:${EditScreenSpec.signTexture(false, wood)}", 24, 26, Pair(24, 12))
            data["hanging_sign/$wood"] = element("minecraft:${EditScreenSpec.signTexture(true, wood)}", 16, 16)
        }
        atlas.load(ATLAS, data)
    }

    operator fun get(gui: GUIRenderer, path: String): AtlasElement? = gui.atlas.getOrNull(ATLAS)?.get(path)
}
