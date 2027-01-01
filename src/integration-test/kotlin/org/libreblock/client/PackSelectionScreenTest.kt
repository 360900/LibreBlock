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
import org.libreblock.assets.pack.FormatRange
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackDetector
import org.libreblock.assets.pack.PackFormat
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackRepository
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.client.resourcepack.PackFolderWatcher
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.FileDropEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.PackAlertScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.PackSelectionScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.SymlinkWarningScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackList
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackScreenModel
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The pack selection screen driven through a client on a 427 by 240 GUI (spec ui/pack-selection). */
@Test(groups = ["rendering"], singleThreaded = true)
class PackSelectionScreenTest {
    private val reloads = AtomicInteger()
    private lateinit var folder: Path

    private fun pack(name: String, description: String = "A pack", format: String = """"min_format": 104, "max_format": 104""") {
        Files.createDirectories(folder / name)
        Files.writeString(folder / name / "pack.mcmeta", """{"pack": {"description": "$description", $format}}""")
    }

    /** A folder pack whose `pack.mcmeta` holds [description] as raw JSON. */
    private fun raw(name: String, description: String) {
        Files.createDirectories(folder / name)
        Files.writeString(folder / name / "pack.mcmeta", """{"pack": {"description": $description, "min_format": 104, "max_format": 104}}""")
    }

    private fun type(context: RenderContext, screen: PackSelectionScreen, text: String) {
        fire(context) {
            screen.focus(screen.search)
            screen.search.value = ""
            for (char in text) context.events.fire(CharInputEvent(context, char.code))
        }
        awaitFrames(context, 1)
    }

    private fun profile() = PackService::class.java.getDeclaredField("profile").apply { isAccessible = true }.get(PackService) as ResourcesProfile

    private fun reset() {
        PackService.refresh()
        PackService.repository.select(emptyList())
        profile().assets.incompatiblePacks.clear()
        profile().assets.selectedPacks.clear()
        profile().assets.selectedPacks += "vanilla"
        PackService.reloads.loaded(PackService.repository.selectedIds) // the client loads none here
    }

    private fun run(test: (RenderContext, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        val root = Files.createTempDirectory("libreblock-pack-screen").toRealPath()
        val previous = PackService.folder
        val listeners = PackService.reloadListeners.toList()
        folder = Files.createDirectories(root / "resourcepacks")
        PackService.folder = folder
        pack("Alpha", "Rough textures")
        pack("Beta")
        pack("Zold", format = """"pack_format": 46""")
        PackService.init(profiles.resources)
        reset()
        val client = Client(profiles)
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            PackService.reloadListeners.clear()
            PackService.reloadListeners += { reloads.incrementAndGet() }
            val guiRenderer = client.context.renderer[GUIRenderer]!!
            awaitFrames(client.context, 2)
            assertEquals(guiRenderer.scaledSize, Vec2f(427, 240))
            test(client.context, guiRenderer)
        } finally {
            client.stop()
            PackService.reloadListeners.clear()
            PackService.reloadListeners += listeners
            PackService.folder = previous
            reset()
            root.toFile().deleteRecursively()
        }
    }

    private fun open(context: RenderContext, gui: GUIRenderer): PackSelectionScreen {
        fire(context) { gui.gui.push(OptionsMenu(gui)) }
        awaitFrames(context, 2)
        val options = screen<OptionsMenu>(gui)!!
        click(context, gui, options.position(options.buttons[6])!! + Vec2f(5, 5))
        return screen<PackSelectionScreen>(gui)!!
    }

    private fun ids(list: PackList) = list.rows.drop(1).map { it.pack!!.id }

