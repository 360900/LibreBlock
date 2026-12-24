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
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.narrator.WorldNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.PackSelectionScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.GameRulesScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldRecreation
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.creation.CreationPacks
import org.libreblock.singleplayer.creation.CreationFiles
import org.libreblock.singleplayer.creation.WorldCreation
import org.libreblock.singleplayer.creation.WorldFolder
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * The Create New World screen (spec ui/world-create): the Game, World and More tabs, Create and Cancel. [recreation] prefills it for Re-Create
 * (statement 84); [leave] runs on Cancel (back to the world list or the title screen) and [created] with the new store world after Create.
 */
class CreateWorldScreen(
    guiRenderer: GUIRenderer,
    val store: WorldStore = WorldStore(),
    recreation: WorldRecreation? = null,
    private val created: ((SingleplayerWorld) -> Unit)? = null,
    private val leave: () -> Unit = { guiRenderer.gui.pop() },
) : WorldScreen(guiRenderer), EscapeHandler {
    enum class Tab(val key: String) { GAME("createWorld.tab.game.title"), WORLD("createWorld.tab.world.title"), MORE("createWorld.tab.more.title") }

    val state = WorldCreation(tr("selectWorld.newWorld").message, recreation)
    var packFolder: Path? = recreation?.dataPacks
        private set
    private var packs: CreationPacks? = null
    private var data = CreationPacks.Data()
    var proposal = ""
        private set
    var tab = Tab.GAME
        private set
    override val keepsState get() = true
    override val narrationTitle get() = tr("selectWorld.create").plain

    val tabs = Tab.entries.map { add(TabButton(it)) }

    val name = TipTextBox(guiRenderer, state.name.take(EDIT_LENGTH), EDIT_LENGTH, NAME_WIDTH, { tr("selectWorld.targetFolder", TextComponent(proposal).italic()) }) { state.name = it; propose(); refresh() }
    val gameMode = TipButton(guiRenderer, COLUMN, { tr("selectWorld.gameMode.${state.shownMode}.info") }) { state.cycleMode(it); refresh() }
    val difficulty = TipButton(guiRenderer, COLUMN, { tr("options.difficulty.${state.effectiveDifficulty}.info") }) { state.cycleDifficulty(it); refresh() }
    val allowCommands = TipButton(guiRenderer, COLUMN, { tr("selectWorld.allowCommands.info") }) { state.toggleAllowCommands(); refresh() }

    val worldType = TipButton(guiRenderer, ScreenSpec.BUTTON_WIDTH, { if (state.worldType == WorldCreation.AMPLIFIED) tr("generator.minecraft.amplified.info") else null }) { state.cycleWorldType(it, guiRenderer.isKeyDown(ModifierKeys.ALT)); refresh() }
    val customize = TipButton(guiRenderer, ScreenSpec.BUTTON_WIDTH) { customize() }
    val seed = TipTextBox(guiRenderer, state.seedText, EDIT_LENGTH, SEED_WIDTH, placeholder = tr("selectWorld.seedInfo").message) { state.seedText = it }
    val structures = TipButton(guiRenderer, SWITCH, { tr("selectWorld.mapFeatures.info") }) { state.toggleStructures(); refresh() }
    val bonusChest = TipButton(guiRenderer, SWITCH) { state.toggleBonusChest(); refresh() }

    val gameRules = TipButton(guiRenderer, COLUMN) { openGameRules() }
    val experiments = TipButton(guiRenderer, COLUMN) { openExperiments() }
    val dataPacks = TipButton(guiRenderer, COLUMN) { openDataPacks() }

    val createButton = button(tr("selectWorld.create")) { create() }
    val cancelButton = button(tr("gui.cancel")) { cancel() }

    private val tabWidgets: Map<Tab, List<Element>> = mapOf(
        Tab.GAME to listOf(name, gameMode, difficulty, allowCommands),
        Tab.WORLD to listOf(worldType, customize, seed, structures, bonusChest),
        Tab.MORE to listOf(gameRules, experiments, dataPacks),
    )
    private var built = false

    init {
        name.narrationTitle = { WidgetNarration.editBoxTitle(it, it.tr("selectWorld.enterName"), name.value) }
        seed.narrationTitle = { WorldNarration.seedBox(it, it.tr("selectWorld.enterSeed"), seed.value) }
        gameMode.cycle = { CycleNarration(tr("selectWorld.gameMode").plain, tr("selectWorld.gameMode.${state.shownMode}").plain, tr("selectWorld.gameMode.${state.nextMode().key}").plain) }
        difficulty.cycle = { CycleNarration(tr("options.difficulty").plain, tr("options.difficulty.${state.effectiveDifficulty}").plain, tr("options.difficulty.${state.nextDifficulty()}").plain) }
        allowCommands.cycle = { CycleNarration(tr("selectWorld.allowCommands").plain, onOff(state.allowCommands).plain, onOff(!state.allowCommands).plain) }
        worldType.cycle = { CycleNarration(tr("selectWorld.mapType").plain, tr(WorldCreation.typeKey(state.worldType)).plain, tr(WorldCreation.typeKey(state.nextWorldType(guiRenderer.isKeyDown(ModifierKeys.ALT)))).plain) }
        structures.cycle = { CycleNarration(tr("selectWorld.mapFeatures").plain, onOff(state.effectiveStructures).plain, onOff(!state.effectiveStructures).plain) }
        bonusChest.cycle = { CycleNarration(tr("selectWorld.bonusItems").plain, onOff(state.effectiveBonusChest).plain, onOff(!state.effectiveBonusChest).plain) }
        structures.narration = { output, focused -> WorldNarration.switch(output, tr("selectWorld.mapFeatures").plain, state.effectiveStructures, !structures.disabled, focused, tooltip = tr("selectWorld.mapFeatures.info").plain) }
        bonusChest.narration = { output, focused -> WorldNarration.switch(output, tr("selectWorld.bonusItems").plain, state.effectiveBonusChest, !bonusChest.disabled, focused) }
        propose()
        for (widget in tabWidgets[tab]!!) add(widget)
        gameRules.update(tr("selectWorld.gameRules"), true)
        experiments.update(tr("selectWorld.experiments"), true)
        dataPacks.update(tr("selectWorld.dataPacks"), true)
        refresh()
    }

    /** Statements 25 to 31. */
    private fun propose() {
        proposal = try {
            WorldFolder.proposal(store.saves, state.name, tr("selectWorld.newWorld").message, store.worlds.map { it.directoryName })
        } catch (_: IOException) {
            WorldFolder.sanitize(WorldFolder.base(state.name, tr("selectWorld.newWorld").message))
        }
    }

    private fun onOff(on: Boolean) = tr(if (on) "options.on" else "options.off")

    private fun value(name: String, value: ChatComponent) = tr("options.generic_value", tr(name), value)

    /** Statement 11: every widget follows the effective values. */
    fun refresh() {
        gameMode.update(value("selectWorld.gameMode", tr("selectWorld.gameMode.${state.shownMode}")), state.modeActive)
        difficulty.update(value("options.difficulty", tr("options.difficulty.${state.effectiveDifficulty}")), state.difficultyActive)
        allowCommands.update(value("selectWorld.allowCommands", onOff(state.allowCommands)), state.allowCommandsActive)
        worldType.update(value("selectWorld.mapType", tr(WorldCreation.typeKey(state.worldType))), state.worldTypeActive)
        customize.update(tr("selectWorld.customizeType"), state.customizeActive)
        structures.update(onOff(state.effectiveStructures), state.structuresActive)
        bonusChest.update(onOff(state.effectiveBonusChest), state.bonusChestActive)
        name.refresh()
        cacheUpToDate = false
    }

    /** Statement 81: selecting a tab swaps the widgets of the old tab for the new one's. */
    fun selectTab(tab: Tab, sound: Boolean) {
        if (tab == this.tab) return
        for (widget in tabWidgets[this.tab]!!) remove(widget)
        this.tab = tab
        for (widget in tabWidgets[tab]!!) add(widget)
        if (sound) WidgetSound.playClick(guiRenderer)
        forceSilentApply()
    }

    private fun push(screen: Screen) = guiRenderer.gui.push(screen)

    /** Statement 22. */
    private fun customize() {
        when (state.worldType) {
            WorldCreation.FLAT -> push(FlatWorldScreen(guiRenderer, state.flatSettings(), data.biomes, data.flatPresets, state.configuration.features) { state.overworld = WorldCreation.Overworld.Flat(it); refresh() })
            WorldCreation.SINGLE_BIOME -> push(SingleBiomeScreen(guiRenderer, state.biome(), data.biomes) { state.overworld = WorldCreation.Overworld.Fixed(it); refresh() })
        }
    }

    private fun openGameRules() = push(GameRulesScreen(guiRenderer, GameRulesScreen.Creation(state.adjustedRules()) { state.rules = it }))

    /** Statement 58: the temporary pack folder and the repository, created at the first opening; null when the folder can not be created. */
    private fun packs(): CreationPacks? {
        packs?.let { return it }
        val folder = packFolder ?: try {
            Files.createTempDirectory(WorldRecreation.TEMPORARY).also { packFolder = it }
        } catch (_: Exception) {
            guiRenderer.systemToast(tr("pack.copyFailure"), TextComponent(proposal))
            cancel()
            return null
        }
        return CreationPacks(folder, PackService.detector).also { packs = it }
    }

    private fun openExperiments(enabled: List<String> = state.configuration.enabled) {
        val packs = packs() ?: return
        push(ExperimentsScreen(guiRenderer, packs, enabled) { apply(it, false, ::openExperiments) })
    }

    private fun openDataPacks(enabled: List<String> = state.configuration.enabled) {
        val packs = packs() ?: return
        packs.repository.refresh()
        packs.repository.select(enabled)
        push(PackSelectionScreen(guiRenderer, PackSelectionScreen.DataPacks(packs) { apply(packs.repository.selectedIds, true, ::openDataPacks) }))
    }

    /** Applies a new enabled list, asking first for experimental packs if [confirm]; [reopen] reopens the screen that started the change with an enabled list. */
    fun apply(enabled: List<String>, confirm: Boolean, reopen: (List<String>) -> Unit) {
        val packs = packs ?: return
        val selection = packs.select(enabled, state.configuration)
        if (selection.enabled == state.configuration.enabled) {
            state.configuration = state.configuration.copy(disabled = selection.disabled)
            return
        }
        if (confirm && packs.experimental(enabled)) {
            lateinit var screen: ExperimentalConfirmScreen
            screen = ExperimentalConfirmScreen(guiRenderer, enabled, packs) { proceed ->
                screen.close()
                if (proceed) reload(packs, selection, reopen) else reopen(state.configuration.enabled)
            }
            return push(screen)
        }
        reload(packs, selection, reopen)
    }

    /** Runs [work] off the render thread, then [done] on it unless the screen closed meanwhile. */
    private fun <T> background(work: () -> T, done: (T) -> Unit) {
        DefaultThreadPool += ThreadPoolRunnable {
            val result = work()
            context.queue += { if (guiRenderer.gui.find(this) != null) done(result) }
        }
    }

    /** Reads the world generation data of the packs a recreated world starts with. */
    private fun load() {
        val packs = packs() ?: return
        val enabled = state.configuration.enabled
        background({ packs.data(enabled) }) { data ->
            if (state.configuration.enabled != enabled) return@background
            this.data = data
            state.loaded(data.types, data.flat, data.presets)
        }
    }

    /** Validates and applies the packs; a failed validation keeps the settings; Back reopens with the current packs, Reset with the default ones. */
    private fun reload(packs: CreationPacks, selection: WorldCreation.DataConfiguration, reopen: (List<String>) -> Unit) {
        val message = WorldMessageScreen(guiRenderer, tr("dataPack.validation.working"))
        push(message)
        val configuration = packs.reload(selection)
        val flat = (state.overworld as? WorldCreation.Overworld.Flat)?.settings
        val biome = flat?.biome ?: (state.overworld as? WorldCreation.Overworld.Fixed)?.biome
        val dimensions = state.dimensions
        val enabled = configuration.enabled
        background({ if (packs.valid(enabled, biome, flat?.structureSets.orEmpty(), dimensions)) packs.data(enabled) else null }) { result ->
            message.close()
            if (result == null) return@background validationFailed(reopen)
            data = result
            state.reloaded(configuration, result.types, result.flat, result.presets)
            refresh()
        }
    }

    private fun validationFailed(reopen: (List<String>) -> Unit) {
        lateinit var confirm: ConfirmScreen
        confirm = ConfirmScreen(guiRenderer, tr("dataPack.validation.failed"), ChatComponent.EMPTY, tr("dataPack.validation.back"), tr("dataPack.validation.reset")) { back ->
            confirm.close()
            reopen(if (back) state.configuration.enabled else WorldCreation.DEFAULT_CONFIGURATION.enabled)
        }
        push(confirm)
    }

    /** Statement 79 to 83: the warning, then the world folder, its packs and the store entry; the world then starts. */
    fun create() {
        val packs = this.packs ?: CreationPacks(packFolder)
        val message = WorldMessageScreen(guiRenderer, tr("createWorld.preparing"))
        push(message)
        background({ unstable(packs) }) { unstable ->
            message.close()
            if (state.warns(unstable)) confirmExperimental() else createWorld()
        }
    }

    /** Packs that can not be listed count as unstable. */
    private fun unstable(packs: CreationPacks) = try {
        val dimensions = state.finalDimensions(packs).takeUnless { state.debug || it.isEmpty() }
        packs.unstable(state.configuration.enabled, dimensions)
    } catch (_: Throwable) {
        true
    }

    private fun confirmExperimental() {
        lateinit var confirm: ConfirmScreen
        confirm = ConfirmScreen(guiRenderer, tr("selectWorld.warning.experimental.title"), tr("selectWorld.warning.experimental.question"), tr("gui.yes"), tr("gui.no")) { yes ->
            confirm.close()
            if (yes) createWorld()
        }
        push(confirm)
    }

    private fun createWorld() {
        val message = WorldMessageScreen(guiRenderer, tr("createWorld.preparing"))
        push(message)
        context.queue += {
            val world = try {
                val world = state.world(proposal)
                val save = store.saveFolder(world)
                Files.createDirectories(save)
                packFolder?.let { CreationFiles.copy(it, save.resolve(WorldRecreation.DATA_PACKS)) }
                store.create(world)
            } catch (_: Exception) {
                null
            }
            deletePacks()
            message.close()
            if (world == null) {
                guiRenderer.systemToast(tr("pack.copyFailure"), TextComponent(proposal))
                leave()
            } else {
                (created ?: { leave() })(world)
            }
        }
    }

    private fun deletePacks() {
        packFolder?.toFile()?.deleteRecursively()
        packFolder = null
    }

    fun cancel() {
        deletePacks()
        leave()
    }

    override fun onEscape() = cancel()

    /** Statement 9: the tab bar first, then the focused widget; an Enter nothing used presses Create. */
    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.PRESS && tabKey(key)) return true
        if (type == KeyChangeTypes.PRESS && (key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_KP_ENTER)) {
            if (focusedElement?.onKey(key, type) != true) create()
            return true
        }
        val focusedTab = tabs.find { it === focusedElement }
        if (type != KeyChangeTypes.RELEASE && focusedTab != null && (key == KeyCodes.KEY_LEFT || key == KeyCodes.KEY_RIGHT)) {
            val next = tabs.getOrNull(focusedTab.tab.ordinal + if (key == KeyCodes.KEY_LEFT) -1 else 1) ?: return true
            focus(next)
            selectTab(next.tab, true)
            return true
        }
        return super.onKey(key, type)
    }

    /** Statement 81: Control with a digit selects that tab, Control with Tab the next or, with Shift, the previous one. */
    private fun tabKey(key: KeyCodes): Boolean {
        if (!guiRenderer.isKeyDown(ModifierKeys.shortcut())) return false
        if (key == KeyCodes.KEY_TAB) {
            val delta = if (guiRenderer.isKeyDown(ModifierKeys.SHIFT)) -1 else 1
            selectTab(Tab.entries[Math.floorMod(tab.ordinal + delta, Tab.entries.size)], true)
            return true
        }
        val digit = when (key) {
            in KeyCodes.KEY_0..KeyCodes.KEY_9 -> key.ordinal - KeyCodes.KEY_0.ordinal
            in KeyCodes.KEY_KP_0..KeyCodes.KEY_KP_9 -> key.ordinal - KeyCodes.KEY_KP_0.ordinal
            else -> return false
        }
        selectTab(Tab.entries[minOf(Math.floorMod(digit - 1, 10), Tab.entries.size - 1)], true)
        return true
    }

    /** The current tab's button, its widgets, then the footer (tab order group 1, statement 6). */
    override fun focusOrder(): List<Placed> {
        val widgets = tabWidgets[tab]!!
        return placed.filter { it.element === tabs[tab.ordinal] } + placed.filter { it.element in widgets } + placed.filter { it.element === createButton || it.element === cancelButton }
    }

    override fun narrationRank(element: Element) = if (element === createButton || element === cancelButton) 1 else 0

    /** One tab bar candidate in place of the tab buttons, then the current tab's widgets; Create and Cancel sort last (ui/narration 11, 23). */
    override fun narratables(): List<NarratableEntry> {
        val focusedTab = tabs.find { it === focusedElement }
        val hoveredTab = tabs.find { hovered(it) }
        val bar = NarratableEntry(tabs, focusedTab != null, hoveredTab != null) { output ->
            val button = WidgetNarration.narratedRow(output.trigger, hoveredTab, tabs[tab.ordinal])!!
            WidgetNarration.tab(output, tr(button.tab.key).plain, "", null, button.tab.ordinal, tabs.size, null, focusedTab != null, PlatformInfo.OS == OSTypes.MAC)
        }
        return listOf(bar) + super.narratables().filter { it.element !is TabButton }
    }

    override fun onNavigated(element: Element) {
        (element as? TabButton)?.let { selectTab(it.tab, true) }
    }

    override fun layout(width: Int, height: Int) {
        val bar = tabBar(width)
        for ((index, button) in tabs.withIndex()) {
            button.size = Vec2f(bar.second, TAB_HEIGHT)
            move(button, bar.first + index * bar.second, 0)
        }
        val grid = grid(width, height, tab)
        when (tab) {
            Tab.GAME -> {
                move(name, grid.first + (COLUMN - NAME_WIDTH) / 2, grid.second + ScreenSpec.FONT_HEIGHT + LABEL_GAP)
                for ((index, button) in listOf(gameMode, difficulty, allowCommands).withIndex()) move(button, grid.first, grid.second + PAIR + ROW_GAP + index * (ScreenSpec.BUTTON_HEIGHT + ROW_GAP))
            }
            Tab.WORLD -> {
                move(worldType, grid.first, grid.second)
                move(customize, grid.first + ScreenSpec.BUTTON_WIDTH + COLUMN_GAP, grid.second)
                move(seed, grid.first, grid.second + ScreenSpec.BUTTON_HEIGHT + ROW_GAP + ScreenSpec.FONT_HEIGHT + LABEL_GAP)
                val switches = switchTop(grid.second)
                move(structures, grid.first + WORLD_WIDTH - SWITCH, switches)
                move(bonusChest, grid.first + WORLD_WIDTH - SWITCH, switches + ScreenSpec.BUTTON_HEIGHT + SWITCH_GAP)
            }
            Tab.MORE -> for ((index, button) in listOf(gameRules, experiments, dataPacks).withIndex()) move(button, grid.first, grid.second + index * (ScreenSpec.BUTTON_HEIGHT + ROW_GAP))
        }
        val footer = ScreenSpec.HeaderFooter(width, height, TAB_HEIGHT)
        val x = footer.centerX(2 * ScreenSpec.BUTTON_WIDTH + BUTTON_GAP)
        move(createButton, x, footer.footerButtonY)
        move(cancelButton, x + ScreenSpec.BUTTON_WIDTH + BUTTON_GAP, footer.footerButtonY)
    }

    /** Statement 8. */
    override fun drawBackground(canvas: HudCanvas) {
        if (context.session == null && (context.environmentOrNull?.profiles?.gui?.menuBackgroundBlur ?: 0) < 1) ScreenBackground.panorama(canvas)
        ScreenBackground.tile(canvas, ScreenSprites.TAB_HEADER_BACKGROUND, 0, 0, width, TAB_HEIGHT, HEADER_TILE)
        ScreenBackground.tile(canvas, ScreenSprites.MENU_BACKGROUND, 0, TAB_HEIGHT, width, height - TAB_HEIGHT, ScreenSpec.MENU_TILE)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val bar = tabBar(width)
        ScreenBackground.tile(canvas, ScreenSprites.HEADER_SEPARATOR, 0, TAB_HEIGHT - 2, bar.first, 2, ScreenSpec.MENU_TILE)
        val right = bar.first + Tab.entries.size * bar.second
        ScreenBackground.tile(canvas, ScreenSprites.HEADER_SEPARATOR, right, TAB_HEIGHT - 2, width - right, 2, ScreenSpec.MENU_TILE)
        ScreenBackground.tile(canvas, ScreenSprites.FOOTER_SEPARATOR, 0, height - FOOTER_SEPARATOR, width, 2, ScreenSpec.MENU_TILE)
        val grid = grid(width, height, tab)
        when (tab) {
            Tab.GAME -> canvas.text(tr("selectWorld.enterName"), grid.first + (COLUMN - NAME_WIDTH) / 2, grid.second)
            Tab.WORLD -> {
                canvas.text(tr("selectWorld.enterSeed"), grid.first, grid.second + ScreenSpec.BUTTON_HEIGHT + ROW_GAP)
                val switches = switchTop(grid.second)
                canvas.text(tr("selectWorld.mapFeatures"), grid.first, switches + SWITCH_LABEL)
                canvas.text(tr("selectWorld.bonusItems"), grid.first, switches + ScreenSpec.BUTTON_HEIGHT + SWITCH_GAP + SWITCH_LABEL)
            }
            Tab.MORE -> Unit
        }
    }

    /** Statement 10: the name box takes focus at the first layout, in mouse and keyboard mode. */
    override fun onOpen() {
        val first = !built
        built = true
        super.onOpen()
        if (!first) return
        focus(name, editing = true)
        if (packFolder != null) load()
    }

    /** A menu tab button (ui/widgets statement 82). */
    inner class TabButton(val tab: Tab) : Element(guiRenderer) {
        private var hovered = false
        private var focused = false
        override val canFocus get() = true

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            val width = size.x.toInt()
            val selected = tab == this@CreateWorldScreen.tab
            val highlighted = hovered || (focused && guiRenderer.widgetInput.inputType.isKeyboard)
            canvas.sprite(ScreenSprites[guiRenderer, "widget/tab" + (if (selected) "_selected" else "") + (if (highlighted) "_highlighted" else "")], 0.0f, 0.0f, width.toFloat(), TAB_HEIGHT.toFloat())
            if (selected) ScreenBackground.tile(canvas, ScreenSprites.MENU_BACKGROUND, 2, 2, width - 4, TAB_HEIGHT - 2, ScreenSpec.MENU_TILE)
            val textWidth = canvas.label(tr(tab.key), 1, width - 1, if (selected) 0 else 3, TAB_HEIGHT, centre = width / 2)
            if (selected) {
                val underline = minOf(textWidth, width - 4)
                val left = (width - underline) / 2
                canvas.fill(left, TAB_HEIGHT - 2, left + underline, TAB_HEIGHT - 1, HudCanvas.WHITE)
            }
        }

        override fun forceSilentApply() {
            cacheUpToDate = false
        }

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            if (button == MouseButtons.LEFT && action == MouseActions.PRESS) selectTab(tab, true)
            return true
        }

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
            hovered = true
            guiRenderer.requestCursor(this, CursorShapes.HAND)
            cacheUpToDate = false
            return true
        }

        override fun onMouseLeave(): Boolean {
            hovered = false
            guiRenderer.releaseCursor(this)
            cacheUpToDate = false
            return true
        }

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
        }
    }

    companion object {
        const val TAB_HEIGHT = 24
        const val FOOTER = 33
        const val FOOTER_SEPARATOR = 35
        const val HEADER_TILE = 16
        const val COLUMN = 210
        const val NAME_WIDTH = 208
        const val SEED_WIDTH = 308
        const val WORLD_WIDTH = 310
        const val COLUMN_GAP = 10
        const val ROW_GAP = 8
        const val LABEL_GAP = 4
        const val SWITCH = 44
        const val SWITCH_GAP = 4
        const val SWITCH_LABEL = 6
        const val BUTTON_GAP = 8
        const val EDIT_LENGTH = 32
        const val PAIR = ScreenSpec.FONT_HEIGHT + LABEL_GAP + ScreenSpec.BUTTON_HEIGHT

        /** Statement 7 and Formulas: grid heights Game 117, World 117, More 76. */
        fun gridSize(tab: Tab) = when (tab) {
            Tab.GAME -> Pair(COLUMN, PAIR + 3 * (ROW_GAP + ScreenSpec.BUTTON_HEIGHT))
            Tab.WORLD -> Pair(WORLD_WIDTH, ScreenSpec.BUTTON_HEIGHT + ROW_GAP + PAIR + ROW_GAP + 2 * (SWITCH_GAP + ScreenSpec.BUTTON_HEIGHT))
            Tab.MORE -> Pair(COLUMN, 3 * ScreenSpec.BUTTON_HEIGHT + 2 * ROW_GAP)
        }

        fun grid(width: Int, height: Int, tab: Tab): Pair<Int, Int> {
            val (gridWidth, gridHeight) = gridSize(tab)
            return Pair((0.5f * (width - gridWidth)).toInt(), TAB_HEIGHT + (0.16666667f * (height - TAB_HEIGHT - FOOTER - gridHeight)).toInt())
        }

        /** The first switch row of the World tab (statement 18: a first row 0 high, then row gap 4). */
        fun switchTop(gridY: Int) = gridY + ScreenSpec.BUTTON_HEIGHT + ROW_GAP + PAIR + ROW_GAP + SWITCH_GAP

        /** Statement 82 of ui/widgets: the first tab's x and the tab width. */
        fun tabBar(width: Int): Pair<Int, Int> {
            val tabs = minOf(400, width) - 28
            return Pair(ScreenSpec.ceilEven(((width - tabs) / 2).toFloat()), ScreenSpec.ceilEven((tabs / Tab.entries.size).toFloat()))
        }
    }
}
