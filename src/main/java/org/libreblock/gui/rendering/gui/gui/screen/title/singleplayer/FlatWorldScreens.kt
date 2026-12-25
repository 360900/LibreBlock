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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.builtin.ItemDefaultsTable
import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.RowNarration
import org.libreblock.gui.narrator.WorldNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.singleplayer.creation.FlatSettings
import kotlin.math.max

/** Text helpers of the world creation sub-screens. */
abstract class CreateSubScreen(guiRenderer: GUIRenderer) : WorldScreen(guiRenderer), EscapeHandler {
    override val keepsState get() = true
    private val redrawLists = { for (widget in widgets) if (widget is RowList) widget.cacheUpToDate = false }

    fun right(canvas: HudCanvas, text: ChatComponent, right: Int, y: Int, color: Int = HudCanvas.WHITE) = canvas.text(text, right - canvas.width(text), y, color)

    /** The list separators of a header-and-footer screen. */
    fun separators(canvas: HudCanvas, top: Int, bottom: Int) {
        ScreenBackground.tile(canvas, ScreenSprites.HEADER_SEPARATOR, 0, top - 2, width, 2, ScreenSpec.MENU_TILE)
        ScreenBackground.tile(canvas, ScreenSprites.FOOTER_SEPARATOR, 0, bottom, width, 2, ScreenSpec.MENU_TILE)
    }

    fun slot(canvas: HudCanvas, x: Int, y: Int) = canvas.sprite(ScreenSprites[guiRenderer, "container/slot"], (x + 1).toFloat(), (y + 1).toFloat(), SLOT.toFloat(), SLOT.toFloat())

    /** The icon of [item], once its model is loaded. */
    fun item(canvas: HudCanvas, item: ResourceLocation, x: Int, y: Int) = guiRenderer.menuItems.draw(canvas, item, x, y, redrawLists)

    /** The name of the item a block shows. */
    fun itemName(block: ResourceLocation): ChatComponent = tr((layerItem(block) ?: ItemDefaultsTable[AIR])?.translationKey ?: "block.minecraft.air")

    companion object {
        const val SLOT = 18
        const val ROW_WIDTH = 220
        private val AIR = minecraft("air")

        fun layerItem(block: ResourceLocation) = if (block == AIR) null else BlockFlags[block]?.item?.let { ItemDefaultsTable[it] } ?: when (block) {
            minecraft("water") -> ItemDefaultsTable[minecraft("water_bucket")]
            minecraft("lava") -> ItemDefaultsTable[minecraft("lava_bucket")]
            else -> null
        }
    }
}

/** The superflat customization screen (spec ui/world-create statements 34 to 40); [done] receives the edited settings. */
class FlatWorldScreen(guiRenderer: GUIRenderer, settings: FlatSettings, val biomes: List<ResourceLocation> = FlatSettings.biomes, val flatPresets: List<FlatSettings.Preset> = FlatSettings.PRESETS, val features: Set<ResourceLocation> = setOf(FeatureFlags.VANILLA), private val done: (FlatSettings) -> Unit) : CreateSubScreen(guiRenderer) {
    override val narrationTitle get() = tr("createWorld.customize.flat.title").plain
    var settings = settings
        private set
    val list = add(RowList(guiRenderer, ROW_WIDTH, { 1 + this.settings.layers.size }, { if (it == 0) HEADER_ROW else LAYER_ROW }, ::drawRow) { output, row ->
        if (row == 0) WorldNarration.flatHeader(output) else {
            val layer = this.settings.layers[layer(row)]
            WorldNarration.flatLayer(output, CreateSubScreen.layerItem(layer.block)?.let { output.tr(it.translationKey) }, layer.height)
        }
    }.apply { onSelect = { updateRemove() } })
    val removeLayer = button(tr("createWorld.customize.flat.removeLayer")) { removeLayer() }
    val presets = button(tr("createWorld.customize.presets")) { guiRenderer.gui.push(FlatPresetsScreen(guiRenderer, this)) }
    val doneButton = button(tr("gui.done")) { done(this.settings); close() }
    val cancel = button(tr("gui.cancel")) { close() }

    init {
        updateRemove()
    }

    private fun updateRemove() {
        removeLayer.disabled = (list.selected ?: 0) < 1
    }

    /** Row index [row] above 0 shows the layer counted from the top. */
    fun layer(row: Int) = settings.layers.size - row

    /** Statement 38. */
    fun removeLayer() {
        val row = list.selected?.takeIf { it >= 1 } ?: return
        settings.layers.removeAt(layer(row))
        val rows = 1 + settings.layers.size
        list.select(if (settings.layers.isEmpty()) null else minOf(row, rows - 1))
        list.forceSilentApply()
    }

    /** Statement 45: the preset screen's result; the selected row stays when still valid. */
    fun receive(settings: FlatSettings) {
        this.settings = settings
        if ((list.selected ?: 0) > settings.layers.size) list.select(null) else updateRemove()
        forceSilentApply()
    }

    private fun drawRow(canvas: HudCanvas, row: Int, x: Int, y: Int, width: Int) {
        if (row == 0) {
            canvas.text(TextComponent(tr("createWorld.customize.flat.tile").message).underline(), x, y)
            right(canvas, TextComponent(tr("createWorld.customize.flat.height").message).underline(), x + width, y)
            return
        }
        val layer = settings.layers[layer(row)]
        slot(canvas, x, y)
        layerItem(layer.block)?.let { item(canvas, it.identifier, x + 2, y + 2) }
        canvas.text(itemName(layer.block), x + 23, y + 6)
        val key = when (row) {
            1 -> "createWorld.customize.flat.layer.top"
            settings.layers.size -> "createWorld.customize.flat.layer.bottom"
            else -> "createWorld.customize.flat.layer"
        }
        right(canvas, tr(key, layer.height), x + width, y + 6)
    }