    fun `opening, layout and focus traversal`() = run { context, gui ->
        val screen = open(context, gui)
        assertEquals(gui.widgetInput.inputType, InputType.MOUSE)
        assertSame(screen.focusedElement, screen.search)
        assertTrue(screen.search.capturesTextInput)
        assertEquals(ids(screen.model.available), listOf("file/Alpha", "file/Beta", "file/Zold"))
        assertEquals(ids(screen.model.selected), listOf("vanilla"))
        assertEquals(screen.countdown.value, 0)

        assertEquals(screen.position(screen.available), Vec2f(-2, 49))
        assertEquals(screen.position(screen.selected), Vec2f(228, 49))
        assertEquals(screen.available.size, Vec2f(200, 158))
        assertEquals(screen.selected.size, Vec2f(200, 158))
        assertEquals(screen.position(screen.folder), Vec2f(59, 214))
        assertEquals(screen.position(screen.done), Vec2f(217, 214))
        assertEquals(screen.folder.size, Vec2f(150, 20))
        assertEquals(screen.done.size, Vec2f(150, 20))
        assertEquals(screen.search.size, Vec2f(200, 15))
        assertEquals(screen.position(screen.search)!!.y, 30.0f)
        assertEquals(screen.widgets, listOf(screen.search, screen.available, screen.selected, screen.folder, screen.done))
        assertFalse(screen.done.disabled)

        val long = TextComponent("A cheerful look with a rather long description that has to wrap over more than two lines to show the ellipsis rule")
        val lines = screen.available.lines(long, PackScreenSpec.TEXT_WIDTH_SCROLLING).map { it.message }
        assertEquals(lines.size, 2)
        assertTrue(lines[1].endsWith("..."))
        assertTrue(lines.all { HudCanvas.width(gui, TextComponent(it)) <= PackScreenSpec.TEXT_WIDTH_SCROLLING })
        assertEquals(screen.available.lines(TextComponent("Short"), PackScreenSpec.TEXT_WIDTH).map { it.message }, listOf("Short"))
        val name = screen.available.clamped(long, PackScreenSpec.TEXT_WIDTH)
        assertTrue(name.message.endsWith("...") && HudCanvas.width(gui, name) <= PackScreenSpec.TEXT_WIDTH)
        assertEquals(screen.available.clamped(TextComponent("Short"), PackScreenSpec.TEXT_WIDTH).message, "Short")

        key(context, KeyCodes.KEY_TAB)
        assertSame(screen.focusedElement, screen.available)
        assertSame(screen.model.available.focused, screen.model.available.rows[0])
        key(context, KeyCodes.KEY_TAB)
        assertSame(screen.focusedElement, screen.selected)
        assertSame(screen.model.selected.focused, screen.model.selected.rows[0])
        assertNull(screen.model.available.focused)
        assertSame(screen.model.available.selected, screen.model.available.rows[0])
        key(context, KeyCodes.KEY_TAB)
        assertSame(screen.focusedElement, screen.folder)
        key(context, KeyCodes.KEY_TAB)
        assertSame(screen.focusedElement, screen.done)
        key(context, KeyCodes.KEY_TAB)
        assertSame(screen.focusedElement, screen.search)
        shiftTab(context)
        assertSame(screen.focusedElement, screen.done)
        shiftTab(context)
        shiftTab(context)
        assertSame(screen.focusedElement, screen.selected)
        assertSame(screen.model.selected.focused, screen.model.selected.rows[0])
        fire(context) {
            screen.focus(screen.done)
            screen.model.selected.selected = null
        }
        shiftTab(context)
        shiftTab(context)
        assertSame(screen.model.selected.focused, screen.model.selected.rows[1])

        fire(context) {
            screen.focus(screen.search)
            screen.model.available.selected = null
        }
        key(context, KeyCodes.KEY_DOWN)
        assertSame(screen.focusedElement, screen.available)
        assertSame(screen.model.available.focused, screen.model.available.rows[0])
        key(context, KeyCodes.KEY_ENTER)
        key(context, KeyCodes.KEY_DOWN)
        assertSame(screen.model.available.focused, screen.model.available.rows[1])
        key(context, KeyCodes.KEY_UP)
        key(context, KeyCodes.KEY_UP)
        assertSame(screen.focusedElement, screen.search)
        assertNull(screen.model.available.selected)
    }

