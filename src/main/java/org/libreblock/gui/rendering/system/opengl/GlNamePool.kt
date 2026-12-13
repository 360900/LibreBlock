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

package org.libreblock.gui.rendering.system.opengl

/**
 * Object names generated [BATCH] at a time: a glGen* call returns names, so a threaded driver (Mesa glthread) waits for its whole command queue on every call.
 * A name is only reserved until its first bind, so handing out pregenerated names leaves every object the same.
 */
class GlNamePool(private val generate: (IntArray) -> Unit) {
    private val names = IntArray(BATCH)
    private var next = BATCH

    fun next(): Int {
        if (next == BATCH) {
            generate(names)
            next = 0
        }
        return names[next++]
    }

    companion object {
        const val BATCH = 64
    }
}
