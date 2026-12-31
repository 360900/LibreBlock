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

package org.libreblock.gui.rendering.gui.gui.screen.menu.world

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.gamerule.GameRules
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationSelector
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.narrator.WorldNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.TextWidgets
import org.libreblock.protocol.packets.c2s.play.SetGameRuleC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP
import org.libreblock.singleplayer.SingleplayerSessions
import kotlin.math.max
import kotlin.math.min

/**
 * The in-world game rules screen (spec ui/world-options-remote part B), or with [creation] the one of world creation (spec ui/world-create
 * statements 66 to 75). Keep class: the discard confirmation returns to it unchanged.
 */
class GameRulesScreen(guiRenderer: GUIRenderer, private val creation: Creation? = null) : SpecScreen(guiRenderer), EscapeHandler {
    /** A copy of the creation [rules]; Done hands the edited copy to [done]. */
    class Creation(val rules: Map<GameRules.Rule, Any>, val done: (Map<GameRules.Rule, Any>) -> Unit)

    private val session = if (creation == null) context.session!! else null
    val edits = GameRules.Edits(creation?.rules?.keys?.toList() ?: GameRules.enabled(session!!.features))
    private fun searchHint() = TextComponent(tr("gui.game_rule.search").message, color = ChatColors.GRAY).italic()
    val search = add(relabelledHint(TextBoxElement(guiRenderer, onChangeCallback = { searched() }, hint = searchHint()), ::searchHint).apply { size = Vec2f(SEARCH_WIDTH, SEARCH_HEIGHT) })
    val done = trButton("gui.done") { done() }
    val cancel = trButton("gui.cancel") { onEscape() }
    private val glyphs = GlyphWidths.of(guiRenderer.context)
    var rows: List<Row> = emptyList()
        private set
    var scroll = 0.0
        private set
    private var requested = false
    private var opened = false
    private var hoveredRow: Int? = null
    private var hovered: Row.Rule? = null
    private var tooltip: TextPopper? = null
    private val rowSelector = NarrationSelector<Element>()

    override val keepsState get() = true
    override val narrationTitle get() = tr("editGamerule.title").plain

    sealed interface Row {
        val element: Element

        class Header(val category: GameRules.Category, override val element: OptionsListScreen.HeaderElement) : Row
        class Rule(val rule: GameRules.Rule, var lines: List<String>) : Row {
            override lateinit var element: Element
        }
    }

    /** Statement 18: the id, the name, the category label and an existing description. */
    private fun matches(filter: String, rule: GameRules.Rule) = GameRules.matches(filter, rule.id, tr(rule.key).message, tr(rule.category.key).message, ScreenText.trOrNull(context, rule.description)?.message)

    private fun searched() {
        if (!edits.received) return
        build(GameRules.filter(search.value))
    }

    /** Statement 16: the first reply while this screen is open fills it. */
    fun receive(values: Map<ResourceLocation, String>) {
        if (edits.received) return
        edits.receive(values)
        build("")
    }

    private fun build(filter: String) {
        for (row in rows) remove(row.element)
        hide()
        rows = edits.entries { matches(filter, it) }.map { entry ->
            when (entry) {
                is GameRules.Entry.Header -> Row.Header(entry.category, add(OptionsListScreen.HeaderElement(guiRenderer, TextComponent(tr(entry.category.key).message, color = ChatColors.YELLOW).bold().underline())))
                is GameRules.Entry.Rule -> Row.Rule(entry.rule, TextWidgets.multiLine(tr(entry.rule.key).message, glyphs, LABEL_WIDTH).take(2)).also { it.element = add(control(it)) }
            }
        }
        scroll = 0.0
        forceSilentApply()
        refreshHover()
    }