    fun `the keys select, unselect and move`() = run { context, gui ->
        val screen = open(context, gui)
        val model = screen.model
        key(context, KeyCodes.KEY_TAB)
        key(context, KeyCodes.KEY_DOWN)
        key(context, KeyCodes.KEY_ENTER)
        assertEquals(ids(model.selected), listOf("file/Alpha", "vanilla"))
        assertSame(screen.focusedElement, screen.selected)
        assertSame(model.selected.focused, model.selected.rows[1])
        assertEquals(model.outline(model.selected, model.selected.rows[1], null, false), PackScreenModel.WHITE)
        assertEquals(PackService.repository.selectedIds, listOf("vanilla", "file/Alpha"))

        shift(context, KeyCodes.KEY_DOWN)
        assertEquals(ids(model.selected), listOf("vanilla", "file/Alpha"))
        assertSame(model.selected.focused, model.selected.rows[2])
        shift(context, KeyCodes.KEY_DOWN)
        assertEquals(ids(model.selected), listOf("vanilla", "file/Alpha"))
        key(context, KeyCodes.KEY_UP)
        assertEquals(model.selected.focused?.pack?.id, "vanilla")
        key(context, KeyCodes.KEY_ENTER)
        key(context, KeyCodes.KEY_SPACE)
        assertEquals(ids(model.selected), listOf("vanilla", "file/Alpha"))
        assertSame(screen.focusedElement, screen.selected)
        key(context, KeyCodes.KEY_DOWN)
        key(context, KeyCodes.KEY_KP_ENTER)
        assertEquals(ids(model.available), listOf("file/Alpha", "file/Beta", "file/Zold"))
        assertSame(screen.focusedElement, screen.available)
        assertSame(model.available.focused, model.available.rows[1])
        assertEquals(PackService.repository.selectedIds, listOf("vanilla"))

        key(context, KeyCodes.KEY_RIGHT)
        assertSame(screen.focusedElement, screen.selected)
        assertSame(model.selected.focused, model.selected.rows[0])
        assertNull(model.available.selected)
        key(context, KeyCodes.KEY_ENTER)
        key(context, KeyCodes.KEY_DOWN)
        assertSame(model.selected.focused, model.selected.rows[1])
    }

    fun `mouse presses and the incompatible confirmation`() = run { context, gui ->
        val screen = open(context, gui)
        val model = screen.model
        val select = Vec2f(7, 71)
        fire(context) { context.events.fire(MouseMoveEvent(context, window(context, gui, select), Vec2f.EMPTY)) }
        awaitFrames(context, 1)
        assertTrue(model.showsControls(model.available, model.available.rows[1], model.hovered(model.available, 7, 71)))
        click(context, gui, select)
        assertEquals(ids(model.selected), listOf("file/Alpha", "vanilla"))
        assertSame(model.selected.selected, model.selected.rows[1])
        assertEquals(model.outline(model.selected, model.selected.rows[1], null, true), PackScreenModel.GREY)
        assertSame(screen.focusedElement, screen.available)
        assertNull(model.available.selected)
        assertNull(model.available.focused)
        assertEquals(ids(model.available), listOf("file/Beta", "file/Zold"))
        click(context, gui, select)
        assertEquals(ids(model.selected), listOf("file/Beta", "file/Alpha", "vanilla"))

        click(context, gui, select)
        val confirm = screen<ConfirmScreen>(gui)!!
        assertEquals(confirm.title.message, text(context, "pack.incompatible.confirm.title"))
        assertEquals(confirm.message.chatComponent.message, text(context, "pack.incompatible.confirm.old"))
        assertSame(model.available.focused, model.available.rows[1])
        click(context, gui, confirm.position(confirm.noButton)!! + Vec2f(5, 5))
        assertSame(screen<PackSelectionScreen>(gui), screen)
        assertEquals(ids(model.available), listOf("file/Zold"))
        assertSame(model.available.selected, model.available.rows[1])

        click(context, gui, select)
        val again = screen<ConfirmScreen>(gui)!!
        click(context, gui, again.position(again.yesButton)!! + Vec2f(5, 5))
        assertSame(screen<PackSelectionScreen>(gui), screen)
        assertEquals(ids(model.selected), listOf("file/Zold", "file/Beta", "file/Alpha", "vanilla"))
        assertSame(model.focus, model.selected)
        assertSame(model.selected.focused, model.selected.rows[1])
        assertSame(screen.focusedElement, screen.selected)

        click(context, gui, Vec2f(232 + 20, 66 + 20))
        assertEquals(ids(model.selected), listOf("file/Beta", "file/Zold", "file/Alpha", "vanilla"))
        assertSame(model.selected.focused, model.selected.rows[2])
        click(context, gui, Vec2f(232 + 5, 66 + 20))
        assertEquals(ids(model.available), listOf("file/Beta"))
        assertSame(model.available.selected, model.available.rows[1])
        assertSame(screen.focusedElement, screen.selected)
        assertNull(model.selected.focused)
        click(context, gui, Vec2f(232 + 50, 53))
        assertSame(model.selected.focused, model.selected.rows[0])
        fire(context) { screen.onScroll(Vec2f(300, 100), Vec2f(0.0f, -1.0f)) }
        assertEquals(model.selected.scroll, 0.0)
    }

