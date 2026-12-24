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

import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.*
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.SlotNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.tr
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.recipes.book.RecipeBookWidget

/** generic_9x1 to generic_9x6 (Screen chrome and labels). */
open class ChestScreen(gui: GUIRenderer, container: ChestMenu) : ContainerScreen<ChestMenu>(gui, container, 176, 114 + 18 * container.rows) {
    override val labels get() = LABELS

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        val topH = 17 + 18 * container.rows
        canvas.background("generic_54", left, top, 0, 0, imageWidth, topH)
        canvas.background("generic_54", left, top + topH, 0, 126, imageWidth, 96)
    }

    companion object {
        val LABELS = ContainerScreen.Labels()
    }
}

/** jukebox: three-row chest with record.playingNext on the next playable slot (Animated widgets, Jukebox). */
class JukeboxScreen(gui: GUIRenderer, private val jukebox: JukeboxMenu) : ChestScreen(gui, jukebox) {
    override fun extraSlotTooltipLines(slot: MenuSlot, stack: ItemStack): List<ChatComponent> {
        if (slot.index != nextPlaylistSlot(jukebox)) return emptyList()
        return listOf(session.language.tr("record.playingNext"))
    }

    companion object {
        fun nextPlaylistSlot(menu: JukeboxMenu): Int {
            val size = 27
            val start = menu.playlist.coerceIn(-1, size)
            for (offset in 1..size) {
                val idx = (start + offset) % size
                val stack = menu.slots.getOrNull(idx)?.stack ?: continue
                if (ItemRules.has(menu.session, stack, ItemRules.JUKEBOX_PLAYABLE)) return idx
            }
            return -1
        }
    }
}

/** shulker_box: 176 x 167. */
class ShulkerBoxScreen(gui: GUIRenderer, container: ShulkerBoxMenu) : ContainerScreen<ShulkerBoxMenu>(gui, container, 176, 167) {
    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("shulker_box", left, top, 0, 0, imageWidth, imageHeight)
    }
}

/** generic_3x3 (dispenser / dropper). */
class DispenserScreen(gui: GUIRenderer, container: DispenserMenu) : ContainerScreen<DispenserMenu>(gui, container) {
    override val centerTitle get() = true
    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("dispenser", left, top, 0, 0, imageWidth, imageHeight)
    }
}

/** hopper: 176 x 133, inventory label at (8, 39). */
class HopperScreen(gui: GUIRenderer, container: HopperMenu) : ContainerScreen<HopperMenu>(gui, container, 176, 133) {
    override val inventoryLabelY get() = 39
    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("hopper", left, top, 0, 0, imageWidth, imageHeight)
    }
}