    /** Statement 17 step 5. */
    private fun control(row: Row.Rule): Element {
        val rule = row.rule
        fun narration(output: NarrationOutput) = WorldNarration.ruleNarration(output, ScreenText.trOrNull(context, rule.description)?.plain, GameRules.format(rule.default))
        if (rule.default is Boolean) {
            lateinit var button: ButtonElement
            fun label(on: Boolean = edits.working[rule] == true) = tr(if (on) "options.on" else "options.off")
            button = ButtonElement(guiRenderer, label()) {
                edits.working[rule] = edits.working[rule] != true
                button.textElement.text = label()
            }
            button.narrationTitle = { output -> WorldNarration.booleanRule(output, tr(rule.key).plain, label().plain, narration(output)) }
            button.cycle = { CycleNarration(tr(rule.key).plain, label().plain, label(edits.working[rule] != true).plain, false) }
            button.size = Vec2f(CONTROL_WIDTH, ScreenSpec.BUTTON_HEIGHT)
            return button
        }
        lateinit var box: TextBoxElement
        box = TextBoxElement(guiRenderer, GameRules.format(edits.working[rule]!!), maxLength = MAX_LENGTH, onChangeCallback = {
            val value = rule.parse(box.value)
            if (value == null) edits.invalid += row else edits.invalid -= row
            if (value != null) edits.working[rule] = value
            box.textColor = if (value == null) INVALID else VALID
            done.disabled = !edits.done
        })
        box.narrationTitle = { output -> WorldNarration.integerRule(output, tr(rule.key).plain, box.value, narration(output)) }
        box.size = Vec2f(CONTROL_WIDTH, ScreenSpec.BUTTON_HEIGHT)
        return box
    }

    init {
        creation?.let { creation -> receive(creation.rules.entries.associate { (rule, value) -> rule.identifier to GameRules.format(value) }) }
    }

    override fun relabel() {
        super.relabel()
        for (row in rows) {
            when (row) {
                is Row.Header -> {
                    row.element.text = TextComponent(tr(row.category.key).message, color = ChatColors.YELLOW).bold().underline()
                    row.element.forceSilentApply()
                }
                is Row.Rule -> row.lines = TextWidgets.multiLine(tr(row.rule.key).message, glyphs, LABEL_WIDTH).take(2)
            }
        }
        if (rows.isNotEmpty()) forceSilentApply()
    }

    /** Statement 19; world creation takes the edited copy. */
    private fun done() {
        creation?.let {
            it.done(LinkedHashMap(edits.working))
            return close()
        }
        val changes = edits.changes()
        if (changes.isNotEmpty()) {
            SingleplayerSessions.manager(session!!)?.settleRules(changes.keys.mapTo(HashSet()) { it.toString() })
            session.connection.send(SetGameRuleC2SP(changes))
        }
        close()
    }

    /** Statement 20; world creation discards the copy without asking. */
    override fun onEscape() {
        if (creation != null || !edits.pending) return close()
        lateinit var confirm: ConfirmScreen
        confirm = ConfirmScreen(guiRenderer, tr("editGamerule.inGame.discardChanges.title"), tr("editGamerule.inGame.discardChanges.message"), tr("gui.yes"), tr("gui.no")) {
            confirm.close()
            if (it) close()
        }
        guiRenderer.gui.push(confirm)
    }

    override fun onOpen() {
        val first = !opened
        opened = true
        super.onOpen()
        if (first) focus(search, editing = true)
    }

    private fun listHeight(height: Int) = max(0, height - HEADER - ScreenSpec.FOOTER)
    private fun contentLeft(width: Int) = width / 2 - ROW_WIDTH / 2 + 2
    private fun entryTop(index: Int) = HEADER + 2 + ENTRY_HEIGHT * index - scroll.toInt()
    private fun maxScroll(height: Int) = max(0, ENTRY_HEIGHT * rows.size + 4 - listHeight(height))
    private fun stackWidth() = max(SEARCH_WIDTH, HudCanvas.width(guiRenderer, tr("editGamerule.title")))