    fun `leaving commits and a reopened screen is new`() = run { context, gui ->
        val first = open(context, gui)
        val options = screen<OptionsMenu>(gui) ?: gui.gui.screens.filterIsInstance<OptionsMenu>().single()
        fire(context) {
            for (char in "al") context.events.fire(CharInputEvent(context, char.code))
        }
        awaitFrames(context, 1)
        assertEquals(first.search.value, "al")
        assertEquals(ids(first.model.available), listOf("file/Alpha"))
        assertSame(first.focusedElement, first.search)
        fire(context) { context.window.size = Vec2i(1000, 600) }
        awaitFrames(context, 2)
        assertEquals(gui.scaledSize, Vec2f(500, 300))
        assertSame(screen<PackSelectionScreen>(gui), first)
        assertEquals(first.search.value, "al")
        assertEquals(first.position(first.available), Vec2f(35, 49))
        assertEquals(first.available.size, Vec2f(200, 218))
        assertEquals(first.position(first.done), Vec2f(254, 274))
        fire(context) { context.window.size = Vec2i(854, 480) }
        awaitFrames(context, 2)

        val before = reloads.get()
        click(context, gui, first.position(first.done)!! + Vec2f(5, 5))
        assertSame(screen<OptionsMenu>(gui), options)
        awaitPackThread()
        assertEquals(reloads.get(), before)
        assertEquals(profile().assets.selectedPacks, listOf("vanilla"))

        click(context, gui, options.position(options.buttons[6])!! + Vec2f(5, 5))
        val second = screen<PackSelectionScreen>(gui)!!
        assertNotSame(second, first)
        assertEquals(second.search.value, "")
        assertSame(second.focusedElement, second.search)
        assertEquals(second.model.available.scroll, 0.0)
        assertEquals(ids(second.model.available), listOf("file/Alpha", "file/Beta", "file/Zold"))

        fire(context) {
            second.model.select(second.model.columns.available.first { it.id == "file/Beta" })
            second.model.select(second.model.columns.available.first { it.id == "file/Alpha" })
            second.model.move(second.model.selected, second.model.columns.selected[0], false)
            second.focus(second.search)
        }
        assertEquals(ids(second.model.selected), listOf("file/Beta", "file/Alpha", "vanilla"))
        key(context, KeyCodes.KEY_ESCAPE)
        assertSame(screen<OptionsMenu>(gui), options)
        assertEquals(PackService.repository.selectedIds, listOf("vanilla", "file/Alpha", "file/Beta"))
        assertEquals(profile().assets.selectedPacks, listOf("vanilla", "file/Alpha", "file/Beta"))
        await { reloads.get() > before }
    }

    fun `leaving with the selection of fresh options saves it without a reload`() = run { context, gui ->
        profile().assets.selectedPacks.clear()
        val screen = open(context, gui)
        assertEquals(ids(screen.model.selected), listOf("vanilla"))
        val before = reloads.get()
        click(context, gui, screen.position(screen.done)!! + Vec2f(5, 5))
        awaitPackThread()
        assertEquals(reloads.get(), before)
        assertEquals(profile().assets.selectedPacks, listOf("vanilla"))
    }

    fun `a selection left at the drop alert is loaded by a later Done`() = run { context, gui ->
        val screen = open(context, gui)
        val dropped = Files.writeString(folder.parent / "notes.txt", "").toString()
        fire(context) {
            screen.model.select(screen.model.columns.available.first { it.id == "file/Alpha" })
            context.events.fire(FileDropEvent.of(context, listOf(dropped)))
        }
        awaitFrames(context, 1)
        val confirm = screen<ConfirmScreen>(gui)!!
        click(context, gui, confirm.position(confirm.yesButton)!! + Vec2f(5, 5))
        assertTrue(screen<PackAlertScreen>(gui) != null)
        val before = reloads.get()
        key(context, KeyCodes.KEY_ESCAPE)
        awaitFrames(context, 2)
        assertTrue(screen<Any>(gui) is TitleScreen)
        awaitPackThread()
        assertEquals(reloads.get(), before)

        val again = open(context, gui)
        assertEquals(ids(again.model.selected), listOf("file/Alpha", "vanilla"))
        click(context, gui, again.position(again.done)!! + Vec2f(5, 5))
        awaitPackThread()
        assertEquals(reloads.get(), before + 1)
        assertEquals(profile().assets.selectedPacks, listOf("vanilla", "file/Alpha"))

        await { gui.overlay == null } // it takes the clicks
        val last = open(context, gui)
        click(context, gui, last.position(last.done)!! + Vec2f(5, 5))
        awaitPackThread()
        assertEquals(reloads.get(), before + 1)
    }

