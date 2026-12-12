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
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatRestrictionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsSpec as Spec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.ScrollArea

/** The world options screen as shown without an integrated server (spec ui/world-options-remote part A). Keep class: a return keeps the wanted values and Apply. */
class WorldOptionsScreen(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
    private val session = context.session!!
    val state = session.world.difficulty.let { Spec.State.of(it?.difficulty, it?.locked, session.world.hardcore) }
    private val section = add(OptionsListScreen.HeaderElement(guiRenderer, TextComponent(tr("options.worldOptions.general.title").message).bold().underline()))
    val difficulty = add(TooltipButtonElement(guiRenderer, "", Spec.DIFFICULTY_WIDTH) { cycle() })
    val lock = add(LockButtonElement(guiRenderer, { BaseComponent(tr("narrator.button.difficulty_lock"), TextComponent(", "), tr(if (it) "narrator.button.difficulty_lock.locked" else "narrator.button.difficulty_lock.unlocked")) }) { toggleLock() })
    val gameRules = add(TooltipButtonElement(guiRenderer, tr("editGamerule.inGame.button"), ScreenSpec.BUTTON_WIDTH) { GameRulesScreen.open(guiRenderer) })
    val restrictions = button(tr("restrictions_screen.button")) { ChatRestrictionsScreen.open(guiRenderer) }
    val apply = button(tr("menu.multiplayerOptions.applyChanges")) { applyChanges() }
    val cancel = button(tr("gui.cancel")) { close() }
    private val content: List<Element> = listOf(section, difficulty, lock, gameRules, restrictions)
    var scroll = 0
        private set

    override val keepsState get() = true
    override val narrationTitle get() = tr("options.worldOptions.title").plain

    private val gameMaster get() = Spec.gameMaster(session.player.permissionLevel)

    init {
        apply.disabled = true
        updateGameRules()
        refresh()
    }

    private fun name(difficulty: Difficulties) = tr("options.difficulty.${difficulty.name.lowercase()}")

    private fun cycle() {
        state.cycle(guiRenderer.isKeyDown(ModifierKeys.SHIFT))
        changed()
    }

    private fun toggleLock() {
        state.toggleLock()
        changed()
    }

    private fun changed() {
        labels()
        apply.disabled = !state.apply
    }

    private fun labels() {
        difficulty.textElement.text = OptionsSpec.generic(tr("options.difficulty").message, name(state.shown).message)
        lock.locked = state.wantedLock
    }

    /** Statement 8. */
    private fun updateGameRules() {
        gameRules.disabled = !gameMaster
        gameRules.tooltip = if (gameMaster) null else tr(Spec.GAME_RULES_TOOLTIP)
    }

    /** Statement 7: the buttons show the wanted values, then the enable rules run. */
    fun refresh() {
        state.refresh()
        updateGroup()
    }

    private fun updateGroup() {
        labels()
        val tooltip = Spec.groupTooltip(gameMaster, session.world.difficulty?.locked == true, session.world.hardcore)
        difficulty.disabled = tooltip != null
        lock.disabled = tooltip != null
        difficulty.tooltip = tooltip?.let { tr(it) }
        cacheUpToDate = false
    }

    /** Statement 12: the button shows the level difficulty, the lock keeps the wanted value. */
    fun difficultyChanged() {
        state.shown = session.world.difficulty?.difficulty ?: Difficulties.NORMAL
        updateGroup()
    }

    /** Statement 13. */
    fun gameMasterChanged(gained: Boolean) {
        updateGameRules()
        refresh()
        if (!gained) close()
    }

    private fun send() {
        for (packet in state.packets()) session.connection.send(packet)
    }

    /** Statement 10. */
    private fun applyChanges() {
        if (!state.asksLock) {
            send()
            return close()
        }
        lateinit var popup: PopupScreen
        popup = PopupScreen(guiRenderer, this, tr("difficulty.lock.title"), tr("difficulty.lock.question", name(state.wantedDifficulty)), listOf(
            tr("gui.yes") to { send(); popup.close(); close() },
            tr("gui.no") to { popup.close() },
        ))
        guiRenderer.gui.push(popup)
    }

    override fun onOpen() {
        super.onOpen()
        refresh()
    }

    override fun layout(width: Int, height: Int) {
        scroll = scroll.coerceIn(0, Spec.maxScroll(height))
        val clip = Rect(Spec.scrollX(width), Spec.HEADER, Spec.SCROLL_WIDTH, Spec.scrollHeight(height))
        move(section, Spec.sectionX(width, section.size.x.toInt()), Spec.rowY(0, scroll), clip = clip)
        move(difficulty, Spec.columnX(width, 0), Spec.rowY(1, scroll), clip = clip)
        move(lock, Spec.columnX(width, 0) + Spec.DIFFICULTY_WIDTH, Spec.rowY(1, scroll), clip = clip)
        move(gameRules, Spec.columnX(width, 1), Spec.rowY(1, scroll), clip = clip)
        move(restrictions, Spec.columnX(width, 0), Spec.rowY(2, scroll), clip = clip)
        val footer = ScreenSpec.HeaderFooter(width, height, Spec.HEADER, Spec.FOOTER)
        val left = footer.centerX(2 * ScreenSpec.BUTTON_WIDTH + Spec.COLUMN_SPACING)
        move(apply, left, footer.footerButtonY)
        move(cancel, left + ScreenSpec.BUTTON_WIDTH + Spec.COLUMN_SPACING, footer.footerButtonY)
    }

    /** Wheel inside the scroll area scrolls it and never reaches its buttons (ui/widgets statement 79). */
    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val x = position.x - Spec.scrollX(width)
        val y = position.y - Spec.HEADER
        if (x < 0 || y < 0 || x >= Spec.SCROLL_WIDTH || y >= Spec.scrollHeight(height)) return true
        scrollTo((scroll - scrollOffset.y * Spec.WHEEL_STEP).toInt())
        return true
    }

    private fun scrollTo(value: Int) {
        scroll = value.coerceIn(0, Spec.maxScroll(height))
        forceSilentApply()
    }

    /** A widget focused by keyboard is scrolled into the box (ui/widgets statement 80). */
    override fun onNavigated(element: Element) {
        if (element !in content) return
        val top = position(element)?.y?.toInt() ?: return
        val bottom = top + element.size.y.toInt()
        val boxBottom = Spec.HEADER + Spec.scrollHeight(height)
        when {
            top < Spec.HEADER -> scrollTo(scroll + top - Spec.HEADER - Spec.RESERVE)
            bottom > boxBottom -> scrollTo(scroll + bottom - boxBottom + Spec.RESERVE)
        }
    }

    override fun drawBackground(canvas: HudCanvas) {
        super.drawBackground(canvas)
        ScreenBackground.tile(canvas, LanguageSettingsMenu.LIST_IN_WORLD, 0, Spec.HEADER, width, height - Spec.HEADER - Spec.FOOTER, ScreenSpec.MENU_TILE, 0, -(scroll % ScreenSpec.MENU_TILE))
    }

    override fun drawForeground(canvas: HudCanvas) {
        val title = tr("options.worldOptions.title")
        canvas.text(title, ScreenSpec.centeredLeft(width / 2, canvas.width(title)), ScreenSpec.HeaderFooter(width, height).titleY)
        ScreenBackground.tile(canvas, LanguageSettingsMenu.HEADER_IN_WORLD, 0, Spec.HEADER - 2, width, 2, ScreenSpec.MENU_TILE)
        ScreenBackground.tile(canvas, LanguageSettingsMenu.FOOTER_IN_WORLD, 0, height - Spec.FOOTER, width, 2, ScreenSpec.MENU_TILE)
        val bar = ScrollArea(Spec.scrollX(width), Spec.HEADER, Spec.SCROLL_WIDTH, Spec.scrollHeight(height), Spec.CONTENT_HEIGHT)
        bar.amount = scroll.toDouble()
        if (!bar.canScroll) return
        canvas.sprite(ScreenSprites[guiRenderer, "widget/scroller_background"], bar.barX.toFloat(), bar.y.toFloat(), ScrollArea.BAR_WIDTH.toFloat(), bar.height.toFloat())
        canvas.sprite(ScreenSprites[guiRenderer, "widget/scroller"], bar.barX.toFloat(), bar.handleTop.toFloat(), ScrollArea.BAR_WIDTH.toFloat(), bar.handleHeight.toFloat())
    }

    companion object {
        fun open(guiRenderer: GUIRenderer) {
            if (guiRenderer.context.session == null) return
            guiRenderer.gui.push(WorldOptionsScreen(guiRenderer))
        }

        /** Statement 13: only the open world options or game rules screen hears of a crossing. */
        fun gameMasterChanged(guiRenderer: GUIRenderer, gained: Boolean) {
            when (val top = guiRenderer.gui.screens.firstOrNull()) {
                is WorldOptionsScreen -> top.gameMasterChanged(gained)
                is GameRulesScreen -> if (!gained) {
                    top.close()
                    (guiRenderer.gui.screens.firstOrNull() as? WorldOptionsScreen)?.gameMasterChanged(false)
                }
            }
        }

        /** Statement 12. */
        fun difficultyChanged(guiRenderer: GUIRenderer) {
            (guiRenderer.gui.screens.firstOrNull() as? WorldOptionsScreen)?.difficultyChanged()
        }
    }
}
