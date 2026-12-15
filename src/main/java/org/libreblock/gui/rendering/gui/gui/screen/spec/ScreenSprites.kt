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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu

/** Sprites and whole textures of the non-container screens (spec ui/screens, Data and identifiers). */
object ScreenSprites {
    val ATLAS = libreblock("screen/sprites")

    const val MENU_BACKGROUND = "textures/gui/menu_background"
    const val IN_WORLD_MENU_BACKGROUND = "textures/gui/inworld_menu_background"
    const val HEADER_SEPARATOR = "textures/gui/header_separator"
    const val FOOTER_SEPARATOR = "textures/gui/footer_separator"
    const val TAB_HEADER_BACKGROUND = "textures/gui/tab_header_background"
    const val LIBREBLOCK_ICON = "libreblock:gui/title/icon"
    const val LIBREBLOCK_PIXEL_ICON = "libreblock:gui/title/pixel_icon"
    const val BOOK = "textures/gui/book"
    const val ADVANCEMENT_WINDOW = "textures/gui/advancements/window"
    const val PANORAMA = "textures/gui/title/background/panorama_"
    const val CREDITS_VIGNETTE = "textures/misc/credits_vignette"
    private val WHOLE = Pair(Pair(1, 1), Pair(1, 1))

    /** Whole textures: path to (resolution, used part). Resolution 1 by 1 takes the whole image whatever its size. */
    private val TEXTURES: Map<String, Pair<Pair<Int, Int>, Pair<Int, Int>>> = mapOf(
        MENU_BACKGROUND to WHOLE,
        IN_WORLD_MENU_BACKGROUND to WHOLE,
        HEADER_SEPARATOR to WHOLE,
        FOOTER_SEPARATOR to WHOLE,
        TAB_HEADER_BACKGROUND to WHOLE,
        BOOK to Pair(Pair(256, 256), Pair(192, 192)),
        ADVANCEMENT_WINDOW to Pair(Pair(256, 256), Pair(252, 140)),
        CREDITS_VIGNETTE to WHOLE,
        GameModeSwitcherScreen.BACKGROUND to Pair(Pair(128, 128), Pair(125, 75)),
        LanguageSettingsMenu.LIST to WHOLE,
        LanguageSettingsMenu.LIST_IN_WORLD to WHOLE,
        LanguageSettingsMenu.HEADER_IN_WORLD to WHOLE,
        LanguageSettingsMenu.FOOTER_IN_WORLD to WHOLE,
    ) + List(6) { "$PANORAMA$it" to WHOLE } + ("${PANORAMA}overlay" to WHOLE) + BookSignSpec.WOODS.flatMap { listOf(BookSignSpec.signTexture(it, false) to WHOLE, BookSignSpec.signTexture(it, true) to WHOLE) }

    private val SPRITES: List<String> = buildList {
        for (name in listOf("button", "button_highlighted", "button_disabled", "text_field", "text_field_highlighted", "preedit")) add("widget/$name")
        for (name in listOf("page_forward", "page_forward_highlighted", "page_backward", "page_backward_highlighted")) add("widget/$name")
        for (name in listOf("tab", "tab_selected", "tab_highlighted", "tab_selected_highlighted", "scroller", "scroller_background")) add("widget/$name")
        for (name in listOf("friends", "background", "background_light", "list_separator_top", "tab", "tab_selected", "tab_focused", "tab_highlighted", "sort_presence", "sort_alphabetical")) add("friends/$name")
        for (lock in listOf("locked", "unlocked")) for (suffix in listOf("", "_highlighted", "_disabled")) add("widget/${lock}_button$suffix")
        add("popup/background")
        for (name in listOf("1", "2", "3", "4", "5", "more")) add("notification/$name")
        for (name in listOf("language", "accessibility", "draft_report", "music_notes")) add("icon/$name")
        for (name in listOf("other_players", "bug", "feedback")) add("pause_menu/$name")
        for (name in listOf("advancement", "recipe", "system", "now_playing", "tutorial", "movement_keys", "mouse", "tree", "recipe_book", "wooden_planks")) add("toast/$name")
        for (name in listOf("title_box", "box_obtained", "box_unobtained")) add("advancements/$name")
        for (type in listOf("task", "challenge", "goal")) for (state in listOf("obtained", "unobtained")) add("advancements/${type}_frame_$state")
        for (side in listOf("above", "below")) for (position in listOf("left", "middle", "right")) for (selected in listOf("", "_selected")) add("advancements/tab_${side}_$position$selected")
        for (side in listOf("left", "right")) for (position in listOf("top", "middle", "bottom")) for (selected in listOf("", "_selected")) add("advancements/tab_${side}_$position$selected")
        for (name in listOf("header", "sort_up", "sort_down", "block_mined", "item_broken", "item_crafted", "item_used", "item_picked_up", "item_dropped")) add("statistics/$name")
        add("container/slot")
        for (control in PackScreenSpec.Controls.entries) for (suffix in listOf("", PackScreenSpec.HIGHLIGHTED)) add(control.path + suffix)
        add(GameModeSwitcherScreen.SLOT)
        add(GameModeSwitcherScreen.SELECTION)
        for (name in listOf("join", "warning", "error", "marked_join")) for (suffix in listOf("", "_highlighted")) add("world_list/$name$suffix")
    }