    fun `Done after a loaded pack was deleted loads the others`() = run { context, gui ->
        PackService.repository.select(listOf("vanilla", "file/Alpha", "file/Beta"))
        profile().assets.selectedPacks += listOf("file/Alpha", "file/Beta")
        PackService.reloads.loaded(PackService.repository.selectedIds)
        val screen = open(context, gui)
        assertEquals(ids(screen.model.selected), listOf("file/Beta", "file/Alpha", "vanilla"))
        (folder / "Alpha").toFile().deleteRecursively()
        await { ids(screen.model.selected) == listOf("file/Beta", "vanilla") }
        val before = reloads.get()
        click(context, gui, screen.position(screen.done)!! + Vec2f(5, 5))
        awaitPackThread()
        assertEquals(reloads.get(), before + 1)
        assertEquals(profile().assets.selectedPacks, listOf("vanilla", "file/Beta"))
    }

    fun `dropped files`() = run { context, gui ->
        val screen = open(context, gui)
        val drops = Files.createDirectories(folder.parent / "d")
        Files.writeString(drops / "Gamma.zip", "")
        Files.writeString(drops / "notes.txt", "")
        val names = listOf((drops / "Gamma.zip").toString(), (drops / "notes.txt").toString())

        fire(context) { context.events.fire(FileDropEvent.of(context, names)) }
        awaitFrames(context, 1)
        val refused = screen<ConfirmScreen>(gui)!!
        assertEquals(refused.title.message, text(context, "pack.dropConfirm"))
        assertEquals(refused.message.chatComponent.message, "Gamma.zip, notes.txt")
        fire(context) { context.events.fire(FileDropEvent.of(context, names)) }
        awaitFrames(context, 1)
        assertSame(screen<ConfirmScreen>(gui), refused)
        key(context, KeyCodes.KEY_ESCAPE)
        assertSame(screen<PackSelectionScreen>(gui), screen)
        assertFalse((folder / "Gamma.zip").exists())

        fire(context) { context.events.fire(FileDropEvent.of(context, names)) }
        awaitFrames(context, 1)
        val confirm = screen<ConfirmScreen>(gui)!!
        click(context, gui, confirm.position(confirm.yesButton)!! + Vec2f(5, 5))
        assertTrue((folder / "Gamma.zip").exists())
        assertFalse((folder / "notes.txt").exists())
        val alert = screen<PackAlertScreen>(gui)!!
        assertEquals(alert.title.message, text(context, "pack.dropRejected.title"))
        assertTrue(alert.message.chatComponent.message.endsWith("notes.txt"))
        assertFalse(alert.message.chatComponent.message.contains("Gamma.zip"))
        assertEquals(alert.position(alert.back), Vec2f(138, 136))
        fire(context) { context.events.fire(FileDropEvent.of(context, names)) }
        awaitFrames(context, 1)
        assertSame(screen<PackAlertScreen>(gui), alert)
        click(context, gui, alert.position(alert.back)!! + Vec2f(5, 5))
        assertSame(screen<PackSelectionScreen>(gui), screen)

        val link = Files.createSymbolicLink(drops / "Link.zip", drops / "Gamma.zip")
        fire(context) { context.events.fire(FileDropEvent.of(context, listOf((drops / "notes.txt").toString(), link.toString()))) }
        awaitFrames(context, 1)
        val linked = screen<ConfirmScreen>(gui)!!
        click(context, gui, linked.position(linked.yesButton)!! + Vec2f(5, 5))
        val warning = screen<SymlinkWarningScreen>(gui)!!
        assertEquals(warning.buttons.map { warning.position(it)!!.x }.zipWithNext { a, b -> b - a }, listOf(125.0f, 125.0f))
        assertEquals(warning.buttons.map { it.size }.distinct(), listOf(Vec2f(120, 20)))
        click(context, gui, warning.position(warning.buttons[2])!! + Vec2f(5, 5))
        assertSame(screen<PackSelectionScreen>(gui), screen)

        fire(context) {
            screen.model.select(screen.model.columns.available.first { it.id == "file/Alpha" })
            context.events.fire(FileDropEvent.of(context, listOf((drops / "notes.txt").toString(), "bad\u0000name")))
        }
        awaitFrames(context, 1)
        val last = screen<ConfirmScreen>(gui)!!
        assertEquals(last.message.chatComponent.message, "notes.txt")
        click(context, gui, last.position(last.yesButton)!! + Vec2f(5, 5))
        assertTrue(screen<PackAlertScreen>(gui) != null)
        val before = reloads.get()
        key(context, KeyCodes.KEY_ESCAPE)
        awaitFrames(context, 2)
        assertTrue(screen<Any>(gui) is TitleScreen)
        assertEquals(gui.gui.screens.size, 1)
        assertEquals(PackService.repository.selectedIds, listOf("vanilla", "file/Alpha"))
        assertEquals(profile().assets.selectedPacks, listOf("vanilla"))
        awaitPackThread()
        assertEquals(reloads.get(), before)
    }