    override fun layout(width: Int, height: Int) {
        if (!requested && session != null) {
            requested = true
            session.connection.send(ClientActionC2SP(ClientActionC2SP.ClientActions.REQUEST_GAME_RULE_VALUES))
        }
        val stack = ScreenSpec.frameX(width, stackWidth())
        move(search, stack + (stackWidth() - SEARCH_WIDTH) / 2, STACK_TOP + ScreenSpec.FONT_HEIGHT + STACK_SPACING)
        scroll = scroll.coerceIn(0.0, maxScroll(height).toDouble())
        val clip = Rect(0, HEADER, width, listHeight(height))
        val left = contentLeft(width)
        for ((index, row) in rows.withIndex()) {
            val top = entryTop(index)
            val visible = top + ENTRY_HEIGHT >= HEADER && top <= HEADER + listHeight(height)
            when (row) {
                is Row.Header -> move(row.element, left + CONTENT_WIDTH / 2 - row.element.size.x.toInt() / 2, top + 4, visible, clip)
                is Row.Rule -> move(row.element, left + CONTENT_WIDTH - CONTROL_WIDTH - 1, top + 2, visible, clip)
            }
        }
        val footer = ScreenSpec.HeaderFooter(width, height, HEADER)
        val buttons = footer.centerX(2 * ScreenSpec.BUTTON_WIDTH + SPACING)
        move(done, buttons, footer.footerButtonY)
        move(cancel, buttons + ScreenSpec.BUTTON_WIDTH + SPACING, footer.footerButtonY)
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (!edits.received || position.y < HEADER || position.y >= HEADER + listHeight(height)) return true
        scrollTo(scroll - scrollOffset.y * (ENTRY_HEIGHT / 2))
        return true
    }

    private fun scrollTo(value: Double) {
        scroll = value.coerceIn(0.0, maxScroll(height).toDouble())
        hide()
        forceSilentApply()
        refreshHover()
    }

    override fun narratables(): List<NarratableEntry> {
        if (!edits.received) return super.narratables()
        val listed = rows.map { it.element }.toSet()
        return listOf(widgetRowList(rows, rows.map { listOf(it.element) }, hoveredRow, rowSelector)) + super.narratables().filter { it.element !in listed }
    }

    override val focusRows get() = rows.map { listOf(it.element) }

    /** List widgets, scrolled out or not, come before the footer. */
    override fun focusOrder(): List<Placed> {
        val listed = rows.map { it.element }.toSet()
        return placed.filter { it.element === search } + placed.filter { it.element in listed } + placed.filter { it.element === done || it.element === cancel }
    }

    override fun onNavigated(element: Element) {
        val index = rows.indexOfFirst { it.element === element }.takeIf { it >= 0 } ?: return
        val top = entryTop(index)
        val bottom = top + ENTRY_HEIGHT
        when {
            top < HEADER + 2 -> scroll += top - HEADER - 2
            bottom > HEADER + listHeight(height) - 2 -> scroll += bottom - HEADER - listHeight(height) + 2
        }
        forceSilentApply()
    }