    private val scaling: MutableMap<String, NineSlice> = HashMap()
    private val frametimes: MutableMap<String, Int> = HashMap()

    /** Nine-slice scaling of a sprite from its `.png.mcmeta` (ui/widgets statement 26). */
    data class NineSlice(val width: Int, val height: Int, val left: Int, val top: Int, val right: Int, val bottom: Int, val stretchInner: Boolean)

    private fun element(texture: String, resolution: Pair<Int, Int>, end: Pair<Int, Int> = resolution) = mapOf("0" to mapOf("texture" to texture, "resolution" to listOf(resolution.first, resolution.second), "end" to listOf(end.first, end.second)))

    fun register(gui: GUIRenderer) {
        scaling.clear()
        frametimes.clear()
        val data: MutableMap<String, Any> = HashMap()
        val assets = gui.context.environment.assets
        for (path in SPRITES) {
            data[path] = element("minecraft:gui/sprites/$path", WHOLE.first)
            val meta = assets.getOrNull(ResourceLocation.of("minecraft:textures/gui/sprites/$path.png.mcmeta"))?.let { stream -> runCatching { stream.readJsonObject() }.getOrNull() } ?: continue
            runCatching { nineSlice(meta) }.getOrNull()?.let { scaling[path] = it }
            (meta["animation"] as? Map<*, *>)?.let { frametimes[path] = ((it["frametime"] as? Number)?.toInt() ?: 1).coerceAtLeast(1) }
        }
        for ((path, size) in TEXTURES) data[path] = element("minecraft:${path.removePrefix("textures/")}", size.first, size.second)
        for (icon in listOf(LIBREBLOCK_ICON, LIBREBLOCK_PIXEL_ICON)) data[icon] = element(icon, WHOLE.first)
        gui.atlas.load(ATLAS, data)
    }

    private fun nineSlice(json: Map<String, Any>): NineSlice? {
        val scaling: Map<String, Any> = json["gui"]?.unsafeCast<Map<String, Any>>()?.get("scaling")?.unsafeCast() ?: return null
        if (scaling["type"] != "nine_slice") return null
        val border = scaling["border"]
        fun side(name: String) = if (border is Map<*, *>) (border[name] as Number).toInt() else (border as Number).toInt()
        val width = (scaling["width"] as Number).toInt()
        val height = (scaling["height"] as Number).toInt()
        val left = side("left")
        val top = side("top")
        val right = side("right")
        val bottom = side("bottom")
        if (width <= 0 || height <= 0 || left < 0 || top < 0 || right < 0 || bottom < 0 || left + right >= width || top + bottom >= height) return null
        return NineSlice(width, height, left, top, right, bottom, scaling["stretch_inner"] == true)
    }

    operator fun get(gui: GUIRenderer, path: String): AtlasElement? = gui.atlas.getOrNull(ATLAS)?.get(path)

    fun scaling(path: String) = scaling[path]

    /** Steps per cell of an animated sprite, null for a static one (rendering/textures, Animation metadata). */
    fun frametime(path: String) = frametimes[path]
}
