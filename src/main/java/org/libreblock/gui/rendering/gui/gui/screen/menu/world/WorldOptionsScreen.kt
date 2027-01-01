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
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsSpec as Spec
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostOptionsSpec as Host
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.TipButton
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.TipTextBox
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.singleplayer.LanHost
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.WorldHost

/**
 * The world options screen (spec ui/world-options-remote part A); on a hosted world with the host part of spec ui/lan-host statements 7 to 33.
 * Keep class: a return keeps the wanted values and Apply. [scope] runs the scope change of a hosted world's Apply.
 */
class WorldOptionsScreen(
    guiRenderer: GUIRenderer,
    val worldHost: WorldHost? = guiRenderer.context.session?.let { SingleplayerSessions.manager(it) },
    private val scope: (WorldHost, Host.Scope) -> Unit = { host, scope -> HostedWorld.changeScope(guiRenderer, host, scope) },
) : SpecScreen(guiRenderer) {
    private val session = context.session!!
    val state = session.world.difficulty.let { Spec.State.of(it?.difficulty, it?.locked, session.world.hardcore) }

    /** Statement 16: the values read from the host when the screen is built. */
    val host = worldHost?.let {
        val published = it.published
        Host.State(
            Host.Initial(it.defaultGameMode, session.player.localGamemode, it.allowCommands, published, it.publishedPort ?: 0, it.commandAccess, it.forcedGameMode, session.world.hardcore, it.demo),
            session.player.permissionLevel,
            hostAccess = { it.commandAccess },
            hostForce = { it.forcedGameMode },
        )
    }
    private val section = add(OptionsListScreen.HeaderElement(guiRenderer, TextComponent(tr("options.worldOptions.general.title").message).bold().underline()))
    val defaultMode = host?.let { add(TipButton(guiRenderer, Spec.GRID_WIDTH, { tip(it.default) }) { reverse -> it.cycleDefault(reverse); changed() }) }
    val personal = host?.personal?.let { add(TipButton(guiRenderer, Spec.GRID_WIDTH, { tip(host.personal) }) { reverse -> host.cyclePersonal(reverse); changed() }) }
    val allow = host?.let { add(TipButton(guiRenderer, ScreenSpec.BUTTON_WIDTH, { tip(it.allow) }) { _ -> it.toggleAllow(); refreshDifficulty(); changed(); reread(all = true) }) }
    val difficulty = add(TooltipButtonElement(guiRenderer, "", Spec.DIFFICULTY_WIDTH) { cycleDifficulty(false) }.apply {
        previousStep = { cycleDifficulty(true) }
        cycle = { CycleNarration(tr("options.difficulty").plain, name(state.shown).plain, name(state.next()).plain) }
    })
    val lock = add(LockButtonElement(guiRenderer, { tr("narrator.button.difficulty_lock") }) { toggleLock() }.apply {
        narrationTitle = { WidgetNarration.join(WidgetNarration.buttonTitle(it, it.tr("narrator.button.difficulty_lock")), it.tr(if (locked) "narrator.button.difficulty_lock.locked" else "narrator.button.difficulty_lock.unlocked")) }
    })
    val gameRules = add(TooltipButtonElement(guiRenderer, tr("editGamerule.inGame.button"), ScreenSpec.BUTTON_WIDTH) { GameRulesScreen.open(guiRenderer) })
    private val multiplayer = host?.let { add(OptionsListScreen.HeaderElement(guiRenderer, TextComponent(tr(Host.MULTIPLAYER_TITLE).message).bold().underline())) }
    val lan = host?.let { add(TipButton(guiRenderer, ScreenSpec.BUTTON_WIDTH, { tip(it.lan) }) { _ -> it.toggleLan(); changed(); reread(all = true) }) }
    val port = host?.let { add(TipTextBox(guiRenderer, "", MAX_PORT_LENGTH, ScreenSpec.BUTTON_WIDTH, { tr(it.boxError ?: Host.PORT, LanHost.MIN_PORT, LanHost.MAX_PORT) }) { text -> if (!syncing) { it.typed(text); changed() } }) }
    val access = host?.let { add(TipButton(guiRenderer, ScreenSpec.BUTTON_WIDTH, { tip(it.access) }) { _ -> it.toggleAccess(); changed(); if (!it.pendingAccess) reread(all = false) }) }
    val force = host?.let { add(TipButton(guiRenderer, ScreenSpec.BUTTON_WIDTH, { tip(it.force) }) { _ -> it.toggleForce(); changed() }) }
    val apply = button(tr("menu.multiplayerOptions.applyChanges")) { applyChanges() }
    val cancel = button(tr("gui.cancel")) { close() }
    private val content: List<Element> = listOfNotNull(section, defaultMode, personal, allow, difficulty, lock, gameRules, multiplayer, lan, port, access, force)
    private val contentHeight = Spec.contentHeight(host != null, personal != null)
    private var syncing = false
    private var polling = false

    /** Counts the user's changes, so a host read that lands after one is dropped. */
    private var edits = 0
    private var ticks = 0
    var scroll = 0.0
        private set

    override val keepsState get() = true
    override val narrationTitle get() = tr("options.worldOptions.title").plain

    /** Statement 10: the host player counts as gamemaster whatever its permission level. */
    private val gameMaster get() = host != null || Spec.gameMaster(session.player.permissionLevel)

    init {
        updateGameRules()
        refresh()
        sync()
        apply.disabled = true
        val worldHost = worldHost
        if (worldHost != null) whenRead { hostGuests(worldHost.commandAccess, worldHost.forcedGameMode); sync() }
    }

    /** Reads the host's guest values anew off the render thread; [then] runs on the render thread once they are in, unless the user changed something meanwhile. */
    private fun whenRead(then: Host.State.() -> Unit) {
        val worldHost = worldHost ?: return
        val host = host ?: return
        val edit = edits
        HostedWorld.read({ worldHost.refresh() }, failed = {}) { context.queue += { if (edit == edits) host.then() } }
    }

    /** The guest controls again with the host's values read anew; the reaction's Apply state follows. */
    private fun reread(all: Boolean) = whenRead {
        hostReread(all)
        sync()
        apply.disabled = !Host.apply(state, host)
    }

    private fun tip(control: Host.Control<*>?): ChatComponent? = control?.tooltip?.let { tr(it) }

    private fun value(value: Any?): String = when (value) {
        is Boolean -> tr(if (value) "options.on" else "options.off").message
        is Gamemodes -> tr(Host.gameModeKey(value)).message
        else -> value.toString()
    }

    private fun label(button: TipButton?, name: String, control: Host.Control<*>?) {
        if (button == null || control == null) return
        button.update(TextComponent(OptionsSpec.generic(tr(name).message, value(control.value), optionLabels)), control.active)
        button.cycle = { CycleNarration(tr(name).message, value(control.value), value(next(control.value))) }
    }

    private fun next(value: Any?): Any? = when (value) {
        is Boolean -> !value
        is Gamemodes -> Host.cycle(value)
        else -> value
    }

    override fun relabel() {
        super.relabel()
        section.text = TextComponent(tr("options.worldOptions.general.title").message).bold().underline()
        section.forceSilentApply()
        multiplayer?.let {
            it.text = TextComponent(tr(Host.MULTIPLAYER_TITLE).message).bold().underline()
            it.forceSilentApply()
        }
        updateGameRules()
        sync()
        labels()
        forceSilentApply()
    }

    /** Shows the host part of the model on its widgets. */
    private fun sync() {
        val host = host ?: return
        label(defaultMode, Host.DEFAULT_NAME, host.default)
        label(personal, Host.PERSONAL_NAME, host.personal)
        label(allow, Host.ALLOW_NAME, host.allow)
        label(lan, Host.LAN_NAME, host.lan)
        label(access, Host.ACCESS_NAME, host.access)
        label(force, Host.FORCE_NAME, host.force)
        val port = port ?: return
        syncing = true
        port.value = host.boxText
        syncing = false
        port.editable = host.boxActive
        port.active = host.boxActive
        port.placeholder = host.hint?.toString() ?: tr(Host.PORT).message
        port.textColor = if (host.boxValid) Host.VALID_COLOR else Host.INVALID_COLOR
        port.refresh()
        if (host.unfocus) {
            host.unfocus = false
            if (focusedElement === port) {
                focus(null)
                port.onFocusChange(false)
            }
        }
        cacheUpToDate = false
    }

    private fun name(difficulty: Difficulties) = tr("options.difficulty.${difficulty.name.lowercase()}")

    private fun cycleDifficulty(reverse: Boolean) {
        state.cycle(reverse)
        changed()
    }

    private fun toggleLock() {
        state.toggleLock()
        changed()
    }

    /** Statement 30. */
    private fun changed() {
        edits++
        labels()
        sync()
        apply.disabled = !Host.apply(state, host)
    }

    private fun labels() {
        difficulty.textElement.text = OptionsSpec.generic(tr("options.difficulty").message, name(state.shown).message, optionLabels)
        lock.locked = state.wantedLock
    }

    /** Statement 8; on a hosted world spec ui/lan-host statement 10. */
    private fun updateGameRules() {
        host?.let {
            gameRules.disabled = !it.gameRulesActive
            gameRules.tooltip = it.gameRulesTooltip?.let { key -> tr(key) }
            return
        }
        gameRules.disabled = !gameMaster
        gameRules.tooltip = if (gameMaster) null else tr(Spec.GAME_RULES_TOOLTIP)
    }

    private fun refreshDifficulty() {
        state.refresh()
        updateGroup()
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

    /** Statement 13; a hosted world refreshes and stays open (spec ui/lan-host statement 22). */
    fun gameMasterChanged(gained: Boolean) {
        host?.let {
            it.refresh(gained, crossing = true)
            updateGameRules()
            refresh()
            sync()
            return
        }
        updateGameRules()
        refresh()
        if (!gained) close()
    }

    /** Spec ui/lan-host statement 28. */
    fun personalGameModeChanged(mode: Gamemodes) {
        host?.hostPersonal(mode) ?: return
        sync()
    }

    /** Spec ui/lan-host statement 29. */
    fun defaultGameModeChanged(mode: Gamemodes) {
        host?.hostDefault(mode) ?: return
        sync()
    }

    /** The host sends no notice of a default game mode change, so it is read once a second while the screen is open. */
    override fun tick() {
        super.tick()
        val worldHost = worldHost ?: return
        val host = host ?: return
        if (polling || ++ticks % HOST_POLL_TICKS != 0) return
        polling = true
        HostedWorld.read({ worldHost.defaultGameMode }, failed = { context.queue += { polling = false } }) { mode ->
            context.queue += {
                polling = false
                if (mode != host.initialDefault) defaultGameModeChanged(mode)
            }
        }
    }

    /** The packets, or on a hosted world the host steps with the packets sent after the host has set the difficulty. */
    private fun send() {
        val worldHost = worldHost?.takeIf { host != null }
        val packets = state.packets(difficulty = worldHost == null)
        val host = host
        if (worldHost == null || host == null) return packets.forEach(session.connection::send)
        val changes = host.changes().copy(difficulty = state.changedDifficulty)
        val lock = {
            val send = { packets.forEach(session.connection::send) }
            if (packets.isNotEmpty() && worldHost is SingleplayerManager) worldHost.lockDifficulty(session, send) else send()
        }
        if (changes.any || packets.isNotEmpty()) HostedWorld.apply(worldHost, changes, lock, { HostedWorld.rejected(guiRenderer, it) }) { scope(worldHost, it) }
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
        scroll = scroll.coerceIn(0.0, Spec.maxScroll(height, contentHeight).toDouble())
        val offset = scroll.toInt()
        val clip = Rect(Spec.scrollX(width), Spec.HEADER, Spec.SCROLL_WIDTH, Spec.scrollHeight(height))
        val left = Spec.columnX(width, 0)
        val right = Spec.columnX(width, 1)
        var row = 1
        move(section, Spec.sectionX(width, section.size.x.toInt()), Spec.rowY(0, offset), clip = clip)
        defaultMode?.let { move(it, left, Spec.rowY(row++, offset), clip = clip) }
        personal?.let { move(it, left, Spec.rowY(row++, offset), clip = clip) }
        val cells = listOfNotNull(allow, difficulty, gameRules)
        for ((index, cell) in cells.withIndex()) {
            val x = if (index % 2 == 0) left else right
            val y = Spec.rowY(row + index / 2, offset)
            move(cell, x, y, clip = clip)
            if (cell === difficulty) move(lock, x + Spec.DIFFICULTY_WIDTH, y, clip = clip)
        }
        multiplayer?.let { header ->
            val grid = Spec.multiplayerGrid(personal != null)
            move(header, Spec.sectionX(width, header.size.x.toInt()), Spec.rowY(0, offset, grid), clip = clip)
            move(lan!!, left, Spec.rowY(1, offset, grid), clip = clip)
            move(port!!, right, Spec.rowY(1, offset, grid), clip = clip)
            move(access!!, left, Spec.rowY(2, offset, grid), clip = clip)
            move(force!!, right, Spec.rowY(2, offset, grid), clip = clip)
        }
        val footer = ScreenSpec.HeaderFooter(width, height, Spec.HEADER, Spec.FOOTER)
        val buttons = footer.centerX(2 * ScreenSpec.BUTTON_WIDTH + Spec.COLUMN_SPACING)
        move(apply, buttons, footer.footerButtonY)
        move(cancel, buttons + ScreenSpec.BUTTON_WIDTH + Spec.COLUMN_SPACING, footer.footerButtonY)
    }

    /** Wheel inside the scroll area scrolls it and never reaches its buttons (ui/widgets statement 79). */
    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val x = position.x - Spec.scrollX(width)
        val y = position.y - Spec.HEADER
        if (x < 0 || y < 0 || x >= Spec.SCROLL_WIDTH || y >= Spec.scrollHeight(height)) return true
        if (contentHeight <= Spec.scrollHeight(height)) return true
        scrollTo(scroll - scrollOffset.y * Spec.WHEEL_STEP)
        return true
    }

    private fun scrollTo(value: Double) {
        scroll = value.coerceIn(0.0, Spec.maxScroll(height, contentHeight).toDouble())
        forceSilentApply()
        refreshHover()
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
        val (u, v) = Spec.textureStart(width, height, scroll.toInt())
        ScreenBackground.tile(canvas, LanguageSettingsMenu.LIST_IN_WORLD, 0, Spec.HEADER, width, height - Spec.HEADER - Spec.FOOTER, ScreenSpec.MENU_TILE, -u, -v)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val title = tr("options.worldOptions.title")
        canvas.text(title, ScreenSpec.frameX(width, canvas.width(title)), ScreenSpec.HeaderFooter(width, height).titleY)
        ScreenBackground.separator(canvas, LanguageSettingsMenu.HEADER_IN_WORLD, 0, Spec.HEADER - 2, width)
        ScreenBackground.separator(canvas, LanguageSettingsMenu.FOOTER_IN_WORLD, 0, height - Spec.FOOTER, width)
        listBar.draw(canvas)
    }

    override val listBar = ListScrollBar(guiRenderer, ::area, ::scrollTo)
    private fun area() = ScrollArea(Spec.scrollX(width), Spec.HEADER, Spec.SCROLL_WIDTH, Spec.scrollHeight(height), contentHeight).also { it.amount = scroll }

    companion object {
        private const val MAX_PORT_LENGTH = 32
        private const val HOST_POLL_TICKS = 20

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

        /** Spec ui/lan-host statement 28: game event 3 while the screen is open. */
        fun personalGameModeChanged(guiRenderer: GUIRenderer, mode: Gamemodes) {
            (guiRenderer.gui.screens.firstOrNull() as? WorldOptionsScreen)?.personalGameModeChanged(mode)
        }

        /** Statement 12. */
        fun difficultyChanged(guiRenderer: GUIRenderer) {
            (guiRenderer.gui.screens.firstOrNull() as? WorldOptionsScreen)?.difficultyChanged()
        }
    }
}
