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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.builtin.ItemDefaultsTable
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemModels
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry

/**
 * Item icons outside a world, where no item models are loaded.
 * The items first drawn in one frame load together before the next one; they are kept until the resources reload or a session frees their textures.
 */
class MenuItems(private val context: RenderContext) {
    private var source: Source? = null
    private var models = ItemModels(context)
    private val stacks = HashMap<ResourceLocation, ItemStack>()
    private val wanted = LinkedHashSet<ResourceLocation>()
    private val waiting = LinkedHashSet<() -> Unit>()

    /** How often items were loaded, each time with one texture upload. */
    var loads = 0
        private set

    /** What loaded models depend on. */
    private data class Source(val resources: Int, val session: Int, val atlases: TextureAtlasRegistry?)

    /** Draws [item], or runs [redraw] on the render thread once it can be drawn. */
    fun draw(canvas: HudCanvas, item: ResourceLocation, x: Int, y: Int, redraw: () -> Unit) {
        val (models, stack) = get(item, redraw) ?: return
        val state = models.resolve(stack, DisplayContext.GUI, null as Entity?, 0)
        ItemStackDrawer.gui(context, state, stack, canvas.offset + Vec2f(x, y), Vec2f(SIZE, SIZE), canvas.consumer, canvas.options)
    }

    @Synchronized
    private fun get(item: ResourceLocation, redraw: () -> Unit): Pair<ItemModels, ItemStack>? {
        refresh()
        stacks[item]?.let { return Pair(models, it) }
        if (wanted.isEmpty()) context.queue += ::load
        wanted += item
        waiting += redraw
        return null
    }

    private fun refresh() {
        val source = Source(ScreenText.revision, context.textures.static.sessionGeneration, context.textures.atlases)
        if (this.source == source) return
        this.source = source
        models = ItemModels(context)
        stacks.clear()
    }

    private fun load() {
        val redraws = synchronized(this) {
            refresh()
            val items = wanted.toList()
            wanted.clear()
            val redraws = waiting.toList()
            waiting.clear()
            load(items)
            redraws
        }
        for (redraw in redraws) redraw()
    }

    private fun load(items: List<ResourceLocation>) {
        val assets = context.environment.assets
        models.load(assets, items)
        context.textures.static.load(null)
        context.textures.static.upload(null)
        if (context.tints.grass.pixels == null) context.tints.grass.init(assets)
        models.bake()
        loads++
        for (item in items) stacks[item] = ItemStack(object : Item(item) {}.apply { defaults = ItemDefaultsTable[item]?.components ?: emptyMap() })
    }

    companion object {
        private const val SIZE = 16
    }
}
