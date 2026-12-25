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

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.consumer.CachedGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** A part of an element that is kept while another part of it moves in every frame. */
class KeptContent(private val gui: GUIRenderer) {
    private val cache = GuiMeshCache(gui.context, gui.halfSize)
    private val check = GuiCacheCheck()

    /** Adds what [draw] draws; it only runs when the content is [stale] or animated itself. */
    fun draw(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, stale: Boolean, draw: (GuiVertexConsumer) -> Unit) {
        if (GuiCacheCheck.bypass || consumer !is CachedGuiVertexConsumer) return draw(consumer)
        if (stale || cache.animated || cache.outdated(gui, offset, options)) {
            cache.remember(gui, offset, options)
            cache.framebuffer = consumer.framebuffer
            val outer = GuiAnimation.enter()
            draw(cache)
            cache.animated = GuiAnimation.leave(outer)
            check.reset()
        } else if (RenderingOptions.debugGuiCache) {
            check.check(this, cache, System.nanoTime(), draw)
        }
        consumer.add(cache)
    }
}
