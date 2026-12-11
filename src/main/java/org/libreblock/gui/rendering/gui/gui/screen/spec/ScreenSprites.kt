/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement

/** Sprites and whole textures of the non-container screens (spec ui/screens, Data and identifiers). */
object ScreenSprites {
    val ATLAS = libreblock("screen/sprites")

    const val MENU_BACKGROUND = "textures/gui/menu_background"
    const val IN_WORLD_MENU_BACKGROUND = "textures/gui/inworld_menu_background"
    const val HEADER_SEPARATOR = "textures/gui/header_separator"
    const val FOOTER_SEPARATOR = "textures/gui/footer_separator"
    const val TAB_HEADER_BACKGROUND = "textures/gui/tab_header_background"
    const val LOGO = "textures/gui/title/minecraft"
    const val MINCERAFT = "textures/gui/title/minceraft"
    const val EDITION = "textures/gui/title/edition"
    const val MOJANG_STUDIOS = "textures/gui/title/mojangstudios"
    const val BOOK = "textures/gui/book"
    const val ADVANCEMENT_WINDOW = "textures/gui/advancements/window"
    const val PANORAMA = "textures/gui/title/background/panorama_"
    private val WHOLE = Pair(Pair(1, 1), Pair(1, 1))

    /** Whole textures: path to (resolution, used part). Resolution 1 by 1 takes the whole image whatever its size. */
    private val TEXTURES: Map<String, Pair<Pair<Int, Int>, Pair<Int, Int>>> = mapOf(
        MENU_BACKGROUND to WHOLE,
        IN_WORLD_MENU_BACKGROUND to WHOLE,
        HEADER_SEPARATOR to WHOLE,
        FOOTER_SEPARATOR to WHOLE,
        TAB_HEADER_BACKGROUND to WHOLE,
        MOJANG_STUDIOS to WHOLE,
        LOGO to Pair(Pair(256, 64), Pair(256, 44)),
        MINCERAFT to Pair(Pair(256, 64), Pair(256, 44)),
        EDITION to Pair(Pair(128, 16), Pair(128, 14)),
        BOOK to Pair(Pair(256, 256), Pair(192, 192)),
        ADVANCEMENT_WINDOW to Pair(Pair(256, 256), Pair(252, 140)),
    ) + List(6) { "$PANORAMA$it" to WHOLE } + ("${PANORAMA}overlay" to WHOLE) + BookSignSpec.WOODS.flatMap { listOf(BookSignSpec.signTexture(it, false) to WHOLE, BookSignSpec.signTexture(it, true) to WHOLE) }

    private val SPRITES: List<String> = buildList {
        for (name in listOf("button", "button_highlighted", "button_disabled", "text_field", "text_field_highlighted")) add("widget/$name")
        for (name in listOf("page_forward", "page_forward_highlighted", "page_backward", "page_backward_highlighted")) add("widget/$name")
        for (name in listOf("tab", "tab_selected", "tab_highlighted", "tab_selected_highlighted")) add("widget/$name")
        add("friends/friends")
        for (name in listOf("1", "2", "3", "4", "5", "more")) add("notification/$name")
        for (name in listOf("language", "accessibility", "draft_report", "music_notes")) add("icon/$name")
        for (name in listOf("other_players", "bug", "feedback")) add("pause_menu/$name")
        for (name in listOf("advancement", "recipe", "system", "now_playing")) add("toast/$name")
        for (name in listOf("title_box", "box_obtained", "box_unobtained")) add("advancements/$name")
        for (type in listOf("task", "challenge", "goal")) for (state in listOf("obtained", "unobtained")) add("advancements/${type}_frame_$state")
        for (side in listOf("above", "below")) for (position in listOf("left", "middle", "right")) for (selected in listOf("", "_selected")) add("advancements/tab_${side}_$position$selected")
        for (side in listOf("left", "right")) for (position in listOf("top", "middle", "bottom")) for (selected in listOf("", "_selected")) add("advancements/tab_${side}_$position$selected")
        for (name in listOf("header", "sort_up", "sort_down", "block_mined", "item_broken", "item_crafted", "item_used", "item_picked_up", "item_dropped")) add("statistics/$name")
        add("container/slot")
    }

    private fun element(texture: String, resolution: Pair<Int, Int>, end: Pair<Int, Int> = resolution) = mapOf("0" to mapOf("texture" to texture, "resolution" to listOf(resolution.first, resolution.second), "end" to listOf(end.first, end.second)))

    fun register(gui: GUIRenderer) {
        val data: MutableMap<String, Any> = HashMap()
        for (path in SPRITES) data[path] = element("minecraft:gui/sprites/$path", WHOLE.first)
        for ((path, size) in TEXTURES) data[path] = element("minecraft:${path.removePrefix("textures/")}", size.first, size.second)
        gui.atlas.load(ATLAS, data)
    }

    operator fun get(gui: GUIRenderer, path: String): AtlasElement? = gui.atlas.getOrNull(ATLAS)?.get(path)
}