/** crafter_3x3: disabled slots, powered redstone sprite and pointing-hand cursor over grid (Animated widgets, Crafter). */
class CrafterScreen(gui: GUIRenderer, container: CrafterMenu) : ContainerScreen<CrafterMenu>(gui, container) {
    override val centerTitle get() = true

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("crafter", left, top, 0, 0, imageWidth, imageHeight)
    }

    override fun drawOverCarried(canvas: ContainerSprites.Canvas) {
        val sprite = if (container.powered) "container/crafter/powered_redstone" else "container/crafter/unpowered_redstone"
        canvas.sprite(sprite, screenWidth() / 2 + 9, screenHeight() / 2 - 48, 16, 16)
    }

    override fun drawSlot(canvas: ContainerSprites.Canvas, slot: MenuSlot, highlight: Boolean) {
        if (slot.index in 0 until 9 && container.disabled(slot.index)) {
            val sx = left + slot.x
            val sy = top + slot.y
            if (highlight) canvas.sprite("container/slot_highlight_back", sx - 4, sy - 4, 24, 24)
            canvas.sprite("container/crafter/disabled_slot", sx - 1, sy - 1, 18, 18)
            if (highlight) canvas.sprite("container/slot_highlight_front", sx - 4, sy - 4, 24, 24)
            return
        }
        super.drawSlot(canvas, slot, highlight)
    }

    /** Crafter grid slots (ui/narration 39): "Disabled" contents, enable or disable usage and no hint while empty. */
    override fun slotTitle(output: NarrationOutput, slot: MenuSlot, group: String, position: String?): String {
        if (slot.index in 0 until 9 && container.disabled(slot.index)) return SlotNarration.title(output, output.tr("narration.crafter_slot.disabled"), group, position)
        return super.slotTitle(output, slot, group, position)
    }

    override fun slotUsage(output: NarrationOutput, slot: MenuSlot, focused: Boolean): String? {
        if (container.spectator) return null
        if (slot.index !in 0 until 9) return super.slotUsage(output, slot, focused)
        return SlotNarration.crafterUsage(output, focused, container.disabled(slot.index), slot.stack == null, container.floating != null) ?: super.slotUsage(output, slot, focused)
    }

    override fun slotHint(slot: MenuSlot) = if (slot.index in 0 until 9 && slot.stack == null) null else super.slotHint(slot)

    override fun emptySlotTooltip(slot: MenuSlot): List<ChatComponent>? {
        if (slot.index !in 0 until 9 || container.disabled(slot.index) || container.spectator || container.floating != null) return null
        return listOf(session.language.tr("gui.togglable_slot"))
    }

    override fun requestedCursor(): CursorShapes? = cursor(hoveredSlot)

    companion object {
        /** The pointing hand over the nine grid slots, whatever their state; nothing over the result or any other slot (Crafter slots). */
        fun cursor(hovered: MenuSlot?): CursorShapes? = if (hovered != null && hovered.index in 0 until 9) CursorShapes.HAND else null
    }
}

/** furnace, blast_furnace and smoker: flame, burn arrow and recipe book (Animated widgets, Furnace). */
class FurnaceScreen(gui: GUIRenderer, container: FurnaceMenu) : ContainerScreen<FurnaceMenu>(gui, container) {
    override val centerTitle get() = true
    override val recipeBook = RecipeBookPanel(this, RecipeBookWidget.ToggleAnchor.FURNACE, playerInventory = false)

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background(container.kind.sprites, left, top, 0, 0, imageWidth, imageHeight)
        drawPlan(canvas, progressPlan(container, left, top))
    }

    companion object {
        /** The flame (bottom rows of the 14 × 14 sprite) and the arrow (left columns of the 24 × 16 sprite) (Animated widgets, Furnace). */
        fun progressPlan(menu: FurnaceMenu, left: Int, top: Int): List<Draw.Region> = buildList {
            val kind = menu.kind.sprites
            val flame = ContainerFormulas.flame(menu.data[0], menu.data[1])
            if (flame > 0) add(Draw.Region("container/$kind/lit_progress", 14, 14, 0, 14 - flame, left + 56, top + 50 - flame, 14, flame))
            val arrow = ContainerFormulas.arrow(menu.data[2], menu.data[3])
            if (arrow > 0) add(Draw.Region("container/$kind/burn_progress", 24, 16, 0, 0, left + 79, top + 34, arrow, 16))
        }
    }
}

/** brewing_stand: fuel bar, brew progress and bubbles (Animated widgets, Brewing stand). */
class BrewingStandScreen(gui: GUIRenderer, container: BrewingStandMenu) : ContainerScreen<BrewingStandMenu>(gui, container) {
    override val centerTitle get() = true

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("brewing_stand", left, top, 0, 0, imageWidth, imageHeight)
        drawPlan(canvas, progressPlan(container, left, top))
    }

    companion object {
        /** The fuel bar, the brew progress and the bubbles (Animated widgets, Brewing stand). */
        fun progressPlan(menu: BrewingStandMenu, left: Int, top: Int): List<Draw.Region> = buildList {
            val fuel = ContainerFormulas.brewingFuel(menu.data[1], menu.data[3])
            if (fuel > 0) add(Draw.Region("container/brewing_stand/fuel_length", 18, 4, 0, 0, left + 60, top + 44, fuel, 4))
            val progress = ContainerFormulas.brewingProgress(menu.data[0], menu.data[2])
            if (progress > 0) add(Draw.Region("container/brewing_stand/brew_progress", 9, 28, 0, 0, left + 97, top + 16, 9, progress))
            val bubbles = ContainerFormulas.bubbles(menu.data[0], menu.data[2])
            if (bubbles > 0) add(Draw.Region("container/brewing_stand/bubbles", 12, 29, 0, 29 - bubbles, left + 63, top + 14 + 29 - bubbles, 12, bubbles))
        }
    }
}

