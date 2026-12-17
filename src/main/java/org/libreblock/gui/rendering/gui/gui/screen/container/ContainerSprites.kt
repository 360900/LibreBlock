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

package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.widgets.GuiSpriteScaling
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import java.util.WeakHashMap

/** The sprites and backgrounds of container screens, with the nine-slice scaling of their sprite metadata. */
object ContainerSprites {
    val ATLAS = libreblock("container/sprites")
    private const val HALF = 256

    private val BACKGROUNDS = listOf(
        "generic_54", "dispenser", "crafter", "anvil", "beacon", "furnace", "blast_furnace", "smoker", "brewing_stand", "crafting_table", "enchanting_table",
        "grindstone", "hopper", "loom", "shulker_box", "smithing", "cartography_table", "stonecutter", "horse", "nautilus", "inventory",
        "creative_inventory/tab_items", "creative_inventory/tab_item_search", "creative_inventory/tab_inventory",
    )

    private val SPRITES: Map<String, Pair<Int, Int>> = buildMap {
        put("container/slot_highlight_back", Pair(24, 24))
        put("container/slot_highlight_front", Pair(24, 24))
        put("container/slot", Pair(18, 18))
        for (name in listOf("helmet", "chestplate", "leggings", "boots", "shield", "potion", "brewing_fuel", "lapis_lazuli", "saddle", "llama_armor", "horse_armor", "nautilus_armor_inventory", "banner", "dye", "banner_pattern", "smithing_template_armor_trim", "smithing_template_netherite_upgrade")) {
            put("container/slot/$name", Pair(16, 16))
        }
        for (name in listOf("furnace", "blast_furnace", "smoker")) {
            put("container/$name/lit_progress", Pair(14, 14))
            put("container/$name/burn_progress", Pair(24, 16))
        }
        put("container/brewing_stand/fuel_length", Pair(18, 4))
        put("container/brewing_stand/brew_progress", Pair(9, 28))
        put("container/brewing_stand/bubbles", Pair(12, 29))
        put("container/crafter/powered_redstone", Pair(16, 16))
        put("container/crafter/unpowered_redstone", Pair(16, 16))
        put("container/crafter/disabled_slot", Pair(18, 18))
        for (name in listOf("button", "button_selected", "button_highlighted", "button_disabled")) put("container/beacon/$name", Pair(22, 22))
        put("container/beacon/confirm", Pair(18, 18))
        put("container/beacon/cancel", Pair(18, 18))
        for (name in listOf("enchantment_slot", "enchantment_slot_disabled", "enchantment_slot_highlighted")) put("container/enchanting_table/$name", Pair(108, 19))
        for (level in 1..3) {
            put("container/enchanting_table/level_$level", Pair(16, 16))
            put("container/enchanting_table/level_${level}_disabled", Pair(16, 16))
        }
        put("container/anvil/text_field", Pair(110, 16))
        put("container/anvil/text_field_disabled", Pair(110, 16))
        for (name in listOf("anvil", "grindstone", "smithing", "cartography_table")) put("container/$name/error", Pair(28, 21))
        for (name in listOf("pattern", "pattern_selected", "pattern_highlighted")) put("container/loom/$name", Pair(14, 14))
        put("container/loom/error", Pair(26, 26))
        for (name in listOf("loom", "stonecutter")) {
            put("container/$name/scroller", Pair(12, 15))
            put("container/$name/scroller_disabled", Pair(12, 15))
        }
        for (name in listOf("recipe", "recipe_selected", "recipe_highlighted")) put("container/stonecutter/$name", Pair(16, 18))
        put("container/cartography_table/scaled_map", Pair(66, 66))
        put("container/cartography_table/map", Pair(66, 66))
        put("container/cartography_table/duplicated_map", Pair(50, 66))
        put("container/cartography_table/locked", Pair(10, 14))
        put("container/villager/scroller", Pair(6, 27))
        put("container/villager/scroller_disabled", Pair(6, 27))
        put("container/villager/trade_arrow", Pair(10, 9))
        put("container/villager/trade_arrow_out_of_stock", Pair(10, 9))
        put("container/villager/discount_strikethrough", Pair(9, 2))
        put("container/villager/out_of_stock", Pair(28, 21))
        for (name in listOf("background", "current", "result")) put("container/villager/experience_bar_$name", Pair(102, 5))
        put("container/horse/chest_slots", Pair(90, 54))
        put("container/inventory/effect_background", Pair(120, 32))
        put("container/inventory/effect_background_ambient", Pair(120, 32))
        put("widget/button", Pair(200, 20))
        put("widget/button_highlighted", Pair(200, 20))
        put("widget/button_disabled", Pair(200, 20))
        for (name in listOf("page_forward", "page_backward")) {
            put("widget/$name", Pair(23, 13))
            put("widget/${name}_highlighted", Pair(23, 13))
        }
        put("tooltip/background", Pair(100, 100))
        put("tooltip/frame", Pair(100, 100))
        put("recipe_book/button", Pair(20, 18))
        put("recipe_book/button_highlighted", Pair(20, 18))
        for (filter in listOf("filter", "furnace_filter")) for (state in listOf("enabled", "disabled")) {
            put("recipe_book/${filter}_$state", Pair(26, 16))
            put("recipe_book/${filter}_${state}_highlighted", Pair(26, 16))
        }
        put("recipe_book/tab", Pair(35, 27))
        put("recipe_book/tab_selected", Pair(35, 27))
        for (name in listOf("slot_many_craftable", "slot_craftable", "slot_many_uncraftable", "slot_uncraftable", "slot_highlight_back", "slot_highlight_front")) put("recipe_book/$name", Pair(25, 25))
        for (name in listOf("page_forward", "page_backward")) {
            put("recipe_book/$name", Pair(12, 17))
            put("recipe_book/${name}_highlighted", Pair(12, 17))
        }
        put("recipe_book/overlay_recipe", Pair(32, 32))
        for (book in listOf("crafting", "furnace")) for (state in listOf("", "_disabled")) {
            put("recipe_book/${book}_overlay$state", Pair(24, 24))
            put("recipe_book/${book}_overlay${state}_highlighted", Pair(24, 24))
        }
        for (row in listOf("top", "bottom")) for (state in listOf("selected", "unselected")) for (column in 1..7) put("container/creative_inventory/tab_${row}_${state}_$column", Pair(26, 32))
        put("container/creative_inventory/scroller", Pair(12, 15))
        put("container/creative_inventory/scroller_disabled", Pair(12, 15))
        for (name in listOf("bundle_progressbar_border", "bundle_progressbar_fill", "bundle_progressbar_full")) put("container/bundle/$name", Pair(96, 13))
        put("container/bundle/slot_background", Pair(24, 24))
        put("container/bundle/slot_highlight_back", Pair(24, 24))
        put("container/bundle/slot_highlight_front", Pair(24, 24))
    }

