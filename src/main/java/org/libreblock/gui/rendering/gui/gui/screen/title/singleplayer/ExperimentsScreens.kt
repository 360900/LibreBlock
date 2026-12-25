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
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackText
import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.narrator.WorldNarration
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.singleplayer.creation.CreationPacks
import kotlin.math.max
import kotlin.math.min

/** The experiments screen (spec ui/world-create statements 52 to 55); [done] receives the new enabled list. */
class ExperimentsScreen(guiRenderer: GUIRenderer, private val packs: CreationPacks, private val enabled: List<String>, private val done: (List<String>) -> Unit) : CreateSubScreen(guiRenderer) {
    override val narrationTitle get() = WidgetNarration.join(tr("selectWorld.experiments").plain, tr("selectWorld.experiments.info").plain)
    val features = packs.featurePacks
    val states = features.associateTo(LinkedHashMap()) { it.id to (it.id in enabled) }
    val switches = features.map { pack ->
        TipButton(guiRenderer, SWITCH) { states[pack.id] = states[pack.id] != true; refresh() }.also { add(it) }.apply {
            narration = { output, focused -> WorldNarration.switch(output, label(pack).plain, states[pack.id] == true, true, focused, descriptionText(pack).plain) }
        }
    }
    val doneButton = button(tr("gui.done")) { finish() }
    val cancel = button(tr("gui.cancel")) { close() }
    private var areaHeight = 0

    init {
        refresh()
    }

    private fun refresh() {
        for ((pack, switch) in features.zip(switches)) switch.update(tr(if (states[pack.id] == true) "options.on" else "options.off"), true)
    }

    fun selection() = packs.experiments(enabled, states.filterValues { it }.keys)

    private fun finish() {
        close()
        done(selection())
    }

    fun label(pack: Pack): ChatComponent = ScreenText.trOrNull(context, "dataPack.${pack.id}.name") ?: TextComponent(pack.title.toString())

    private fun descriptionText(pack: Pack) = (pack.description as? PackText)?.let { tr(it.key) } ?: TextComponent(pack.description.toString())

    fun description(pack: Pack): List<ChatComponent> = TextLayout.clampLines(colored(descriptionText(pack), WorldListSpec.GRAY), DESCRIPTION_WIDTH.toFloat(), 2, context.font)

    fun infoLines() = lines(colored(tr("selectWorld.experiments.info"), RED), INFO_WIDTH)

    private val content get() = PER_SWITCH * features.size

    /** Statement 53 and Formulas: the info text's top and the area's left edge. */
    fun place(width: Int, height: Int): Pair<Int, Int> {
        val first = min(content, MAX_AREA)
        val top = min(ScreenSpec.HEADER + ScreenSpec.CONTENT_MARGIN, height - ScreenSpec.FOOTER - (ScreenSpec.FONT_HEIGHT * infoLines().size + INFO_GAP + first))
        areaHeight = min(content, first + max(0, height - ScreenSpec.FOOTER - (top + ScreenSpec.FONT_HEIGHT * infoLines().size + INFO_GAP + first)))
        return Pair(top, ScreenSpec.frameX(width, AREA_WIDTH))
    }

    private fun areaTop(top: Int) = top + ScreenSpec.FONT_HEIGHT * infoLines().size + INFO_GAP

    override fun layout(width: Int, height: Int) {
        val (top, left) = place(width, height)
        for ((index, switch) in switches.withIndex()) move(switch, left + RESERVE + GRID_WIDTH - SWITCH, areaTop(top) + SWITCH_GAP + index * PER_SWITCH)
        val footer = ScreenSpec.HeaderFooter(width, height)
        val x = footer.centerX(2 * ScreenSpec.BUTTON_WIDTH + FlatWorldScreen.GAP)
        move(doneButton, x, footer.footerButtonY)
        move(cancel, x + ScreenSpec.BUTTON_WIDTH + FlatWorldScreen.GAP, footer.footerButtonY)
    }

    override fun drawForeground(canvas: HudCanvas) {
        stackTitle(canvas, tr("selectWorld.experiments"), ScreenSpec.HeaderFooter(width, height).titleY)
        val (top, left) = place(width, height)
        for ((index, line) in infoLines().withIndex()) canvas.text(line, left, top + index * ScreenSpec.FONT_HEIGHT)
        for ((index, pack) in features.withIndex()) {
            val row = areaTop(top) + SWITCH_GAP + index * PER_SWITCH
            canvas.text(label(pack), left + RESERVE, row + 6)
            for ((line, text) in description(pack).withIndex()) canvas.text(text, left + RESERVE, row + ScreenSpec.BUTTON_HEIGHT + line * ScreenSpec.FONT_HEIGHT)
        }
    }

    override fun onEscape() = close()

