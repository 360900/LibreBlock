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
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.WorldNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.singleplayer.creation.FlatSettings
import java.text.Collator
import java.util.Locale
import kotlin.math.max

/** The single biome screen (spec ui/world-create statements 48 to 51); [done] receives the remembered biome. */
class SingleBiomeScreen(guiRenderer: GUIRenderer, current: ResourceLocation, biomes: List<ResourceLocation> = FlatSettings.biomes, private val done: (ResourceLocation) -> Unit) : CreateSubScreen(guiRenderer) {
    override val narrationTitle get() = tr("createWorld.customize.buffet.title").plain
    class Entry(val biome: ResourceLocation, val name: ChatComponent)

    /** Statement 49: every biome, named by its translation or its id, sorted with the operating system locale's collation. */
    val entries = biomes.map { Entry(it, ScreenText.trOrNull(context, "biome.${it.namespace}.${it.path}") ?: TextComponent(it.toString())) }.sortedWith(compareBy(Collator.getInstance()) { it.name.message })
    var shown = entries
        private set

    /** Statement 50: the current overworld's biome, else plains, else any. */
    var remembered: ResourceLocation? = entries.find { it.biome == current }?.biome ?: entries.find { it.biome == FlatSettings.PLAINS }?.biome ?: entries.firstOrNull()?.biome
        private set
    private fun searchHint() = TextComponent(tr("createWorld.customize.buffet.search").message, color = ChatColors.GRAY).italic()
    val search = add(relabelledHint(TextBoxElement(guiRenderer, maxLength = 32, onChangeCallback = { searched() }, hint = searchHint()), ::searchHint).apply { size = Vec2f(SEARCH_WIDTH, SEARCH_HEIGHT) })
    val list = add(RowList(guiRenderer, ROW_WIDTH, { shown.size }, { ROW }, ::drawRow) { output, index -> WorldNarration.biome(output, shown[index].name.plain, shown[index].biome.toString()) }.apply { onSelect = { index -> index?.let { remembered = shown[it].biome }; updateDone() } })
    val doneButton = button(tr("gui.done")) { remembered?.let { done(it) }; close() }
    val cancel = button(tr("gui.cancel")) { close() }

    init {
        list.selected = shown.indexOfFirst { it.biome == remembered }.takeIf { it >= 0 }
        updateDone()
    }

    private fun updateDone() {
        doneButton.disabled = remembered == null
    }

    /** Statement 50: a search clears the highlight but keeps the remembered biome. */
    private fun searched() {
        val filter = search.value.lowercase(Locale.ROOT)
        shown = entries.filter { filter in it.name.message.lowercase(Locale.ROOT) }
        list.selected = null
        list.scroll = 0
    }

    private fun drawRow(canvas: HudCanvas, index: Int, x: Int, y: Int, width: Int) = canvas.text(shown[index].name, x + 5, y + 2)

    private fun listHeight(height: Int) = max(0, height - HEADER - ScreenSpec.FOOTER)

    private fun stackTop() = ScreenSpec.alignY(HEADER, ScreenSpec.FONT_HEIGHT + STACK_GAP + SEARCH_HEIGHT)

    override fun layout(width: Int, height: Int) {
        move(search, ScreenSpec.frameX(width, SEARCH_WIDTH), stackTop() + ScreenSpec.FONT_HEIGHT + STACK_GAP)
        list.size = Vec2f(width, listHeight(height))
        move(list, 0, HEADER)
        val footer = ScreenSpec.HeaderFooter(width, height, HEADER)
        val x = footer.centerX(2 * ScreenSpec.BUTTON_WIDTH + FlatWorldScreen.GAP)
        move(doneButton, x, footer.footerButtonY)
        move(cancel, x + ScreenSpec.BUTTON_WIDTH + FlatWorldScreen.GAP, footer.footerButtonY)
    }

    override fun drawForeground(canvas: HudCanvas) {
        stackTitle(canvas, tr("createWorld.customize.buffet.title"), stackTop(), SEARCH_WIDTH)
        separators(canvas, HEADER, HEADER + listHeight(height))
    }

    override fun onEscape() = close()

    companion object {
        const val HEADER = 40
        const val ROW = 15
        const val SEARCH_WIDTH = 200
        const val SEARCH_HEIGHT = 15
        const val STACK_GAP = 3
    }
}
