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

package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.creative.CreativeContents
import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.protocol.network.session.play.PlaySession

/** Draws the icons the creative inventory opens with off screen, one a frame: drawing all of them for the first time takes longer than a frame. */
object CreativeIcons {
    private const val GRID = 45
    private val SIZE = Vec2f(16.0f, 16.0f)

    fun prepare(session: PlaySession, contents: CreativeContents) {
        val context = Rendering.current ?: return
        val recorder by lazy { GuiMeshCache(context, SIZE) }
        prepare(context, session, icons(session, contents)) {
            val models = context.models.item.models
            if (!models.loaded) return@prepare
            recorder.clear()
            ItemStackDrawer.gui(context, models.resolve(it, DisplayContext.GUI, session.player, 0), it, Vec2f.EMPTY, SIZE, recorder, null)
        }
    }

    /** The tab buttons and the first page of the tab that will be open */
    fun icons(session: PlaySession, contents: CreativeContents): List<ItemStack> {
        val tab = CreativeInventory.selected.takeIf { contents[it].items.isNotEmpty() } ?: CreativeTabs.DEFAULT
        return contents.shown.mapNotNull { shown -> session.registries.item[shown.icon]?.let { ItemStackUtil.of(it) } } + contents[tab].items.take(GRID)
    }

    /** Runs [draw] for one of [icons] a frame, as long as [session] is the one shown; a reload that applies holds it. */
    fun prepare(context: RenderContext, session: PlaySession, icons: List<ItemStack>, draw: (ItemStack) -> Unit) {
        val left = icons.iterator()
        fun next() {
            if (context.session !== session || !left.hasNext()) return
            if (!context.applyingReload) draw(left.next())
            context.queue += ::next
        }
        context.queue += ::next
    }
}