    fun `a folder change refreshes the lists after the countdown`() = run { context, gui ->
        val screen = open(context, gui)
        key(context, KeyCodes.KEY_TAB)
        key(context, KeyCodes.KEY_DOWN)
        assertEquals(screen.model.available.focused?.pack?.id, "file/Alpha")
        pack("Delta")
        await { "file/Delta" in ids(screen.model.available) }
        assertEquals(ids(screen.model.available), listOf("file/Alpha", "file/Beta", "file/Delta", "file/Zold"))
        assertNull(screen.model.available.selected)
        assertEquals(screen.model.available.focused?.pack?.id, "file/Alpha")
        assertFalse(screen.model.available.focused in screen.model.available.rows)
        await { screen.countdown.value == 0 }
    }

    fun `search matches the plain description with its legacy codes`() = run { context, gui ->
        val screen = open(context, gui)
        pack("Gamma", "§2Moss")
        await { "file/Gamma" in ids(screen.model.available) }
        fire(context) {
            screen.focus(screen.search)
            for (char in "2moss") context.events.fire(CharInputEvent(context, char.code))
        }
        awaitFrames(context, 1)
        assertEquals(ids(screen.model.available), listOf("file/Gamma"))
        await { screen.countdown.value == 0 }
    }

    fun `search reads descriptions as text components and skips malformed packs`() = run { context, gui ->
        val screen = open(context, gui)
        val key = "pack.source.builtin"
        raw("Amber", "\"[\\\"Amber\\\"]\"")
        raw("Cobalt", """{"translate": "$key"}""")
        raw("Delta", """[["Deep", "er"], [" Moss"]]""")
        raw("Echo", """{"color": "red"}""")
        raw("Foxtrot", "[]")
        await { "file/Delta" in ids(screen.model.available) }
        assertEquals(ids(screen.model.available), listOf("file/Alpha", "file/Amber", "file/Beta", "file/Cobalt", "file/Delta", "file/Zold"))
        val amber = screen.model.available.rows.first { it.pack?.id == "file/Amber" }.pack!!
        assertEquals(screen.description(amber).plain, "[\"Amber\"]")

        type(context, screen, "[")
        assertEquals(ids(screen.model.available), listOf("file/Amber"))
        type(context, screen, ScreenText.tr(context, key).plain.lowercase())
        assertEquals(ids(screen.model.available), listOf("file/Cobalt"))
        type(context, screen, "deeper moss")
        assertEquals(ids(screen.model.available), listOf("file/Delta"))
        type(context, screen, "rough")
        assertEquals(ids(screen.model.available), listOf("file/Alpha"))
        await { screen.countdown.value == 0 }
    }

    fun `the source decoration keeps the description styles and events`() = run { context, gui ->
        val screen = open(context, gui)
        val description = mapOf("text" to "Shiny", "color" to "red", "hoverEvent" to mapOf("action" to "show_text", "value" to "tip"), "extra" to listOf("plain"))
        val pack = Pack("shiny", "shiny", PackSource.BUILT_IN, false, PackPosition.TOP, false, null, PackMetadata(description, PackSources.VANILLA_METADATA.range)) { throw UnsupportedOperationException() }
        fun flat(component: ChatComponent): List<TextComponent> = when (component) {
            is BaseComponent -> component.parts.flatMap { flat(it) }
            is TextComponent -> listOf(component)
            else -> emptyList()
        }
        val parts = flat(screen.decorated(pack))
        val shiny = parts.single { it.message == "Shiny" }
        assertEquals(shiny.color, ChatColors.RED)
        assertTrue(shiny.hoverEvent is TextHoverEvent)
        assertEquals(parts.single { it.message == "plain" }.color, ChatColors.RED)
        assertEquals(parts.single { it.message == "built-in" }.color, ChatColors.GRAY)
        assertEquals(parts.single { it.message == " (" }.color, ChatColors.GRAY)
    }