    private fun element(texture: String, width: Int, height: Int, start: Int = 0, end: Int = width): JsonObject = mapOf("0" to mapOf("texture" to texture, "resolution" to listOf(width, height), "start" to listOf(start, 0), "end" to listOf(end, height)))

    fun register(gui: GUIRenderer) {
        val data: MutableMap<String, Any> = HashMap()
        for (name in BACKGROUNDS) data["bg/$name"] = element("minecraft:gui/container/$name", 256, 256)
        for (half in 0..1) data["bg/villager/$half"] = element("minecraft:gui/container/villager", 512, 256, half * HALF, (half + 1) * HALF)
        data["bg/book"] = element("minecraft:gui/book", 256, 256)
        data["bg/recipe_book"] = element("minecraft:gui/recipe_book", 256, 256)
        for ((path, size) in SPRITES) {
            data[path] = element("minecraft:gui/sprites/$path", size.first, size.second)
        }
        gui.atlas.load(ATLAS, data)
    }

    private class Cache {
        var atlases: TextureAtlasRegistry? = null
        var initialized = false
        val elements: MutableMap<String, AtlasElement?> = HashMap()
    }

    private val cache = WeakHashMap<GUIRenderer, Cache>()

    operator fun get(gui: GUIRenderer, path: String): AtlasElement? {
        gui.atlas.getOrNull(ATLAS)?.get(path)?.let { return it }
        val context = gui.context
        val atlases = context.textures.atlases
        synchronized(cache) {
            val entry = cache.getOrPut(gui) { Cache() }
            if (!entry.initialized || entry.atlases !== atlases) {
                entry.initialized = true
                entry.atlases = atlases
                entry.elements.clear()
            }
            if (entry.elements.containsKey(path)) return entry.elements[path]
            val id = ResourceLocation.of(path)
            val sprite = atlases?.get(TextureAtlasType.GUI)?.sprites?.get(id)
            if (sprite == null) {
                entry.elements[path] = null
                return null
            }
            val texture = context.textures.static.sprite(TextureAtlasType.GUI, id)
            val element = AtlasElement(texture, Vec2f(0.0f, 0.0f), Vec2f(1.0f, 1.0f), Vec2i(sprite.width, sprite.height), null, null, GuiSpriteScaling.of(sprite.metadata.gui.scaling))
            entry.elements[path] = element
            if (!texture.uploaded) context.queue += { context.textures.static.load(null); context.textures.static.upload(null) }
            return element
        }
    }

