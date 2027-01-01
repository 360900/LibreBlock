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

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.pack.FormatRange
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackDetector
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackType
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.gamerule.GameRules
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.GameRulesScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.CreateWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.ExperimentalConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.ExperimentalDetailsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.ExperimentsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.FlatPresetsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.RowList
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.FlatWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SingleBiomeScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldMessageScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.ScrollingLabel
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.gui.rendering.textures.TextureTestUtil
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.singleplayer.SingleplayerProfileManager
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldRecreation
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.creation.CreationFiles
import org.libreblock.singleplayer.creation.CreationPacks
import org.libreblock.singleplayer.creation.FlatSettings
import org.libreblock.singleplayer.creation.WorldCreation
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The test vectors of spec ui/world-create on a 427 by 240 GUI. */
@Test(groups = ["rendering"], singleThreaded = true)
class CreateWorldScreenTest {
    private lateinit var context: RenderContext
    private lateinit var gui: GUIRenderer
    private lateinit var store: WorldStore
    private lateinit var temporary: Path

    private fun run(test: () -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val previousPath = ProfileOptions.path
        val previousSaving = ProfileOptions.saving
        val config = Files.createTempDirectory("libreblock-world-create-config")
        val data = Files.createTempDirectory("libreblock-world-create").toRealPath()
        temporary = Files.createTempDirectory("libreblock-world-create-packs")
        ProfileOptions.path = config
        ProfileOptions.saving = false
        store = WorldStore(data, SingleplayerProfileManager()).also { it.load() }
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            context = client.context
            gui = client.context.renderer[GUIRenderer]!!
            awaitFrames(2)
            assertEquals(gui.scaledSize, Vec2f(427, 240))
            test()
        } finally {
            client.stop()
            ProfileOptions.path = previousPath
            ProfileOptions.saving = previousSaving
            config.toFile().deleteRecursively()
            data.toFile().deleteRecursively()
            temporary.toFile().deleteRecursively()
        }
    }

    private fun <T : Screen> open(screen: T): T {
        fire { gui.gui.push(screen) }
        awaitFrames(2)
        return screen
    }

    private fun top() = (gui.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout

    private fun pos(screen: SpecScreen, element: org.libreblock.gui.rendering.gui.elements.Element) = screen.position(element)

    private fun packs() = CreationPacks(temporary, PackDetector(SymlinkAllowList(null)))

    fun `create screen frame and game tab`() = run {
        val screen = open(CreateWorldScreen(gui, store))
        assertEquals(screen.tabs.map { pos(screen, it) }, listOf(Vec2f(28, 0), Vec2f(152, 0), Vec2f(276, 0)))
        assertEquals(screen.tabs[0].size, Vec2f(124, 24))
        assertEquals(CreateWorldScreen.grid(427, 240, CreateWorldScreen.Tab.GAME), Pair(108, 35))
        assertEquals(pos(screen, screen.createButton), Vec2f(59, 214))
        assertEquals(pos(screen, screen.cancelButton), Vec2f(217, 214))
        assertEquals(pos(screen, screen.name), Vec2f(109, 48))
        fire { screen.tabs[1].onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY) }
        awaitFrames(2)
        assertEquals(context.window.cursorShape, CursorShapes.HAND)
        fire { screen.tabs[1].onMouseLeave() }
        awaitFrames(2)
        assertEquals(context.window.cursorShape, CursorShapes.ARROW)
        assertEquals(screen.name.size, Vec2f(208, 20))
        assertEquals(pos(screen, screen.gameMode), Vec2f(108, 76))
        assertEquals(pos(screen, screen.difficulty), Vec2f(108, 104))
        assertEquals(pos(screen, screen.allowCommands), Vec2f(108, 132))
        assertEquals(screen.allowCommands.size, Vec2f(210, 20))
        assertTrue(screen.focusedElement === screen.name)
        assertEquals(screen.allowCommands.textElement.chatComponent.message, screen.trText("options.generic_value", screen.trText("selectWorld.allowCommands"), screen.trText("options.off")))
        assertNull(pos(screen, screen.seed))
    }

    /** Tab labels are scrolling labels centred by the clamp rule in x + 1 to x + w − 1 */
    fun `tab labels are scrolling labels`() = run {
        val screen = open(CreateWorldScreen(gui, store))
        for (tab in screen.tabs) {
            var chars = emptyList<RecordingGuiConsumer.Char>()
            fire { chars = RecordingGuiConsumer().also { tab.forceRender(Vec2f.EMPTY, it, null) }.chars }
            val width = tab.size.x.toInt()
            assertEquals(chars.minOf { it.start.x }, ScrollingLabel.textLeft(1, width - 1, width / 2, HudCanvas.width(gui, ScreenText.tr(context, tab.tab.key)), 0L).toFloat())
        }
    }

    private fun CreateWorldScreen.trText(key: String, vararg data: Any?) = org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText.tr(context, key, *data).message

    fun `a failing folder proposal falls back gracefully`() = run {
        Files.writeString(store.saves, "file")
        val screen = open(CreateWorldScreen(gui, store))
        assertEquals(screen.proposal, screen.trText("selectWorld.newWorld"))
        fire { screen.name.value = "a/b:c" }
        assertEquals(screen.proposal, "a_b_c")
    }

    fun `debug worlds create without the experimental warning`() = run {
        var created: SingleplayerWorld? = null
        val screen = open(CreateWorldScreen(gui, store, null, { created = it }) {})
        fire { screen.state.selectWorldType(WorldCreation.DEBUG); screen.refresh(); screen.create() }
        awaitFrames(2)
        assertFalse(top() is ConfirmScreen)
        await { created != null }
        assertEquals("Spectator", created!!.gameMode)
    }

    fun `a world folder copied in since the proposal is left alone`() = run {
        var created: SingleplayerWorld? = null
        val screen = open(CreateWorldScreen(gui, store, null, { created = it }) {})
        val name = screen.proposal
        val copied = Files.createDirectories(store.saves.resolve(name))
        fire { screen.create() }
        await { created != null }
        assertEquals(created!!.directoryName, "$name (1)")
        assertEquals(copied.toFile().list()!!.toList(), emptyList<String>())
    }

    fun `a world whose folder can not be made is not written into the one that is there`() = run {
        Files.createDirectories(store.saves)
        var created: SingleplayerWorld? = null
        var left = false
        val screen = open(CreateWorldScreen(gui, store, null, { created = it }) { left = true })
        val copied = Files.createDirectories(store.saves.resolve(screen.proposal))
        store.saves.toFile().setWritable(false)
        try {
            fire { screen.create() }
            await { left || created != null }
        } finally {
            store.saves.toFile().setWritable(true)
        }
        assertNull(created)
        assertEquals(copied.toFile().list()!!.toList(), emptyList<String>())
        assertEquals(store.worlds, emptyList<SingleplayerWorld>())
        await { gui.toasts?.let { it.shown + it.waiting } == 1 }
    }

    fun `a disk space failure before starting shows both settled sentences instead of the copy error`() = run {
        val screen = open(CreateWorldScreen(gui, store))
        val show = CreateWorldScreen::class.java.getDeclaredMethod("creationFailure", Exception::class.java).apply { isAccessible = true }
        fire { show.invoke(screen, FileSystemException("datapacks/pack", null, org.libreblock.singleplayer.DiskSpaceFailure.reasons.first())) }
        val expectedTitle = "The world's server ran out of disk space."
        val expectedHint = "Free some space before retrying."
        await {
            gui.toasts?.showing?.filterIsInstance<org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement.SystemToast>()
                ?.any { it.title.message == expectedTitle && it.message?.message == expectedHint } == true
        }
        assertEquals(store.worlds, emptyList<SingleplayerWorld>())
    }

    fun `world and more tabs`() = run {
        val screen = open(CreateWorldScreen(gui, store))
        fire { screen.selectTab(CreateWorldScreen.Tab.WORLD, false) }
        assertNull(pos(screen, screen.name))
        assertEquals(pos(screen, screen.worldType), Vec2f(58, 35))
        assertEquals(pos(screen, screen.customize), Vec2f(218, 35))
        assertEquals(pos(screen, screen.seed), Vec2f(58, 76))
        assertEquals(screen.seed.size, Vec2f(308, 20))
        assertEquals(pos(screen, screen.structures), Vec2f(324, 108))
        assertEquals(pos(screen, screen.bonusChest), Vec2f(324, 132))
        assertTrue(screen.customize.disabled)
        fire { screen.selectTab(CreateWorldScreen.Tab.MORE, false) }
        assertEquals(listOf(screen.gameRules, screen.experiments, screen.dataPacks).map { pos(screen, it) }, listOf(Vec2f(108, 41), Vec2f(108, 69), Vec2f(108, 97)))
    }

    fun `debug mode and hardcore refresh the widgets`() = run {
        val screen = open(CreateWorldScreen(gui, store))
        fire { screen.state.difficulty = "peaceful"; screen.state.mode = WorldCreation.Mode.HARDCORE; screen.refresh() }
        assertTrue(screen.difficulty.disabled)
        assertTrue(screen.allowCommands.disabled)
        assertTrue(screen.bonusChest.disabled)
        fire { screen.state.mode = WorldCreation.Mode.CREATIVE; screen.refresh() }
        assertFalse(screen.difficulty.disabled)
        assertEquals(screen.difficulty.textElement.chatComponent.message, screen.trText("options.generic_value", screen.trText("options.difficulty"), screen.trText("options.difficulty.peaceful")))
        fire { screen.state.selectWorldType(WorldCreation.DEBUG); screen.refresh() }
        assertTrue(screen.gameMode.disabled)
        assertEquals(screen.gameMode.textElement.chatComponent.message, screen.trText("options.generic_value", screen.trText("selectWorld.gameMode"), screen.trText("selectWorld.gameMode.spectator")))
        assertTrue(screen.allowCommands.disabled)
        assertTrue(screen.structures.disabled)
        assertTrue(screen.customize.disabled)
        assertFalse(screen.difficulty.disabled)
        fire { screen.state.difficulty = "hard"; screen.refresh() }
        assertEquals(screen.difficulty.textElement.chatComponent.message, screen.trText("options.generic_value", screen.trText("options.difficulty"), screen.trText("options.difficulty.hard")))
    }

    fun `enter and space on an edit box focused by arrow navigation`() = run {
        var created: SingleplayerWorld? = null
        val screen = open(CreateWorldScreen(gui, store, null, { created = it }) {})
        fire { screen.selectTab(CreateWorldScreen.Tab.WORLD, false) }
        fire { gui.widgetInput.setType(InputType.KEYBOARD_ARROW); screen.focus(screen.seed) }
        assertFalse(screen.seed.capturesTextInput)
        fire { screen.onKey(KeyCodes.KEY_SPACE, KeyChangeTypes.PRESS) }
        assertTrue(screen.seed.capturesTextInput)
        assertEquals(screen.seed.value, "")
        fire { screen.focus(screen.structures); screen.focus(screen.seed) }
        fire { screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
        assertTrue(screen.seed.capturesTextInput)
        awaitFrames(2)
        assertNull(created)
        fire { screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
        await { created != null }
        assertEquals(created!!.name, screen.trText("selectWorld.newWorld"))
        assertEquals(created!!.directory, screen.trText("selectWorld.newWorld"))
        assertTrue(Files.isDirectory(store.saveFolder(created!!)))
        assertEquals(store.worlds.single().id, created!!.id)
    }

    fun `experiments layout and selection`() = run {
        var result: List<String>? = null
        val screen = open(ExperimentsScreen(gui, packs(), listOf("vanilla")) { result = it })
        var lines = 0
        var place = Pair(0, 0)
        fire { lines = screen.infoLines().size; place = screen.place(427, 240) }
        assertEquals(place, Pair(minOf(63, 240 - 33 - (9 * lines + 15 + 126)), 48))
        assertEquals(screen.switches.map { pos(screen, it) }, listOf(Vec2f(313, 85), Vec2f(313, 127), Vec2f(313, 169)))
        assertEquals(pos(screen, screen.doneButton), Vec2f(59, 214))
        assertEquals(pos(screen, screen.cancel), Vec2f(217, 214))
        fire { screen.switches[0].onSubmit(); screen.switches[2].onSubmit() }
        fire { screen.doneButton.onSubmit() }
        assertEquals(result, listOf("vanilla", "trade_rebalance", "minecart_improvements"))
    }

    fun `creation game rules`() = run {
        var result: Map<GameRules.Rule, Any>? = null
        val rules = GameRules.enabled(setOf(minecraft("vanilla"))).associateWith { it.default }
        val screen = open(GameRulesScreen(gui, GameRulesScreen.Creation(rules) { result = it }))
        assertEquals(pos(screen, screen.search), Vec2f(113, 17))
        assertEquals(screen.rows.size, 65)
        val header = screen.rows[0].element
        assertEquals(pos(screen, header), Vec2f(213 - header.size.x.toInt() / 2, 42))
        assertEquals(pos(screen, screen.rows[1].element), Vec2f(276, 64))
        assertTrue(screen.focusedElement === screen.search)
        val speed = screen.rows.first { it is GameRulesScreen.Row.Rule && it.rule.id == "random_tick_speed" }.element as TextBoxElement
        fire { speed.value = "-1" }
        assertTrue(screen.done.disabled)
        fire { screen.search.value = "max_" }
        assertEquals(screen.rows.map { (it as? GameRulesScreen.Row.Rule)?.rule?.id }, listOf(null, "max_block_modifications", "max_command_forks", "max_command_sequence_length", null, "max_entity_cramming", null, "max_snow_accumulation_height"))
        fire { screen.search.value = "" }
        assertTrue(screen.done.disabled)
        fire { screen.onEscape() }
        assertNull(result)

        val other = open(GameRulesScreen(gui, GameRulesScreen.Creation(rules) { result = it }))
        fire { (other.rows.first { it is GameRulesScreen.Row.Rule && it.rule.id == "keep_inventory" }.element as org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement).onSubmit() }
        fire { other.done.onSubmit() }
        assertEquals(result!![GameRules[minecraft("keep_inventory")]!!], true)
    }

    fun `superflat customization`() = run {
        val creation = open(CreateWorldScreen(gui, store))
        fire { creation.state.selectWorldType(WorldCreation.FLAT); creation.refresh() }
        val screen = open(FlatWorldScreen(gui, creation.state.flatSettings()) { creation.state.overworld = WorldCreation.Overworld.Flat(it) })
        assertEquals(pos(screen, screen.list), Vec2f(0, 33))
        assertEquals(screen.list.size, Vec2f(427, 143))
        assertEquals(screen.list.top(0) + 33, 35)
        assertEquals(screen.list.top(1) + 33, 48)
        assertEquals(screen.list.top(2) + 33, 72)
        assertEquals(screen.list.top(3) + 33, 96)
        assertEquals(screen.list.rowLeft, 103)
        assertEquals(listOf(screen.removeLayer, screen.presets, screen.doneButton, screen.cancel).map { pos(screen, it) }, listOf(Vec2f(59, 186), Vec2f(217, 186), Vec2f(59, 210), Vec2f(217, 210)))
        assertTrue(screen.removeLayer.disabled)

        fire { screen.list.onMouseAction(Vec2f(150, 74 - 33), MouseButtons.LEFT, MouseActions.PRESS, 1) }
        assertEquals(screen.list.selected, 2)
        assertFalse(screen.removeLayer.disabled)
        fire { screen.list.onMouseAction(Vec2f(150, 37 - 33), MouseButtons.LEFT, MouseActions.PRESS, 1) }
        assertEquals(screen.list.selected, 0)
        assertTrue(screen.removeLayer.disabled)
        fire { screen.list.onMouseAction(Vec2f(150, 74 - 33), MouseButtons.RIGHT, MouseActions.PRESS, 1) }
        assertEquals(screen.list.selected, 0)

        fire { screen.list.select(2); screen.removeLayer() }
        assertEquals(screen.list.selected, 2)
        fire { screen.cancel.onSubmit() }
        assertEquals(creation.state.flatSettings().layers.map { it.block.path }, listOf("bedrock", "grass_block"))
        fire { creation.state.selectWorldType(WorldCreation.LARGE_BIOMES); creation.state.selectWorldType(WorldCreation.FLAT) }
        assertEquals(creation.state.flatSettings().layers.map { it.block.path }, listOf("bedrock", "grass_block"))
    }

    fun `superflat presets`() = run {
        val flat = open(FlatWorldScreen(gui, org.libreblock.singleplayer.creation.FlatSettings.default()) {})
        val screen = open(FlatPresetsScreen(gui, flat))
        assertEquals(pos(screen, screen.box), Vec2f(50, 40))
        assertEquals(screen.box.size, Vec2f(327, 20))
        assertEquals(pos(screen, screen.list), Vec2f(0, 80))
        assertEquals(screen.list.size, Vec2f(427, 123))
        assertEquals(screen.list.top(0) + 80, 82)
        assertEquals(pos(screen, screen.use), Vec2f(58, 212))
        assertEquals(pos(screen, screen.cancel), Vec2f(218, 212))
        assertEquals(screen.box.value, "minecraft:bedrock,2*minecraft:dirt,minecraft:grass_block;minecraft:plains")
        val default = screen.box.value
        fire { screen.focus(screen.list); screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS); screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS) }
        assertEquals(screen.list.selected, 1)
        assertEquals(screen.box.value, default)
        fire { screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
        assertEquals(screen.box.value, screen.presets[1].settings.write())
        fire { screen.list.onMouseAction(Vec2f(150, screen.list.top(3) + 2), MouseButtons.LEFT, MouseActions.PRESS, 1) }
        assertEquals(screen.box.value, "minecraft:bedrock,59*minecraft:stone,3*minecraft:dirt,minecraft:grass_block;minecraft:plains")
        fire { screen.box.value = "minecraft:stone" }
        fire { screen.use() }
        assertTrue(top() === flat)
        assertEquals(flat.settings.write(), "minecraft:stone;minecraft:plains")
        assertTrue(flat.settings.lakes)
    }

    /** Entering a list with no selection picks its first row, or its last moving up; past the ends and on Left or Right the list drops its selection and its focus, also when nothing else takes the focus */
    fun `row lists pick a row on focus and drop it past the ends`() = run {
        val flat = open(FlatWorldScreen(gui, org.libreblock.singleplayer.creation.FlatSettings.default()) {})
        val screen = open(FlatPresetsScreen(gui, flat))
        fire { gui.widgetInput.setType(InputType.KEYBOARD_TAB); screen.focus(screen.box); screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        assertTrue(screen.focusedElement === screen.list)
        assertEquals(screen.list.selected, 0)
        fire { screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS) }
        assertNull(screen.list.selected)
        assertFalse(screen.focusedElement === screen.list)
        fire { screen.focus(screen.use); screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS) }
        assertEquals(screen.list.selected, screen.presets.size - 1)
        assertTrue(screen.focusedElement === screen.list)
        fire { screen.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS) }
        assertNull(screen.list.selected)
        assertNull(screen.focusedElement)
    }

    /** An empty row list never takes focus */
    fun `an empty row list takes no focus`() = run {
        var count = 0
        val list = RowList(gui, 100, { count }, { 20 }, { _, _, _, _, _ -> })
        assertFalse(list.canFocus)
        count = 1
        assertTrue(list.canFocus)
    }

    /** Tabbing back into a row list scrolls its kept selection into view */
    fun `tabbing back to a row list reveals its selection`() = run {
        val flat = open(FlatWorldScreen(gui, org.libreblock.singleplayer.creation.FlatSettings.default()) {})
        val screen = open(FlatPresetsScreen(gui, flat))
        val list = screen.list
        fire { gui.widgetInput.setType(InputType.KEYBOARD_TAB); screen.focus(screen.box); screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        assertEquals(list.selected, 0)
        fire { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        assertFalse(screen.focusedElement === list)
        fire { list.scroll = Int.MAX_VALUE }
        assertTrue(list.top(0) < 0)
        fire { screen.focus(screen.box); screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        assertTrue(screen.focusedElement === list)
        assertEquals(list.selected, 0)
        assertEquals(list.top(0), 2)
    }

    /** The row on the last visible line of [list], scrolled so its content is cut off at the bottom: Pair(index, y in the list) */
    private fun cutOffRow(list: RowList): Pair<Int, Int> {
        val y = list.size.y.toInt() - 1
        val row = list.top(1) - list.top(0)
        for (scroll in 0 until row) {
            fire { list.scroll = scroll }
            val index = list.rowAt(list.rowLeft + 1, y) ?: continue
            if (list.top(index) + row - 2 > list.size.y) return Pair(index, y)
        }
        throw AssertionError("no cut off row")
    }

    /** A right click on a row keeps the focus and the selection; a left click inside the list focuses it, selects the row and scrolls its cut off content to 2 px above the list bottom */
    fun `only a left click focuses, selects and reveals a row`() = run {
        val flat = open(FlatWorldScreen(gui, org.libreblock.singleplayer.creation.FlatSettings.default()) {})
        val screen = open(FlatPresetsScreen(gui, flat))
        val list = screen.list
        val row = list.top(1) - list.top(0)
        fire { gui.widgetInput.setType(InputType.MOUSE); screen.focus(screen.box); list.select(0) }
        val (index, y) = cutOffRow(list)
        val top = list.top(index)
        val origin = pos(screen, list)!!
        val point = origin + Vec2f(list.rowLeft + 1, y)
        fire { screen.onMouseAction(point, MouseButtons.RIGHT, MouseActions.PRESS, 1); screen.onMouseAction(point, MouseButtons.RIGHT, MouseActions.RELEASE, 1) }
        assertTrue(screen.focusedElement === screen.box)
        assertEquals(list.selected, 0)
        assertEquals(list.top(index), top)
        fire { screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.PRESS, 1); screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.RELEASE, 1) }
        assertTrue(screen.focusedElement === list)
        assertEquals(list.selected, index)
        assertEquals(list.top(index) + row, list.size.y.toInt() - 2)
    }

    fun `single biome`() = run {
        var chosen: org.libreblock.data.registries.identified.ResourceLocation? = null
        val screen = open(SingleBiomeScreen(gui, minecraft("desert")) { chosen = it })
        assertEquals(pos(screen, screen.search), Vec2f(113, 19))
        assertEquals(pos(screen, screen.list), Vec2f(0, 40))
        assertEquals(screen.list.size, Vec2f(427, 167))
        assertEquals(screen.list.top(1) + screen.list.scroll + 40, 57)
        assertEquals(pos(screen, screen.doneButton), Vec2f(59, 214))
        assertEquals(screen.remembered, minecraft("desert"))
        fire { screen.search.value = "zzzz" }
        assertTrue(screen.shown.isEmpty())
        assertFalse(screen.doneButton.disabled)
        fire { screen.doneButton.onSubmit() }
        assertEquals(chosen, minecraft("desert"))
    }

    fun `the biome list opens with the current biome in view`() = run {
        val biomes = (10 until 60).map { ResourceLocation("lb", "biome_$it") }
        for ((index, scroll) in listOf(0 to 0, 9 to 0, 10 to 2, 40 to 452, 49 to 587)) {
            val screen = open(SingleBiomeScreen(gui, biomes[index], biomes) {})
            assertEquals(screen.list.selected, index)
            assertEquals(screen.list.scroll, scroll, "index $index")
            fire { screen.list.scroll = 0; screen.forceSilentApply() }
            assertEquals(screen.list.scroll, 0)
            fire { screen.list.size = Vec2f(427, 100) }
            assertEquals(screen.list.scroll, maxOf(0, 15 * (index + 1) + 4 - 100))
        }
        val screen = open(SingleBiomeScreen(gui, biomes[40], biomes) {})
        fire { screen.search.value = "lb" }
        assertNull(screen.list.selected)
        val scroll = screen.list.scroll
        fire { screen.list.size = Vec2f(427, 100) }
        assertEquals(screen.list.scroll, scroll)
    }

    fun `experimental confirmation and details`() = run {
        var answer: Boolean? = null
        val screen = open(ExperimentalConfirmScreen(gui, listOf("vanilla", "trade_rebalance"), packs()) { answer = it })
        assertEquals(screen.experimental.map { it.id }, listOf("trade_rebalance"))
        var top = 0
        var lines = 0
        fire { top = screen.top(240); lines = screen.messageLines() }
        assertEquals(top, (240 - (109 + 9 * lines)) / 2)
        assertEquals(pos(screen, screen.details), Vec2f(163, top + 49 + 9 * lines))
        assertEquals(pos(screen, screen.proceed), Vec2f(58, top + 89 + 9 * lines))
        assertEquals(pos(screen, screen.back), Vec2f(218, top + 89 + 9 * lines))
        fire { screen.details.onSubmit() }
        val details = top() as ExperimentalDetailsScreen
        assertEquals(pos(details, details.list), Vec2f(0, 33))
        assertEquals(details.list.size, Vec2f(427, 174))
        assertEquals(details.list.rowLeft, 53)
        assertEquals(pos(details, details.back), Vec2f(138, 214))
        fire { details.back.onSubmit() }
        assertTrue(top() === screen)
        fire { screen.onEscape() }
        assertEquals(answer, false)
    }

    fun `untouched create`() = run {
        var created: SingleplayerWorld? = null
        val screen = open(CreateWorldScreen(gui, store, null, { created = it }) {})
        fire { screen.create() }
        await { created != null }
        val world = created!!
        assertEquals(world.name, screen.trText("selectWorld.newWorld"))
        assertEquals(world.gameMode, "Survival")
        assertEquals(world.difficulty, "Normal")
        assertFalse(world.allowCommands)
        assertEquals(world.seed, screen.state.seed.toString())
        assertNotNull(world.creation)
        assertEquals(world.creation!!.levelType, "minecraft:normal")
    }

    fun `a recreated world with an unstable folder pack warns without opening the pack screens`() = run {
        val pack = Files.createDirectories(temporary.resolve("biomes/data/test/worldgen/biome"))
        Files.writeString(pack.resolve("odd.json"), biomeJson())
        Files.writeString(temporary.resolve("biomes/pack.mcmeta"), """{"pack": {"description": "test", "min_format": 129, "max_format": 129}}""")
        var created: SingleplayerWorld? = null
        val recreation = WorldRecreation("Old", false, "normal", "survival", "1", temporary, listOf("minecraft:vanilla"), enabledPacks = listOf("vanilla", "file/biomes"))
        val screen = open(CreateWorldScreen(gui, store, recreation, { created = it }) {})
        fire {
            screen.create()
            assertTrue(top() is WorldMessageScreen)
        }
        await { top() is ConfirmScreen }
        fire { (top() as ConfirmScreen).noButton.onSubmit() }
        assertTrue(top() === screen)
        assertNull(created)
    }

    fun `a preset with an inline dimension type warns`() = run {
        val pack = Files.createDirectories(temporary.resolve("inline/data/minecraft/worldgen/world_preset"))
        Files.writeString(pack.resolve("normal.json"), """{"dimensions": {"minecraft:overworld": {"type": {"has_skylight": true, "has_ceiling": false, "min_y": -64, "height": 384}, "generator": {"type": "minecraft:noise"}}}}""")
        Files.writeString(temporary.resolve("inline/pack.mcmeta"), """{"pack": {"description": "test", "min_format": 129, "max_format": 129}}""")
        var created: SingleplayerWorld? = null
        val recreation = WorldRecreation("Old", false, "normal", "survival", "1", temporary, listOf("minecraft:vanilla"), enabledPacks = listOf("vanilla", "file/inline"))
        val screen = open(CreateWorldScreen(gui, store, recreation, { created = it }) {})
        fire { screen.create() }
        await { top() is ConfirmScreen }
        assertNull(created)
    }

    fun `a recreated world with non-vanilla-like dimensions warns`() = run {
        var created: SingleplayerWorld? = null
        val dimensions = linkedMapOf(
            "minecraft:overworld" to mapOf("type" to "minecraft:overworld", "generator" to mapOf("type" to "minecraft:noise", "settings" to "minecraft:overworld", "biome_source" to mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:overworld"))),
            "minecraft:the_nether" to mapOf("type" to "minecraft:the_nether", "generator" to mapOf("type" to "minecraft:noise", "settings" to "minecraft:nether", "biome_source" to mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:nether"))),
        )
        val recreation = WorldRecreation("Old", false, "normal", "survival", "1", null, listOf("minecraft:vanilla"), generator = mapOf("type" to "custom:generator"), dimensions = dimensions)
        val screen = open(CreateWorldScreen(gui, store, recreation, { created = it }) {})
        fire { screen.create() }
        await { top() is ConfirmScreen }
        assertNull(created)
    }

    fun `recreating a single-biome world does not warn`() = run {
        val pack = temporary.resolve(CreationFiles.BIOME_PACK)
        Files.createDirectories(pack.resolve("data/minecraft/worldgen/world_preset"))
        val format = PackType.DATA.game.major
        Files.writeString(pack.resolve("pack.mcmeta"), Jackson.MAPPER.writeValueAsString(mapOf("pack" to mapOf("description" to "single biome world", "min_format" to format, "max_format" to format))))
        Files.writeString(pack.resolve("data/minecraft/worldgen/world_preset/single_biome_surface.json"), Jackson.MAPPER.writeValueAsString(mapOf("dimensions" to CreationFiles.singleBiome(minecraft("desert")))))
        var created: SingleplayerWorld? = null
        val dimensions = linkedMapOf(
            WorldCreation.OVERWORLD to mapOf("type" to "minecraft:overworld", "generator" to mapOf("type" to "minecraft:noise", "settings" to "minecraft:overworld", "biome_source" to mapOf("type" to "minecraft:fixed", "biome" to "minecraft:desert"))),
            WorldCreation.NETHER to mapOf("type" to "minecraft:the_nether", "generator" to mapOf("type" to "minecraft:noise", "settings" to "minecraft:nether", "biome_source" to mapOf("type" to "minecraft:multi_noise", "preset" to "minecraft:nether"))),
            WorldCreation.END to mapOf("type" to "minecraft:the_end", "generator" to mapOf("type" to "minecraft:noise", "settings" to "minecraft:end", "biome_source" to mapOf("type" to "minecraft:the_end"))),
        )
        val recreation = WorldRecreation(
            "Old", false, "normal", "survival", "1", temporary, listOf("minecraft:vanilla"),
            generator = mapOf("type" to "minecraft:noise", "settings" to "minecraft:overworld", "biome_source" to mapOf("type" to "minecraft:fixed", "biome" to "minecraft:desert")),
            enabledPacks = listOf("vanilla", "file/libreblock_single_biome"), dimensions = dimensions,
        )
        val screen = open(CreateWorldScreen(gui, store, recreation, { created = it }) {})
        fire { screen.create() }
        awaitFrames(2)
        assertFalse(top() is ConfirmScreen)
        await { created != null }
    }

    fun `a tooltip follows the value under a resting pointer`() = run {
        val screen = open(CreateWorldScreen(gui, store))
        fun tips() = gui.popper.shown.filter { !it.dead }
        fire {
            screen.selectTab(CreateWorldScreen.Tab.WORLD, false)
            gui.widgetInput.setType(InputType.MOUSE)
            gui.onMouseMove(Vec2f(120, 80))
            gui.onMouseMove(Vec2f(200, 90))
            repeat(2) { screen.worldType.onSubmit() }
        }
        assertEquals(tips().size, 0)
        fire { screen.worldType.onSubmit() }
        assertEquals(screen.state.worldType, WorldCreation.AMPLIFIED)
        assertEquals(tips().map { it.position }, listOf(Vec2f(100, 45)))
        assertEquals(tips().single().widget!!.let { Pair(it.x, it.y) }, Pair(58, 35))
        fire { screen.worldType.onSubmit() }
        assertEquals(tips().size, 0)
    }

    fun `switching the tab hides the tooltip of a removed widget`() = run {
        val screen = open(CreateWorldScreen(gui, store))
        fun tips() = gui.popper.shown.filter { !it.dead }
        fire {
            gui.widgetInput.setType(InputType.MOUSE)
            gui.onMouseMove(Vec2f(240, 10))
            gui.onMouseMove(Vec2f(240, 170))
        }
        assertEquals(tips().size, 1)
        fire { screen.selectTab(CreateWorldScreen.Tab.MORE, true) }
        assertEquals(tips().size, 0)
    }

    private fun itemCells(screen: Screen): Set<Pair<Int, Int>> {
        val cells = HashSet<Pair<Int, Int>>()
        val recorder = object : GuiVertexConsumer by RecordingGuiConsumer() {
            override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
                val left = positions.filterIndexed { index, _ -> index % 2 == 0 }.min()
                val top = positions.filterIndexed { index, _ -> index % 2 == 1 }.min()
                cells += Pair(left.toInt(), top.toInt())
            }
        }
        fire { screen.forceRender(Vec2f.EMPTY, recorder, null) }
        return cells
    }

    fun `superflat layers and presets show their items`() = run {
        val settings = FlatSettings.parse("minecraft:air,minecraft:redstone_wire,minecraft:stone", FlatSettings.default())
        val flat = open(FlatWorldScreen(gui, settings) {})
        awaitFrames(3)
        val shown = flat.list.cache.data.size
        fire { flat.list.cacheUpToDate = false }
        awaitFrames(3)
        assertEquals(flat.list.cache.data.size, shown)
        val cells = itemCells(flat)
        assertTrue(cells.any { (x, y) -> x in 107..122 && y in 52..67 }, cells.toString())
        assertTrue(cells.any { (x, y) -> x in 107..122 && y in 76..91 }, cells.toString())
        assertFalse(cells.any { (_, y) -> y >= 96 }, cells.toString())
        assertEquals(flat.itemName(minecraft("redstone_wire")).message, ScreenText.tr(context, "item.minecraft.redstone").message)
        assertEquals(flat.itemName(minecraft("water")).message, ScreenText.tr(context, "item.minecraft.water_bucket").message)
        val presets = itemCells(open(FlatPresetsScreen(gui, flat)))
        assertTrue(presets.any { (x, y) -> x in 107..122 && y in 86..101 }, presets.toString())
    }

    private fun itemAssets() = MemoryAssetsManager().apply {
        fun image(color: Int) = TextureTestUtil.png(16, 16, color)
        for ((name, color) in mapOf("stone" to 0xFF808080.toInt(), "dirt" to 0xFF604020.toInt())) {
            push(minecraft("items/$name.json"), """{"model": {"type": "minecraft:model", "model": "minecraft:item/$name"}}""")
            push(minecraft("models/item/$name.json"), """{"parent": "builtin/generated", "textures": {"layer0": "minecraft:item/$name"}}""")
            push(minecraft("textures/item/$name.png"), image(color))
        }
        push(minecraft("items/chest.json"), """{"model": {"type": "minecraft:special", "base": "minecraft:item/chest", "model": {"type": "minecraft:chest", "texture": "minecraft:normal"}}}""")
        push(minecraft("models/item/chest.json"), """{"textures": {"particle": "minecraft:item/stone"}}""")
        push(minecraft("textures/entity/chest/normal.png"), TextureTestUtil.png(64, 64, 0xFF704010.toInt()))
    }

    fun `reopened flat screens share their item models and textures`() = run {
        fire { context.environment.assets += itemAssets() }
        val static = context.textures.static
        fun flat(layers: String) = open(FlatWorldScreen(gui, FlatSettings.parse(layers, FlatSettings.default())) {}).also { awaitFrames(3) }
        fun textures() = static.uploaded().map { it.toString() }.sorted()
        val before = textures()

        val first = flat("minecraft:stone,minecraft:chest")
        assertEquals(gui.menuItems.loads, 1)
        val stoneAndChest = textures()
        assertEquals(stoneAndChest.size, before.size + 2, (stoneAndChest - before.toSet()).toString())
        val cells = itemCells(first)
        assertFalse(cells.isEmpty())

        val second = flat("minecraft:stone,minecraft:chest")
        assertEquals(gui.menuItems.loads, 1)
        assertEquals(itemCells(second), cells)

        val third = flat("minecraft:stone,minecraft:chest,minecraft:dirt")
        assertEquals(gui.menuItems.loads, 2)
        val all = textures()
        assertEquals(all.size, stoneAndChest.size + 1, (all - stoneAndChest.toSet()).toString())
        assertEquals(itemCells(flat("minecraft:stone,minecraft:chest")), cells)

        val presets = open(FlatPresetsScreen(gui, third))
        awaitFrames(3)
        val loads = gui.menuItems.loads
        val opened = textures()
        repeat(3) {
            flat("minecraft:stone,minecraft:chest,minecraft:dirt")
            open(FlatPresetsScreen(gui, third))
            awaitFrames(3)
        }
        assertEquals(gui.menuItems.loads, loads)
        assertEquals(textures(), opened)

        fire { ScreenText.invalidate() }
        assertEquals(itemCells(flat("minecraft:stone,minecraft:chest")), cells)
        assertEquals(gui.menuItems.loads, loads + 1)
        assertEquals(textures(), opened)
    }

    fun `item icons load again once a session freed their textures`() = run {
        fire { context.environment.assets += itemAssets() }
        val static = context.textures.static
        fun flat() = open(FlatWorldScreen(gui, FlatSettings.parse("minecraft:stone,minecraft:chest", FlatSettings.default())) {}).also { awaitFrames(3) }
        fun stones() = static.uploaded().count { "item/stone" in it.toString() }
        val cells = itemCells(flat())
        assertEquals(stones(), 1)
        fire { static.unloadSession() }
        assertEquals(stones(), 0)
        assertEquals(itemCells(flat()), cells)
        assertEquals(gui.menuItems.loads, 2)
        assertEquals(stones(), 1)
    }

    fun `presets with blocks of disabled features are hidden`() = run {
        val flat = open(FlatWorldScreen(gui, FlatSettings.default(), features = setOf(minecraft("trade_rebalance"))) {})
        val screen = open(FlatPresetsScreen(gui, flat))
        assertEquals(screen.presets.size, 0)
        fire { screen.box.value = "minecraft:stone"; screen.use() }
        assertEquals(flat.settings.write(), FlatSettings.default().write())
    }

    fun `a recreated flat world uses the presets of its packs and drops missing ones`() = run {
        dataPack("flat", "worldgen/flat_level_generator_preset/odd.json" to """{"display": "minecraft:stone", "settings": {"layers": [{"block": "minecraft:stone", "height": 2}], "biome": "test:odd"}}""", "worldgen/biome/odd.json" to biomeJson())
        Files.writeString(Files.createDirectories(temporary.resolve("flat/data/minecraft/tags/worldgen/flat_level_generator_preset")).resolve("visible.json"), """{"values": ["test:odd"]}""")
        val generator = mapOf("type" to "minecraft:flat", "settings" to mapOf("layers" to listOf(mapOf("block" to "minecraft:stone", "height" to 1)), "biome" to "test:odd"))
        val recreation = WorldRecreation("Old", false, "normal", "survival", "1", temporary, listOf("minecraft:vanilla"), generator = generator, enabledPacks = listOf("vanilla", "file/gone", "file/flat"))
        val screen = open(CreateWorldScreen(gui, store, recreation) {})
        await {
            var count = 0
            fire {
                screen.customize.onSubmit()
                count = (top() as FlatWorldScreen).also { it.cancel.onSubmit() }.flatPresets.size
            }
            count == FlatSettings.PRESETS.size + 1
        }
        fire { screen.experiments.onSubmit() }
        fire { (top() as ExperimentsScreen).doneButton.onSubmit() }
        await { screen.state.configuration.enabled == listOf("vanilla", "file/flat") }
        await { top() === screen }
        fire { screen.apply(listOf("vanilla"), false) {} }
        await { top() is ConfirmScreen }
        assertEquals(screen.state.configuration.enabled, listOf("vanilla", "file/flat"))
    }

    fun `the wheel cycles the world tab switches`() = run {
        val screen = open(CreateWorldScreen(gui, store))
        fire { screen.structures.onScroll(Vec2f.EMPTY, Vec2f(0, -1)); screen.bonusChest.onScroll(Vec2f.EMPTY, Vec2f(0, 1)) }
        assertFalse(screen.state.effectiveStructures)
        assertTrue(screen.state.effectiveBonusChest)
        assertEquals(screen.structures.textElement.chatComponent.message, screen.trText("options.off"))
    }

    fun `the layer list keeps its scroll in range`() = run {
        val settings = FlatSettings.parse(List(10) { "minecraft:stone" }.joinToString(","), FlatSettings.default())
        val screen = open(FlatWorldScreen(gui, settings) {})
        fire { screen.list.scroll = Int.MAX_VALUE }
        assertEquals(screen.list.scroll, 13 + 10 * 24 + 4 - 143)
        fire { context.window.size = Vec2i(854, 700) }
        awaitFrames(2)
        assertEquals(screen.list.size, Vec2f(427, 253))
        assertEquals(screen.list.scroll, 13 + 10 * 24 + 4 - 253)
        fire { screen.list.select(10); screen.removeLayer() }
        assertEquals(screen.list.scroll, 0)
    }

    fun `the preset list starts over on a resize`() = run {
        val screen = open(FlatPresetsScreen(gui, open(FlatWorldScreen(gui, FlatSettings.default()) {})))
        fire { screen.box.value = "minecraft:stone"; screen.focus(screen.list); screen.list.select(8, true) }
        assertTrue(screen.list.scroll > 0)
        fire { context.window.size = Vec2i(854, 482) }
        awaitFrames(2)
        assertEquals(screen.list.scroll, 0)
        assertNull(screen.list.selected)
        assertNull(screen.focusedElement)
        assertEquals(screen.box.value, "minecraft:stone")
    }

    fun `a long experiment description ends in an ellipsis`() = run {
        val packs = packs()
        val screen = open(ExperimentsScreen(gui, packs, listOf("vanilla")) {})
        val feature = packs.featurePacks.first()
        val long = Pack("long", "long", feature.source, false, feature.position, false, null, PackMetadata("word ".repeat(100), FormatRange(PackType.DATA.game, PackType.DATA.game), type = PackType.DATA), feature.opener)
        var lines = emptyList<String>()
        fire { lines = screen.description(long).map { it.message } }
        assertEquals(lines.size, 2)
        assertTrue(lines[1].endsWith("..."), lines[1])
    }

    private fun biomeJson() = """{"has_precipitation": true, "temperature": 0.8, "downfall": 0.4, "effects": {"water_color": 4159204}}"""

    private fun worldPresetJson() = """{"dimensions": {"minecraft:overworld": {"type": "minecraft:overworld", "generator": {"type": "minecraft:noise"}}}}"""

    private fun dataPack(name: String, vararg files: Pair<String, String>) {
        val pack = Files.createDirectories(temporary.resolve(name))
        val format = PackType.DATA.game.let { listOf(it.major, it.minor) }
        Files.writeString(pack.resolve("pack.mcmeta"), Jackson.MAPPER.writeValueAsString(mapOf("pack" to mapOf("description" to "test", "min_format" to format, "max_format" to format))))
        for ((file, content) in files) {
            val path = pack.resolve("data/test").resolve(file)
            Files.createDirectories(path.parent)
            Files.writeString(path, content)
        }
    }

    fun `a pack change rebuilds the world types`() = run {
        dataPack("types", "worldgen/world_preset/odd.json" to worldPresetJson())
        val tag = Files.createDirectories(temporary.resolve("types/data/minecraft/tags/worldgen/world_preset")).resolve("normal.json")
        Files.writeString(tag, """{"values": ["test:odd"]}""")
        val recreation = WorldRecreation("Old", false, "normal", "survival", "1", temporary, listOf("minecraft:vanilla"), generator = mapOf("type" to "minecraft:noise"))
        val screen = open(CreateWorldScreen(gui, store, recreation) {})
        fire { screen.experiments.onSubmit() }
        fire { (top() as ExperimentsScreen).cancel.onSubmit() }
        fire { screen.apply(listOf("vanilla", "file/types"), false) {} }
        await { screen.state.types.normal == WorldCreation.DEFAULT_TYPES + ResourceLocation("test", "odd") }
        fire { assertTrue(top() === screen) }
        fire { repeat(5) { screen.worldType.onSubmit() } }
        assertEquals(screen.state.worldType, ResourceLocation("test", "odd"))
        fire { screen.apply(listOf("vanilla"), false) {} }
        await { screen.state.types == WorldCreation.Types.DEFAULT }
        fire { assertTrue(top() === screen) }
        assertEquals(screen.state.worldType, WorldCreation.NORMAL)
        assertEquals(screen.worldType.textElement.chatComponent.message, screen.trText("options.generic_value", screen.trText("selectWorld.mapType"), screen.trText("generator.minecraft.normal")))
    }

    fun `a recreated world offers the world types and biomes of its packs`() = run {
        val odd = ResourceLocation("test", "odd")
        dataPack("types", "worldgen/world_preset/odd.json" to worldPresetJson(), "worldgen/biome/odd.json" to biomeJson())
        val tag = Files.createDirectories(temporary.resolve("types/data/minecraft/tags/worldgen/world_preset")).resolve("normal.json")
        Files.writeString(tag, """{"values": ["test:odd"]}""")
        val recreation = WorldRecreation("Old", false, "normal", "survival", "1", temporary, listOf("minecraft:vanilla"), generator = mapOf("type" to "minecraft:noise"), enabledPacks = listOf("vanilla", "file/types"))
        val screen = open(CreateWorldScreen(gui, store, recreation) {})
        await { screen.state.types.normal == WorldCreation.DEFAULT_TYPES + odd }
        fire { repeat(4) { screen.worldType.onSubmit() } }
        assertEquals(screen.state.worldType, WorldCreation.SINGLE_BIOME)
        fire { screen.customize.onSubmit() }
        assertTrue((top() as SingleBiomeScreen).entries.any { it.biome == odd })
    }

    fun `a validation ending after the screen closed does nothing`() = run {
        dataPack("bad", "worldgen/biome/odd.json" to "{")
        val recreation = WorldRecreation("Old", false, "normal", "survival", "1", temporary, listOf("minecraft:vanilla"))
        for (enabled in listOf(listOf("vanilla", "file/bad"), listOf("vanilla", "trade_rebalance"))) {
            val screen = open(CreateWorldScreen(gui, store, recreation) {})
            fire { screen.experiments.onSubmit() }
            fire { (top() as ExperimentsScreen).cancel.onSubmit() }
            val other = CreateWorldScreen(gui, store, recreation) {}
            var reopened = false
            fire {
                screen.apply(enabled, false) { reopened = true }
                assertTrue(top() is WorldMessageScreen)
                gui.gui.clear()
                gui.gui.push(other)
            }
            // the same validation started later on the open screen shows its result
            fire { other.apply(listOf("vanilla", "file/bad"), false) {} }
            await { top() is ConfirmScreen }
            awaitFrames(10)
            fire { (top() as ConfirmScreen).yesButton.onSubmit() }
            assertEquals(gui.gui.screens.size, 1)
            assertTrue(top() === other)
            assertFalse(reopened)
            assertEquals(screen.state.configuration.enabled, listOf("vanilla"))
        }
    }

    fun `a pack change is validated and a failure offers back and reset`() = run {
        dataPack("bad", "worldgen/biome/odd.json" to "{")
        val recreation = WorldRecreation("Old", false, "normal", "survival", "1", temporary, listOf("minecraft:vanilla"))
        val screen = open(CreateWorldScreen(gui, store, recreation) {})
        fire { screen.experiments.onSubmit() }
        fire { (top() as ExperimentsScreen).cancel.onSubmit() }
        var reopened: List<String>? = null
        fire { screen.apply(listOf("vanilla", "trade_rebalance"), false) { reopened = it } }
        await { screen.state.configuration.enabled == listOf("vanilla", "trade_rebalance") }
        await { top() === screen }
        for ((back, enabled) in listOf(true to listOf("vanilla", "trade_rebalance"), false to listOf("vanilla"))) {
            fire { screen.apply(listOf("vanilla", "file/bad"), false) { reopened = it } }
            await { top() is ConfirmScreen }
            val confirm = top() as ConfirmScreen
            assertEquals(confirm.title.message, screen.trText("dataPack.validation.failed"))
            fire { (if (back) confirm.yesButton else confirm.noButton).onSubmit() }
            assertEquals(reopened, enabled)
            assertEquals(screen.state.configuration.enabled, listOf("vanilla", "trade_rebalance"))
        }
        assertTrue(top() === screen)
    }

    fun `name and seed labels are white`() = run {
        val screen = open(CreateWorldScreen(gui, store))
        val tints = HashSet<RGBAColor>()
        var row = 0
        val recorder = object : GuiVertexConsumer {
            override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
            override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit
            override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
            override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
                if (start.y >= row && start.y < row + 8) tints += tint
            }
        }
        for ((tab, top) in listOf(CreateWorldScreen.Tab.GAME to 35, CreateWorldScreen.Tab.WORLD to 63)) {
            fire { row = top; screen.selectTab(tab, false); screen.forceRender(Vec2f.EMPTY, recorder, null) }
        }
        assertTrue(RGBAColor(0xFF, 0xFF, 0xFF) in tints)
        assertFalse(RGBAColor(0xA0, 0xA0, 0xA0) in tints)
    }

    private fun fire(action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private fun await(condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (!condition()) {
            if (timeout.hasPassedNow()) throw AssertionError("Timed out")
            Thread.sleep(10)
        }
    }

    private fun awaitFrames(frames: Int) {
        val start = context.renderStats.totalFrames
        await { context.renderStats.totalFrames >= start + frames }
    }

    fun `world creation lists and game rules narrate their entries`() = run {
        fun narrate(trigger: NarrationTriggers = NarrationTriggers.SYSTEM, block: (NarrationOutput) -> Unit): String {
            val collector = NarrationCollector()
            collector.update(trigger, { key, data -> ScreenText.tr(context, key, *data).message }, block)
            return collector.collect(true)
        }
        val flat = open(FlatWorldScreen(gui, org.libreblock.singleplayer.creation.FlatSettings.default()) {})
        flat.list.select(0)
        val header = narrate { flat.list.narrate(it, false) }
        assertTrue(header.contains(ScreenText.tr(context, "createWorld.customize.flat.tile").message))
        flat.list.select(1)
        assertTrue(narrate { flat.list.narrate(it, false) }.contains(ScreenText.tr(context, "createWorld.customize.flat.height").message))
        val air = open(FlatWorldScreen(gui, org.libreblock.singleplayer.creation.FlatSettings(mutableListOf(org.libreblock.singleplayer.creation.FlatLayer(minecraft("air"), 1)))) {})
        air.list.select(1)
        val airText = narrate { air.list.narrate(it, false) }
        assertTrue(airText.startsWith(". "))
        assertTrue(airText.contains(ScreenText.tr(context, "narrator.position.list", 2, 2).message))
        val presets = open(FlatPresetsScreen(gui, flat))
        presets.list.select(0)
        assertTrue(narrate { presets.list.narrate(it, false) }.contains(ScreenText.tr(context, org.libreblock.singleplayer.creation.FlatSettings.PRESETS.first().key).message))
        val biome = open(SingleBiomeScreen(gui, minecraft("desert")) {})
        biome.list.select(0)
        assertTrue(narrate { biome.list.narrate(it, false) }.contains(biome.shown[0].name.message))
        val emptyBiome = open(SingleBiomeScreen(gui, minecraft("plains"), emptyList()) {})
        assertFalse(emptyBiome.list.canFocus)
        assertTrue(emptyBiome.narratables().any { it.element === emptyBiome.list })
        val rules = GameRules.enabled(setOf(minecraft("vanilla"))).associateWith { it.default }
        val game = open(GameRulesScreen(gui, GameRulesScreen.Creation(rules) {}))
        val boolRow = game.rows.first { it is GameRulesScreen.Row.Rule && it.rule.default is Boolean }
        val boolRule = (boolRow as GameRulesScreen.Row.Rule).rule
        val bool = boolRow.element as org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
        val boolText = narrate { bool.narrate(it, false) }
        assertTrue(boolText.contains("\n"))
        assertTrue(boolText.contains(ScreenText.tr(context, "editGamerule.default", GameRules.format(boolRule.default)).message))
        val intRow = game.rows.first { it is GameRulesScreen.Row.Rule && it.rule.default is Int } as GameRulesScreen.Row.Rule
        val intBox = intRow.element as TextBoxElement
        assertTrue(narrate { intBox.narrate(it, false) }.contains("\n" + ScreenText.tr(context, "editGamerule.default", GameRules.format(intRow.rule.default)).message))
    }

    fun `the screen and the name box have narrated names`() = run {
        val screen = open(CreateWorldScreen(gui, store))
        assertEquals(screen.narrationTitle, screen.trText("selectWorld.create"))
        val collector = NarrationCollector()
        collector.update(NarrationTriggers.KEYBOARD, { key, data -> screen.trText(key, *data) }) { screen.name.narrate(it, true) }
        val text = collector.collect(true)
        assertTrue(screen.trText("selectWorld.enterName") in text, text)
        assertTrue(screen.name.value in text, text)
    }
}