/** Player survival inventory: 2x2 grid, recipe book with swallow-release exception, active effects (Screen chrome, Click rule 4). */
class PlayerInventoryScreen(gui: GUIRenderer, container: PlayerInventory) : ContainerScreen<PlayerInventory>(gui, container) {
    override val titleX get() = 97
    override val drawInventoryLabel get() = false
    override val showEffects get() = true
    override val recipeBook = RecipeBookPanel(this, RecipeBookWidget.ToggleAnchor.INVENTORY, playerInventory = true)

    override fun screenTitle(): ChatComponent = session.language.tr("container.crafting")

    override fun rebuildTabOrder() {
        tabOrder.clear()
        tabStops(tabOrder, container) { recipeBook.addTabStops(it, isPlayerInventory = true) }
    }

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("inventory", left, top, 0, 0, imageWidth, imageHeight)
        drawEntity(canvas, session.player, 26, 8, 75, 78, 30.0f, 0.0625f, mouseX, mouseY)
    }

    override fun onScreenMousePress(x: Double, y: Double, button: Int, mods: ContainerInput.Modifiers): Boolean = false

    override fun onTick() {
        if (ContainerGUIManager.creative(session)) context.queue += { ContainerGUIManager.setContainer(guiRenderer) }
    }

    companion object {
        /** The Tab stops of the screen (Keyboard Tab order): the recipe book's stops, then the slot groups. */
        fun tabStops(order: TabOrder, inventory: PlayerInventory, bookStops: (TabOrder) -> Unit) {
            bookStops(order)
            order.addSlots(inventory)
        }
    }
}

/** Horse mount screen: cropped chest grid, active saddle/body frames (Animated widgets, Mount screens). */
class HorseScreen(gui: GUIRenderer, container: HorseMenu) : ContainerScreen<HorseMenu>(gui, container) {
    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("horse", left, top, 0, 0, imageWidth, imageHeight)
        if (container.columns > 0) {
            canvas.sprite("container/horse/chest_slots", 90, 54, 0, 0, left + 79, top + 17, container.columns * 18, 54)
        }
        drawPlan(canvas, slotFrames(container, left, top))
        drawMount(canvas, container.mount, mouseX, mouseY)
    }

    companion object {
        /** The 18 × 18 container/slot frames at (7, 17) and (7, 35), each only while its slot is active (Mount screens). */
        fun slotFrames(menu: MountMenu, left: Int, top: Int): List<Draw.Sprite> = buildList {
            if (menu.saddleActive()) add(Draw.Sprite("container/slot", left + 7, top + 17, 18, 18))
            if (menu.bodyActive()) add(Draw.Sprite("container/slot", left + 7, top + 35, 18, 18))
        }
    }
}

/** Nautilus mount screen: active saddle/body frames, no chest grid (Animated widgets, Mount screens). */
class NautilusScreen(gui: GUIRenderer, container: NautilusMenu) : ContainerScreen<NautilusMenu>(gui, container) {
    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("nautilus", left, top, 0, 0, imageWidth, imageHeight)
        drawPlan(canvas, HorseScreen.slotFrames(container, left, top))
        drawMount(canvas, container.mount, mouseX, mouseY)
    }
}
