/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.gui.rendering.gui.gui.screen.container.recipe

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.atlas.AtlasManager

/** Sprites of the recipe book and its toast (inventory/containers Recipe book, ui/recipe-book rule 31). */
object RecipeBookSprites {
    val ATLAS = libreblock("recipe_book/sprites")
    const val PANEL = "recipe_book"

    private val SPRITES: Map<String, Pair<String, Pair<Int, Int>>> = buildMap {
        fun sprite(path: String, width: Int, height: Int) = put(path, Pair("minecraft:gui/sprites/$path", Pair(width, height)))
        put(PANEL, Pair("minecraft:gui/recipe_book", Pair(256, 256)))
        for (suffix in listOf("", "_highlighted")) {
            sprite("recipe_book/button$suffix", 20, 18)
            sprite("recipe_book/page_forward$suffix", 12, 17)
            sprite("recipe_book/page_backward$suffix", 12, 17)
            for (filter in listOf("filter", "furnace_filter")) {
                sprite("recipe_book/${filter}_enabled$suffix", 26, 16)
                sprite("recipe_book/${filter}_disabled$suffix", 26, 16)
            }
            for (overlay in listOf("crafting_overlay", "crafting_overlay_disabled", "furnace_overlay", "furnace_overlay_disabled")) {
                sprite("recipe_book/$overlay$suffix", 24, 24)
            }
        }
        sprite("recipe_book/tab", 35, 27)
        sprite("recipe_book/tab_selected", 35, 27)
        for (slot in listOf("slot_craftable", "slot_many_craftable", "slot_uncraftable", "slot_many_uncraftable", "slot_highlight_back", "slot_highlight_front")) {
            sprite("recipe_book/$slot", 25, 25)
        }
        sprite("recipe_book/overlay_recipe", 24, 24)
        sprite("toast/recipe", 160, 32)
    }

    fun register(atlas: AtlasManager) {
        val data: MutableMap<String, Any> = HashMap()
        for ((path, sprite) in SPRITES) {
            data[path] = mapOf("0" to mapOf("texture" to sprite.first, "resolution" to listOf(sprite.second.first, sprite.second.second))) as JsonObject
        }
        atlas.load(ATLAS, data)
    }

    operator fun get(gui: GUIRenderer, path: String): AtlasElement? = gui.atlas.getOrNull(ATLAS)?.get(path)
}
