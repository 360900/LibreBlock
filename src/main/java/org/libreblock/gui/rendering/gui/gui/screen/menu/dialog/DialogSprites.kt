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
package org.libreblock.gui.rendering.gui.gui.screen.menu.dialog

import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.atlas.AtlasManager

/** GUI sprites of the dialog screens (spec ui/dialogs statement 25), keyed by sprite id path. */
object DialogSprites {
    val ATLAS = libreblock("dialog/sprites")

    private val SPRITES = mapOf(
        "dialog/warning_button" to Pair(20, 20),
        "dialog/warning_button_disabled" to Pair(20, 20),
        "dialog/warning_button_highlighted" to Pair(20, 20),
        "widget/checkbox" to Pair(17, 17),
        "widget/checkbox_highlighted" to Pair(17, 17),
        "widget/checkbox_selected" to Pair(17, 17),
        "widget/checkbox_selected_highlighted" to Pair(17, 17),
        "widget/scroller" to Pair(6, 32),
    )

    fun register(atlas: AtlasManager) {
        val data: MutableMap<String, Any> = HashMap()
        for ((path, size) in SPRITES) {
            data[path] = mapOf("0" to mapOf("texture" to "minecraft:gui/sprites/$path", "resolution" to listOf(size.first, size.second)))
        }
        atlas.load(ATLAS, data)
    }

    operator fun get(gui: GUIRenderer, path: String): AtlasElement? = gui.atlas.getOrNull(ATLAS)?.get(path)
}
