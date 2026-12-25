/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.util.system

import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.input.PendingPaste
import org.libreblock.gui.rendering.textures.TextureUtil.texture


object SystemUtil {
    val ICON = libreblock("icons/window_icon").texture()
    val ICONS = listOf(libreblock("icons/window_icon_16").texture(), libreblock("icons/window_icon_32").texture(), ICON) // small sizes are hand pixeled
    var api: SystemAPI? = null

    /** Hands the text of the clipboard to [insert]: at once, or before all later input once its owner has sent it. Without text nothing happens. */
    fun paste(insert: (String) -> Unit) {
        val request = api?.requestClipboard() ?: return
        val input = Rendering.current?.input
        if (request.isDone || input == null) return PendingPaste.text(request)?.let(insert) ?: Unit
        input.pendingPaste.start(request, insert)
    }
}