    companion object {
        const val SWITCH = 44
        const val SWITCH_GAP = 4
        const val DESCRIPTION = 14
        const val PER_SWITCH = SWITCH_GAP + ScreenSpec.BUTTON_HEIGHT + SWITCH_GAP + DESCRIPTION
        const val MAX_AREA = 130
        const val INFO_WIDTH = 310
        const val INFO_GAP = 15
        const val RESERVE = 10
        const val AREA_WIDTH = INFO_WIDTH + 2 * RESERVE
        const val GRID_WIDTH = 299
        const val DESCRIPTION_WIDTH = 255
        const val RED = 0xFFFF5555.toInt()
    }
}

/** The experimental features confirmation (statement 64); [answer] gets true for Proceed. */
class ExperimentalConfirmScreen(guiRenderer: GUIRenderer, enabled: List<String>, private val packs: CreationPacks, private val answer: (Boolean) -> Unit) : CreateSubScreen(guiRenderer) {
    override val narrationTitle get() = WidgetNarration.join(tr("selectWorld.experimental.title").plain, tr("selectWorld.experimental.message").plain)
    val experimental = enabled.mapNotNull { packs.repository[it] }.filter { pack -> packs.features(pack.id).any { it != FeatureFlags.VANILLA } }
    val details = button(tr("selectWorld.experimental.details"), DETAILS) { guiRenderer.gui.push(ExperimentalDetailsScreen(guiRenderer, experimental, packs)) }
    val proceed = button(tr("gui.proceed")) { answer(true) }
    val back = button(tr("gui.back")) { answer(false) }

    private fun message() = lines(tr("selectWorld.experimental.message"), GRID_WIDTH)

    fun messageLines() = message().size

    /** Formulas: grid height 109 + 9 × M. */
    fun top(height: Int) = (height - (109 + ScreenSpec.FONT_HEIGHT * message().size)) / 2

    override fun layout(width: Int, height: Int) {
        val left = ScreenSpec.alignX(width, GRID_WIDTH)
        val detailsY = top(height) + ScreenSpec.FONT_HEIGHT + ROW_GAP + ScreenSpec.FONT_HEIGHT * message().size + ROW_GAP
        move(details, left + (GRID_WIDTH - DETAILS) / 2, detailsY)
        move(proceed, left, detailsY + ScreenSpec.BUTTON_HEIGHT + ROW_GAP)
        move(back, left + ScreenSpec.BUTTON_WIDTH + COLUMN_GAP, detailsY + ScreenSpec.BUTTON_HEIGHT + ROW_GAP)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val top = top(height)
        val title = tr("selectWorld.experimental.title")
        canvas.text(title, ScreenSpec.alignX(width, GRID_WIDTH) + ScreenSpec.alignX(GRID_WIDTH, canvas.width(title)), top)
        centredLines(canvas, message(), top + ScreenSpec.FONT_HEIGHT + ROW_GAP)
    }

    override fun onEscape() = answer(false)

    companion object {
        const val GRID_WIDTH = 310
        const val COLUMN_GAP = 10
        const val ROW_GAP = 20
        const val DETAILS = 100
    }
}

/** The details of the experimental features confirmation (statement 65). */
class ExperimentalDetailsScreen(guiRenderer: GUIRenderer, private val experimental: List<Pack>, private val packs: CreationPacks) : CreateSubScreen(guiRenderer) {
    override val narrationTitle get() = tr("selectWorld.experimental.details.title").plain
    val list = add(RowList(guiRenderer, 0, { experimental.size }, { ROW }, ::drawRow) { output, index ->
        val pack = experimental[index]
        val features = packs.features(pack.id).filter { it != FeatureFlags.VANILLA }.joinToString(", ")
        output.tr("narrator.select", WidgetNarration.join(pack.title.toString(), output.tr("selectWorld.experimental.details.entry", features)))
    })
    val back = button(tr("gui.back")) { close() }

    private fun rowWidth() = 3 * width / 4

    private fun drawRow(canvas: HudCanvas, index: Int, x: Int, y: Int, width: Int) {
        val pack = experimental[index]
        canvas.text(TextComponent(pack.title.toString()).bold(), x, y)
        val features = packs.features(pack.id).filter { it != FeatureFlags.VANILLA }.joinToString(", ")
        for ((line, text) in lines(tr("selectWorld.experimental.details.entry", features), rowWidth()).withIndex()) canvas.text(text, x, y + 12 + line * ScreenSpec.FONT_HEIGHT)
    }

    override fun layout(width: Int, height: Int) {
        list.rowWidth = rowWidth()
        list.size = Vec2f(width, max(0, height - ScreenSpec.HEADER - ScreenSpec.FOOTER))
        move(list, 0, ScreenSpec.HEADER)
        move(back, ScreenSpec.HeaderFooter(width, height).centerX(ScreenSpec.BUTTON_WIDTH), ScreenSpec.HeaderFooter(width, height).footerButtonY)
    }

    override fun drawForeground(canvas: HudCanvas) {
        stackTitle(canvas, tr("selectWorld.experimental.details.title"), ScreenSpec.HeaderFooter(width, height).titleY)
        separators(canvas, ScreenSpec.HEADER, height - ScreenSpec.FOOTER)
    }

    override fun onEscape() = close()

    companion object {
        const val ROW = 33
    }
}