    /** Draws sprites of this atlas onto a [HudCanvas]. */
    class Canvas(val hud: HudCanvas) {
        val gui get() = hud.gui

        /** A sprite over w by h; nine-slice sprites keep their borders. */
        fun sprite(path: String, x: Int, y: Int, width: Int, height: Int, color: Int = HudCanvas.WHITE) {
            if (width <= 0 || height <= 0) return
            val sprite = ContainerSprites[gui, path] ?: return
            val scaling = sprite.scaling
            val w = scaling.width
            val h = scaling.height
            for (p in scaling.pieces(x, y, width, height, w, h)) {
                quad(sprite, p.x.toFloat(), p.y.toFloat(), (p.x + p.width).toFloat(), (p.y + p.height).toFloat(), p.u0.toFloat() / w, p.v0.toFloat() / h, p.u1.toFloat() / w, p.v1.toFloat() / h, color)
            }
        }

        /** The part of a [spriteWidth] by [spriteHeight] sprite from (u, v), w by h, at (x, y), one screen pixel per sprite pixel. */
        fun sprite(path: String, spriteWidth: Int, spriteHeight: Int, u: Int, v: Int, x: Int, y: Int, width: Int, height: Int, color: Int = HudCanvas.WHITE) {
            if (width <= 0 || height <= 0) return
            val sprite = ContainerSprites[gui, path] ?: return
            val scaling = sprite.scaling
            if (scaling is GuiSpriteScaling.Stretch) {
                quad(sprite, x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat(), u.toFloat() / spriteWidth, v.toFloat() / spriteHeight, (u + width).toFloat() / spriteWidth, (v + height).toFloat() / spriteHeight, color)
                return
            }
            val w = scaling.width
            val h = scaling.height
            val naturalWidth = if (scaling is GuiSpriteScaling.NineSlice) scaling.width else spriteWidth
            val naturalHeight = if (scaling is GuiSpriteScaling.NineSlice) scaling.height else spriteHeight
            val right = (x + width).toFloat()
            val bottom = (y + height).toFloat()
            for (p in scaling.pieces(x - u, y - v, naturalWidth, naturalHeight, w, h)) {
                val px0 = maxOf(p.x.toFloat(), x.toFloat())
                val py0 = maxOf(p.y.toFloat(), y.toFloat())
                val px1 = minOf((p.x + p.width).toFloat(), right)
                val py1 = minOf((p.y + p.height).toFloat(), bottom)
                if (px0 >= px1 || py0 >= py1) continue
                val du = (p.u1 - p.u0).toFloat() / p.width.toFloat()
                val dv = (p.v1 - p.v0).toFloat() / p.height.toFloat()
                val u0 = p.u0 + (px0 - p.x) * du
                val v0 = p.v0 + (py0 - p.y) * dv
                val u1 = p.u0 + (px1 - p.x) * du
                val v1 = p.v0 + (py1 - p.y) * dv
                quad(sprite, px0, py0, px1, py1, u0 / w, v0 / h, u1 / w, v1 / h, color)
            }
        }

