/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.events.input

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.RenderEvent
import java.nio.file.InvalidPathException
import java.nio.file.Path

/** Files dropped on the window; [rejected] counts the dropped names that are no path (spec ui/pack-selection statement 28) */
class FileDropEvent(
    context: RenderContext,
    val paths: List<Path>,
    val rejected: Int,
) : RenderEvent(context) {

    companion object {

        /** The dropped names that are paths, in drop order */
        fun parse(names: List<String>): List<Path> = names.mapNotNull {
            try {
                Path.of(it)
            } catch (_: InvalidPathException) {
                null
            }
        }

        fun of(context: RenderContext, names: List<String>) = parse(names).let { FileDropEvent(context, it, names.size - it.size) }
    }
}
