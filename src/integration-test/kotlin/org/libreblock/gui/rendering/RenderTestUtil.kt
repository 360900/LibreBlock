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

package org.libreblock.gui.rendering

import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.Renderer


object RenderTestUtil {
    lateinit var rendering: Rendering
    lateinit var context: RenderContext

    fun setRenderingCurrent(context: RenderContext?) {
        val outer = Rendering::class.java
        try {
            outer.getDeclaredField("current").apply { isAccessible = true }.set(null, context)
            return
        } catch (_: NoSuchFieldException) {
        }
        val companion = outer.getDeclaredField("companion").apply { isAccessible = true }.get(null)
        companion.javaClass.getDeclaredField("current").apply { isAccessible = true }.set(companion, context)
    }

    fun Renderer.frame() {
        this.prePrepareDraw()
        if (this is AsyncRenderer) {
            this.prepareDrawAsync()
        }
        this.postPrepareDraw()
        this.postFrameDraw()
        // TODO: render normal
    }
}