    fun `the built-in high contrast description uses the selected language`() = run { context, gui ->
        val vanilla = PackSources.vanilla { throw UnsupportedOperationException() }
        val own = PackSources.builtIn(vanilla, listOf(PackSources.ownRoot()!!), PackDetector(SymlinkAllowList.NONE))
        val repository = PackRepository(listOf(own)).apply { refresh() }
        val contrast = repository[PackSources.HIGH_CONTRAST]!!
        val screen = open(context, gui)
        try {
            IntegratedLanguage.load("de_de")
            assertEquals(screen.description(contrast).message, "Schwarze Bedienelemente mit hellen Umrissen")
            // the game's file and resource packs may have a text for this name too
            val other = LanguageFile("de_de", Namespaces.MINECRAFT, mutableMapOf("resourcePack.high_contrast.description" to "Brand", "resourcePack.programmer_art.description" to "Brand"))
            ScreenText.applyClient(ScreenText.ClientLoad(gui.environment.assets, gui.environment.profiles.eros.general.language, other, null))
            assertEquals(screen.description(contrast).message, "Schwarze Bedienelemente mit hellen Umrissen")
        } finally {
            ScreenText.invalidate()
            IntegratedLanguage.load("en_us")
        }
    }

    fun `the pointing hand follows scrolling and refreshes`() = run { context, gui ->
        for (index in 1..7) pack("Pack $index")
        val screen = open(context, gui)
        assertEquals(screen.model.available.packs, 10)
        val point = Vec2f(7, 99)
        fire(context) { context.events.fire(MouseMoveEvent(context, window(context, gui, point), Vec2f.EMPTY)) }
        awaitFrames(context, 1)
        assertEquals(context.window.cursorShape, CursorShapes.ARROW)
        fire(context) { screen.onScroll(point, Vec2f(0.0f, -1.0f)) }
        awaitFrames(context, 2)
        assertEquals(screen.model.available.scroll, 18.0)
        assertEquals(context.window.cursorShape, CursorShapes.HAND)
        Files.list(folder).use { entries -> entries.toList() }.forEach { it.toFile().deleteRecursively() }
        fire(context) { screen.refresh() }
        awaitFrames(context, 2)
        assertEquals(screen.model.available.packs, 0)
        assertEquals(context.window.cursorShape, CursorShapes.ARROW)
    }

    fun `a relayout scrolls the selected row inside its margins`() = run { context, gui ->
        for (index in 1..7) pack("Pack $index")
        val screen = open(context, gui)
        val list = screen.model.available
        fire(context) {
            list.selected = list.rows[1]
            list.scrollTo(16.0)
        }
        assertEquals(list.top(1), 48)
        fire(context) { context.window.size = Vec2i(856, 480) }
        awaitFrames(context, 2)
        assertEquals(gui.scaledSize, Vec2f(428, 240))
        assertEquals(list.scroll, 13.0)
        assertEquals(list.top(1), 51)
    }

    fun `leaving makes the parent current before the watcher stops`() = run { context, gui ->
        val parent = WatcherProbe(gui)
        fire(context) { gui.gui.push(parent) }
        awaitFrames(context, 2)
        val screen = PackSelectionScreen(gui)
        parent.screen = screen
        fire(context) { gui.gui.push(screen) }
        awaitFrames(context, 2)
        assertTrue(watcher(screen).watching)
        click(context, gui, screen.position(screen.done)!! + Vec2f(5, 5))
        assertSame(screen<WatcherProbe>(gui), parent)
        assertEquals(parent.watching, true)
        assertFalse(watcher(screen).watching)
    }

