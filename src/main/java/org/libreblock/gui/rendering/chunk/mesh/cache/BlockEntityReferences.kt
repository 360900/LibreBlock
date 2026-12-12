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


package org.libreblock.gui.rendering.chunk.mesh.cache

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import java.util.IdentityHashMap

/** Counts who still holds a block entity renderer: its section's cache and every mesh built with it. The last release unloads it on the render thread. */
class BlockEntityReferences(private val context: RenderContext) {
    private val counts = IdentityHashMap<BlockEntityRenderer, Int>()

    val size get() = synchronized(counts) { counts.size }

    fun retain(renderer: BlockEntityRenderer): Unit = synchronized(counts) { counts[renderer] = (counts[renderer] ?: 0) + 1 }

    /** [drop] releases a renderer that was never loaded. */
    fun release(renderer: BlockEntityRenderer, drop: Boolean = false) {
        synchronized(counts) {
            val count = counts[renderer] ?: return
            if (count > 1) {
                counts[renderer] = count - 1
                return
            }
            counts -= renderer
        }
        context.queue += { if (drop) renderer.drop() else renderer.unload() }
    }
}