        /** Draws one step of a draw plan; items, effect icons and map images are drawn by the screen. */
        fun draw(op: Draw) {
            when (op) {
                is Draw.Sprite -> sprite(op.path, op.x, op.y, op.width, op.height)
                is Draw.Region -> sprite(op.path, op.spriteWidth, op.spriteHeight, op.u, op.v, op.x, op.y, op.width, op.height)
                is Draw.Background -> background(op.name, op.x, op.y, op.u, op.v, op.width, op.height, op.sheetWidth, op.sheetHeight)
                is Draw.Fill -> hud.fill(op.x0, op.y0, op.x1, op.y1, op.color)
                is Draw.Texture -> {
                    val texture = gui.context.textures.static[op.texture]?.takeIf { it.state == TextureStates.LOADED } ?: return
                    val scale = hud.scale
                    val offset = hud.offset
                    hud.consumer.addQuad(offset.x + op.x * scale, offset.y + op.y * scale, offset.x + (op.x + op.width) * scale, offset.y + (op.y + op.height) * scale, texture, op.u0, op.v0, op.u1, op.v1, HudCanvas.argb(op.color), hud.options)
                }
                is Draw.Text -> hud.text(op.text, op.x, op.y, op.color, op.shadow)
                is Draw.Count -> {
                    val label = TextComponent(op.count)
                    hud.text(label, op.x + 17 - hud.width(label), op.y + 9, op.color, shadow = true)
                }
                is Draw.Item, is Draw.Effect, is Draw.MapImage -> Unit
            }
        }

        /** A region of a background texture ("bg/name"), in texture pixels of a [sheetWidth] by [sheetHeight] sheet. */
        fun background(name: String, x: Int, y: Int, u: Int, v: Int, width: Int, height: Int, sheetWidth: Int = 256, sheetHeight: Int = 256) {
            if (sheetWidth <= HALF) return sprite("bg/$name", sheetWidth, sheetHeight, u, v, x, y, width, height)
            for (half in 0 until sheetWidth / HALF) {
                val start = maxOf(u, half * HALF)
                val end = minOf(u + width, (half + 1) * HALF)
                if (end > start) sprite("bg/$name/$half", HALF, sheetHeight, start - half * HALF, v, x + start - u, y, end - start, height)
            }
        }

        private fun quad(sprite: AtlasElement, x0: Float, y0: Float, x1: Float, y1: Float, u0: Float, v0: Float, u1: Float, v1: Float, color: Int) {
            if (!sprite.texture.uploaded) return
            val start = sprite.uvStart
            val size = sprite.uvEnd - start
            val scale = hud.scale
            val offset = hud.offset
            hud.consumer.addQuad(offset.x + x0 * scale, offset.y + y0 * scale, offset.x + x1 * scale, offset.y + y1 * scale, sprite.texture, start.x + size.x * u0, start.y + size.y * v0, start.x + size.x * u1, start.y + size.y * v1, HudCanvas.argb(color), hud.options)
        }
    }
}

/** One step of a screen's draw plan, in absolute screen pixels; screens build plans with pure functions so the drawing can be tested without a renderer. */
sealed interface Draw {
    data class Sprite(val path: String, val x: Int, val y: Int, val width: Int, val height: Int) : Draw

    /** The part of a [spriteWidth] by [spriteHeight] sprite from (u, v), one screen pixel per sprite pixel. */
    data class Region(val path: String, val spriteWidth: Int, val spriteHeight: Int, val u: Int, val v: Int, val x: Int, val y: Int, val width: Int, val height: Int) : Draw
    data class Background(val name: String, val x: Int, val y: Int, val u: Int, val v: Int, val width: Int, val height: Int, val sheetWidth: Int = 256, val sheetHeight: Int = 256) : Draw
    data class Fill(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val color: Int) : Draw

    /** The uv fraction ([u0], [v0]) to ([u1], [v1]) of the texture file [texture] stretched over w by h at (x, y), tinted [color]. */
    data class Texture(val texture: ResourceLocation, val x: Int, val y: Int, val width: Int, val height: Int, val u0: Float, val v0: Float, val u1: Float, val v1: Float, val color: Int = HudCanvas.WHITE) : Draw
    data class Text(val text: ChatComponent, val x: Int, val y: Int, val color: Int, val shadow: Boolean) : Draw

    /** An item at (x, y); [count] forces the count text (null: the normal decoration, which omits a count of 1). */
    data class Item(val stack: ItemStack, val x: Int, val y: Int, val count: Int? = null, val countColor: Int = HudCanvas.WHITE, val decorations: Boolean = true, val holderless: Boolean = false, val seed: Int = 0) : Draw

    /** The count decoration of the item cell at (x, y). */
    data class Count(val count: Int, val x: Int, val y: Int, val color: Int = HudCanvas.WHITE) : Draw

    /** A HUD effect sprite. */
    data class Effect(val effect: ResourceLocation, val x: Int, val y: Int, val width: Int, val height: Int) : Draw

    /** A map image at [scale]. */
    data class MapImage(val x: Int, val y: Int, val scale: Float) : Draw
}