    fun `a pack icon is uploaded at framebuffer size and rebuilt when the GUI scale changes`() = run { context, gui ->
        val size = Vec2i(5003, 47)
        val color = 0xFF37A666.toInt()
        val image = BufferedImage(size.x, size.y, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until size.x) for (y in 0 until size.y) image.setRGB(x, y, color)
        ImageIO.write(image, "png", (folder / "Alpha" / "pack.png").toFile())
        val array = context.textures.static as DummyStaticTextureArray
        fire(context) { array.limit = null }
        val screen = open(context, gui)
        fun icon(side: Int) = array.uploaded().firstOrNull { texture ->
            texture.size == Vec2i(side) && texture.data.collect().firstOrNull()?.getRGBA(0, 0)?.rgb == (color and 0xFFFFFF)
        }
        fun waitFor(side: Int) = await {
            var found = false
            fire(context) { found = icon(side) != null }
            found
        }
        waitFor(64)
        val first = icon(64)!!
        fire(context) {
            assertTrue(first.uploaded)
            assertEquals(array.slot(first)?.array?.resolution, 64)
            val mesh = GuiMeshCache(context, gui.halfSize)
            screen.available.forceRender(Vec2f(screen.model.available.left, PackScreenSpec.LIST_TOP), mesh, null)
            val vertices = mesh.data.toArray().asList().chunked(GuiMeshBuilder.GUIMeshStruct.floats).filter { it[4].toRawBits() == first.shaderId }
            assertEquals(vertices.size, 4)
            assertEquals(vertices.maxOf { it[2] }, 1.0f)
            assertEquals(vertices.maxOf { it[3] }, 1.0f)
            first.state = TextureStates.UNLOADED
            val pixels = GuiMeshCache(context, gui.halfSize)
            screen.available.forceRender(Vec2f(screen.model.available.left, PackScreenSpec.LIST_TOP), pixels, null)
            val tinted = pixels.data.toArray().asList().chunked(GuiMeshBuilder.GUIMeshStruct.floats).filter { it[5].toRawBits() == HudCanvas.argb(color).rgba }
            assertEquals(tinted.size, 64 * 4)
            context.window.size = Vec2i(1280, 720)
        }
        waitFor(96)
        val rescaled = icon(96)!!
        fire(context) {
            assertEquals(gui.guiScale, 3)
            assertFalse(first in array.uploaded())
            assertEquals(array.slot(rescaled)?.array?.resolution, 128)
            screen.leave()
        }
        awaitFrames(context, 2)
        fire(context) { assertFalse(rescaled in array.uploaded()) }
    }

    private class WatcherProbe(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
        var screen: PackSelectionScreen? = null
        var watching: Boolean? = null

        override fun layout(width: Int, height: Int) = Unit

        override fun onOpen() {
            super.onOpen()
            screen?.let { watching = watcher(it).watching }
        }
    }

    private fun window(context: RenderContext, gui: GUIRenderer, point: Vec2f): Vec2f {
        val size = Vec2f(context.window.size)
        return Vec2f((point.x + 0.25f) * size.x / gui.scaledSize.x, (point.y + 0.25f) * size.y / gui.scaledSize.y)
    }

    private fun click(context: RenderContext, gui: GUIRenderer, point: Vec2f) {
        fire(context) { context.events.fire(MouseMoveEvent(context, position = window(context, gui, point), delta = Vec2f.EMPTY)) }
        awaitFrames(context, 1)
        key(context, KeyCodes.MOUSE_BUTTON_LEFT)
        awaitFrames(context, 1)
    }

    private fun shift(context: RenderContext, code: KeyCodes) {
        fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)) }
        key(context, code)
        fire(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)) }
    }

    private fun shiftTab(context: RenderContext) = shift(context, KeyCodes.KEY_TAB)

    private fun key(context: RenderContext, code: KeyCodes) {
        fire(context) {
            context.events.fire(KeyInputEvent(context, code, KeyChangeTypes.PRESS))
            context.events.fire(KeyInputEvent(context, code, KeyChangeTypes.RELEASE))
        }
        awaitFrames(context, 1)
    }

    private fun fire(context: RenderContext, action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private inline fun <reified T> screen(guiRenderer: GUIRenderer): T? {
        return (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T
    }

    /** Waits until the pack thread ran everything queued before, such as a reload. */
    private fun awaitPackThread() {
        val done = CountDownLatch(1)
        PackService.run { done.countDown() }
        assertTrue(done.await(30, TimeUnit.SECONDS))
    }

    private fun await(condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (!condition()) {
            check(!timeout.hasPassedNow()) { "Timed out waiting" }
            Thread.sleep(20)
        }
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        await { context.renderStats.totalFrames >= start + frames }
    }

    private fun text(context: RenderContext, key: String) = ScreenText.tr(context, key).message

    private companion object {
        fun watcher(screen: PackSelectionScreen) = PackSelectionScreen::class.java.getDeclaredField("watcher").apply { isAccessible = true }.get(screen) as PackFolderWatcher
    }
}