    /** Statement 17 step 6: the hovered rule entry's tooltip at the mouse, beside the cursor. */
    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        super.onMouseMove(position, absolute)
        val left = width / 2 - ROW_WIDTH / 2
        val rects = rows.indices.map { intArrayOf(left, entryTop(it), ROW_WIDTH, ENTRY_HEIGHT) }
        val index = WidgetNarration.hoveredRow(intArrayOf(0, HEADER, width, listHeight(height)), rects, position.x.toDouble(), position.y.toDouble(), true, !guiRenderer.widgetInput.inputType.isKeyboard)
        val row = index?.let { rows.getOrNull(it) } as? Row.Rule
        if (index == hoveredRow && row === hovered) return true
        hide()
        hoveredRow = index
        hovered = row
        if (row != null) tooltip = TextPopper(guiRenderer, absolute, tooltip(row.rule)).apply { show() }
        return true
    }

    override fun onMouseLeave(): Boolean {
        hide()
        return super.onMouseLeave()
    }

    override fun onHide() {
        hide()
        super.onHide()
    }

    private fun hide() {
        tooltip?.let { guiRenderer.popper -= it }
        tooltip = null
        hovered = null
        hoveredRow = null
    }

    fun tooltip(rule: GameRules.Rule): ChatComponent {
        val lines = ArrayList<ChatComponent>()
        lines += TextComponent(rule.id, color = ChatColors.YELLOW)
        ScreenText.trOrNull(context, rule.description)?.let { description -> for (line in TextWidgets.multiLine(description.message, glyphs, DESCRIPTION_WIDTH)) lines += TextComponent(line) }
        lines += TextComponent(tr("editGamerule.default", GameRules.format(rule.default)).message, color = ChatColors.GRAY)
        return BaseComponent(*lines.flatMapIndexed { index, line -> if (index == 0) listOf(line) else listOf(TextComponent("\n"), line) }.toTypedArray())
    }

    override fun drawBackground(canvas: HudCanvas) {
        super.drawBackground(canvas)
        if (!edits.received) return
        ScreenBackground.tile(canvas, if (session == null) LanguageSettingsMenu.LIST else LanguageSettingsMenu.LIST_IN_WORLD, 0, HEADER, width, listHeight(height), ScreenSpec.MENU_TILE, 0, -(scroll.toInt() % ScreenSpec.MENU_TILE))
    }

    override fun drawForeground(canvas: HudCanvas) {
        val title = tr("editGamerule.title")
        canvas.text(title, ScreenSpec.frameX(width, stackWidth()) + (stackWidth() - canvas.width(title)) / 2, STACK_TOP)
        if (!edits.received) return drawLoading(canvas)
        val list = HudCanvas(guiRenderer, canvas.offset, canvas.consumer.scissor(canvas.offset.x, canvas.offset.y + HEADER, canvas.offset.x + width, canvas.offset.y + HEADER + listHeight(height)), canvas.options)
        val left = contentLeft(width)
        for ((index, row) in rows.withIndex()) {
            if (row !is Row.Rule) continue
            val top = entryTop(index) + 2
            if (top + ENTRY_HEIGHT < HEADER || top > HEADER + listHeight(height)) continue
            if (row.lines.size == 1) list.text(TextComponent(row.lines[0]), left, top + 5) else for ((line, text) in row.lines.withIndex()) list.text(TextComponent(text), left, top + 10 * line)
        }
        ScreenBackground.tile(canvas, if (session == null) ScreenSprites.HEADER_SEPARATOR else LanguageSettingsMenu.HEADER_IN_WORLD, 0, HEADER - 2, width, 2, ScreenSpec.MENU_TILE)
        ScreenBackground.tile(canvas, if (session == null) ScreenSprites.FOOTER_SEPARATOR else LanguageSettingsMenu.FOOTER_IN_WORLD, 0, HEADER + listHeight(height), width, 2, ScreenSpec.MENU_TILE)
        listBar.draw(canvas)
    }

    override val listBar = ListScrollBar(guiRenderer, ::area, ::scrollTo)
    private fun area() = ScrollArea(0, HEADER, width, listHeight(height), ENTRY_HEIGHT * rows.size + 4, barX = width / 2 + ROW_WIDTH / 2 + 8).takeIf { edits.received }?.also { it.amount = scroll }

    /** Statement 15: the loading dots widget (ui/widgets statement 88). */
    private fun drawLoading(canvas: HudCanvas) {
        val message = tr("editGamerule.inGame.downloadingGamerules")
        val top = loadingTop(height)
        canvas.text(message, (width - canvas.width(message)) / 2, top + 2)
        val dots = TextComponent(TextWidgets.loadingFrame(System.currentTimeMillis()))
        canvas.text(dots, ScreenSpec.centeredLeft(width / 2, canvas.width(dots)), top + TextWidgets.LOADING_DOTS_HEIGHT - 11, TextWidgets.LOADING_DOTS_COLOR)
    }

    override val animated get() = !edits.received

    companion object {
        const val HEADER = 36
        const val STACK_TOP = 4
        const val STACK_SPACING = 4
        const val SEARCH_WIDTH = 200
        const val SEARCH_HEIGHT = 15
        const val ROW_WIDTH = 220
        const val CONTENT_WIDTH = ROW_WIDTH - 4
        const val ENTRY_HEIGHT = 24
        const val CONTROL_WIDTH = 44
        const val LABEL_WIDTH = 170
        const val DESCRIPTION_WIDTH = 150
        const val MAX_LENGTH = 32
        const val SPACING = 8
        const val VALID = 0xFFE0E0E0.toInt()
        const val INVALID = 0xFFFF0000.toInt()

        fun loadingTop(height: Int) = min(HEADER + ScreenSpec.CONTENT_MARGIN, height - ScreenSpec.FOOTER - TextWidgets.LOADING_DOTS_HEIGHT)

        fun open(guiRenderer: GUIRenderer) {
            if (guiRenderer.context.session == null) return
            guiRenderer.gui.push(GameRulesScreen(guiRenderer))
        }
    }
}