    private fun listHeight(height: Int) = max(0, height - ScreenSpec.HEADER - FOOTER)

    override fun layout(width: Int, height: Int) {
        list.size = Vec2f(width, listHeight(height))
        move(list, 0, ScreenSpec.HEADER)
        val x = ScreenSpec.frameX(width, STACK_WIDTH)
        val y = height - FOOTER + ScreenSpec.alignY(FOOTER, STACK_HEIGHT)
        move(removeLayer, x, y)
        move(presets, x + ScreenSpec.BUTTON_WIDTH + GAP, y)
        move(doneButton, x, y + ScreenSpec.BUTTON_HEIGHT + STACK_GAP)
        move(cancel, x + ScreenSpec.BUTTON_WIDTH + GAP, y + ScreenSpec.BUTTON_HEIGHT + STACK_GAP)
    }

    override fun drawForeground(canvas: HudCanvas) {
        stackTitle(canvas, tr("createWorld.customize.flat.title"), ScreenSpec.HeaderFooter(width, height).titleY)
        separators(canvas, ScreenSpec.HEADER, ScreenSpec.HEADER + listHeight(height))
    }

    override fun onEscape() = close()

    companion object {
        const val FOOTER = 64
        const val HEADER_ROW = 13
        const val LAYER_ROW = 24
        const val GAP = 8
        const val STACK_GAP = 4
        const val STACK_WIDTH = 2 * ScreenSpec.BUTTON_WIDTH + GAP
        const val STACK_HEIGHT = 2 * ScreenSpec.BUTTON_HEIGHT + STACK_GAP
    }
}

/** The superflat presets screen (statements 41 to 47), returning to [flat]. */
class FlatPresetsScreen(guiRenderer: GUIRenderer, private val flat: FlatWorldScreen) : CreateSubScreen(guiRenderer) {
    val presets = flat.flatPresets.filter { preset -> preset.settings.layers.all { FlatSettings.block(it.block, flat.features) } }
    private var base = flat.settings
    val box = add(TextBoxElement(guiRenderer, flat.settings.write(), maxLength = MAX_LENGTH))
    val list = add(RowList(guiRenderer, ROW_WIDTH, { presets.size }, { ROW }, ::drawRow) { output, index -> RowNarration.select(output, output.tr(presets[index].key)) }.apply { onSelect = { updateUse() }; onPick = ::picked })
    val use = button(tr("createWorld.customize.presets.select")) { use() }
    val cancel = button(tr("gui.cancel")) { close() }

    override val narrationTitle get() = tr("createWorld.customize.presets.title").plain
    override val narratesOnResize get() = true
    override val keepsState get() = false

    /** Statement 44. */
    private fun picked(index: Int) {
        val preset = presets.getOrNull(index) ?: return
        base = preset.settings
        box.value = preset.settings.write()
        box.moveCursorToStart()
        updateUse()
    }

    private fun updateUse() {
        use.disabled = list.selected == null && box.value.length <= 1
    }

    /** Statement 45. */
    fun use() {
        flat.receive(FlatSettings.parse(box.value, base, { FlatSettings.block(it, flat.features) }, { it in flat.biomes }))
        close()
    }

    private fun drawRow(canvas: HudCanvas, index: Int, x: Int, y: Int, width: Int) {
        val preset = presets[index]
        slot(canvas, x, y)
        item(canvas, preset.display, x + 2, y + 2)
        canvas.text(tr(preset.key), x + 23, y + 6)
    }

    override fun layout(width: Int, height: Int) {
        box.size = Vec2f(width - 2 * BOX_X, ScreenSpec.BUTTON_HEIGHT)
        move(box, BOX_X, BOX_Y)
        list.size = Vec2f(width, max(0, height - LIST_TOP - LIST_BOTTOM))
        move(list, 0, LIST_TOP)
        move(use, width / 2 - 155, height - 28)
        move(cancel, width / 2 + 5, height - 28)
        updateUse()
    }

    /** Only the box text survives a resize. */
    override fun rebuild(): Boolean {
        list.selected = null
        list.scroll = 0
        base = flat.settings
        return true
    }

    override fun drawForeground(canvas: HudCanvas) {
        centred(canvas, tr("createWorld.customize.presets.title"), TITLE_Y)
        canvas.text(tr("createWorld.customize.presets.share"), BOX_X + 1, SHARE_Y, TEXT)
        canvas.text(tr("createWorld.customize.presets.list"), BOX_X + 1, LIST_Y, TEXT)
        separators(canvas, LIST_TOP, max(LIST_TOP, height - LIST_BOTTOM))
    }

    override fun onEscape() = close()

    companion object {
        const val MAX_LENGTH = 1230
        const val ROW = 24
        const val BOX_X = 50
        const val BOX_Y = 40
        const val TITLE_Y = 8
        const val SHARE_Y = 30
        const val LIST_Y = 68
        const val LIST_TOP = 80
        const val LIST_BOTTOM = 37
        const val TEXT = 0xFFA0A0A0.toInt()
    }
}
