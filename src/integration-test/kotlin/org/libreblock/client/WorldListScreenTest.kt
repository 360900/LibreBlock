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
import de.bixilon.kutil.observer.DataObserver
import org.libreblock.LibreBlockSIT
import org.libreblock.client.quickplay.QuickPlayJoin
import org.libreblock.client.quickplay.QuickPlayLog
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.KeptFiles
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.OwnText
import org.libreblock.data.text.TextComponent
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.narrator.Narrator
import org.libreblock.gui.narrator.NarratorBackend
import org.libreblock.gui.narrator.ScreenNarrator
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.data.text.BaseComponent
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.BackupConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.CreateWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.DataPackFailureScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.EditWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.OptimizeScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.RecoveryScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SelectWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.ServerDownloadScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.StartingWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.UpgradeWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldAlertScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldErrorScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldFlows
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldMessageScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldWaitingScreen
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.CrashKind
import org.libreblock.singleplayer.DiskSpaceFailure
import org.libreblock.singleplayer.CrashReport
import org.libreblock.singleplayer.PortAllocator
import org.libreblock.singleplayer.RecordedProcess
import org.libreblock.singleplayer.SingleplayerCrashException
import org.libreblock.singleplayer.SingleplayerEndpoint
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerProfileManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.SingleplayerState
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.StaleProcesses
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldGenSettings
import org.libreblock.singleplayer.WorldLock
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.creation.CreationFiles
import org.libreblock.singleplayer.WorldSummary
import org.libreblock.singleplayer.process.FakeManagement
import org.libreblock.singleplayer.process.ManagedProcess
import org.libreblock.singleplayer.process.ProcessTestChild
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.process.WorldOptimize
import org.libreblock.singleplayer.process.WorldUpgrade
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeManifest
import org.libreblock.singleplayer.runtime.SingleplayerRuntime
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.terminal.cli.CLI
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.FileSystemException
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream
import kotlin.io.path.div
import kotlin.reflect.KClass
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

/** The Select World flows of spec ui/world-list on a 427 by 240 GUI. */
@Test(groups = ["rendering"], singleThreaded = true)
class WorldListScreenTest {
    /** Screens a quick play world opening ends on when it fails, so waits for a later step stop at once. */
    private val openFailures = arrayOf<KClass<*>>(DisconnectedScreen::class, WorldAlertScreen::class, RecoveryScreen::class, DataPackFailureScreen::class)

    private fun run(test: (RenderContext, GUIRenderer, WorldStore) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val previousPath = ProfileOptions.path
        val previousSaving = ProfileOptions.saving
        val config = Files.createTempDirectory("libreblock-world-list-config")
        val data = Files.createTempDirectory("libreblock-world-list").toRealPath()
        ProfileOptions.path = config
        ProfileOptions.saving = false
        val manager = SingleplayerProfileManager()
        val store = WorldStore(data, manager).also { it.load() }
        val client = Client(createProfiles())
        val other: OtherProfile? = OtherProfileManager.selected
        val cli = CLI.session
        CLI.session = null
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            client.context.environment.profiles.account.apply { OfflineAccount("Player", null).let { entries[it.id] = it; selected = it } }
            OtherProfileManager.selected = client.context.environment.profiles.other
            OtherProfileManager.selected.singleplayer.eula = false
            val guiRenderer = client.context.renderer[GUIRenderer]!!
            awaitFrames(client.context, 2)
            assertEquals(guiRenderer.scaledSize, Vec2f(427, 240))
            test(client.context, guiRenderer, store)
        } finally {
            client.stop()
            PackService.dropWorld()
            if (other != null) OtherProfileManager.selected = other
            CLI.session = cli
            ProfileOptions.path = previousPath
            ProfileOptions.saving = previousSaving
            config.toFile().deleteRecursively()
            data.toFile().deleteRecursively()
        }
    }

    private fun world(store: WorldStore, name: String, lastPlayed: Long, gameType: Int = 0, allowCommands: Boolean = false, versionId: Int = 5136, series: String = "main", versionName: String = "26.4"): SingleplayerWorld {
        val world = store.create(SingleplayerWorld(name = name, allowCommands = allowCommands))
        level(Files.createDirectories(store.saveFolder(world)), name, lastPlayed, gameType, versionId, series, versionName)
        return world
    }

    private fun level(save: Path, name: String, lastPlayed: Long, gameType: Int = 0, versionId: Int = 5136, series: String = "main", versionName: String = "26.4") {
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to mapOf("version" to 19133, "DataVersion" to 5136, "LevelName" to name, "LastPlayed" to lastPlayed, "GameType" to gameType, "Version" to mapOf("Name" to versionName, "Id" to versionId, "Series" to series))), false, true)
        GZIPOutputStream(Files.newOutputStream(Files.createDirectories(save) / WorldFiles.LEVEL)).use { it.write(buffer.toArray()) }
    }

    /** Another process holding a save lock: `lock` takes an existing file, `save` creates the save and its lock. */
    private fun holder(store: WorldStore, mode: String, path: Path): ManagedProcess {
        val command = listOf(FabricServer.java().toString(), "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, mode, path.toString())
        return ManagedProcess(mode, command, store.root, store.root / "$mode.log").start().also { assertNotNull(it.awaitLine { line -> line.endsWith(" locked") }) }
    }

    /** Runs [action] on the render thread and holds the render queue after the tasks it queued until the returned latch opens. */
    private fun pausedAfter(context: RenderContext, action: () -> Unit): CountDownLatch {
        val paused = CountDownLatch(1)
        val resume = CountDownLatch(1)
        fire(context) {
            action()
            context.queue += {
                paused.countDown()
                check(resume.await(30, TimeUnit.SECONDS))
            }
        }
        assertTrue(paused.await(30, TimeUnit.SECONDS))
        return resume
    }

    private fun buttons(menu: Menu) = menu.narratables().map { it.element }.filterIsInstance<ButtonElement>()

    private fun clientLocked(store: WorldStore, world: SingleplayerWorld) = WorldLock.held(store.directory(world) / WorldLock.FILE)

    private fun saveLocked(store: WorldStore, world: SingleplayerWorld) = WorldLock.held(store.saveFolder(world) / WorldFiles.SESSION_LOCK)

    /** The world generation settings file of other/gaps-12 statement 14. */
    private fun worldGen(store: WorldStore, world: SingleplayerWorld, data: Map<String, Any> = mapOf("seed" to 1L, "dimensions" to CreationFiles.normal)) {
        val file = store.saveFolder(world) / WorldGenSettings.FILE
        Files.createDirectories(file.parent)
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("DataVersion" to 5136, "data" to data), false, true)
        GZIPOutputStream(Files.newOutputStream(file)).use { it.write(buffer.toArray()) }
    }

    private fun dimensions(vararg ids: String) = ids.associateWith { mapOf("type" to it, "generator" to mapOf("type" to "minecraft:noise")) }

    private fun open(context: RenderContext, gui: GUIRenderer, screen: SelectWorldScreen): SelectWorldScreen {
        fire(context) { gui.gui.push(screen) }
        awaitFrames(context, 2)
        return screen
    }

    fun `a failed load shows the error screen`() = run { context, gui, store ->
        open(context, gui, SelectWorldScreen(gui, store) { throw OutOfMemoryError("test") })
        await { screen<WorldErrorScreen>(gui) != null }
        val error = screen<WorldErrorScreen>(gui)!!
        assertEquals(error.title.message, text(context, "selectWorld.unable_to_load"))
        assertEquals(error.message.message, text(context, "selectWorld.load_folder_access"))
        fire(context) { gui.gui.popOrPause() }
        awaitFrames(context, 2)
        assertNotNull(screen<WorldErrorScreen>(gui))
    }

    fun `no worlds opens world creation and leaving it goes to the title screen`() = run { context, gui, store ->
        open(context, gui, SelectWorldScreen(gui, store))
        await { screen<CreateWorldScreen>(gui) != null }
        fire(context) { gui.gui.popOrPause() }
        await { screen<TitleScreen>(gui) != null }
    }

    fun `world creation shows the preparing message before the screen`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        var message: WorldMessageScreen? = null
        fire(context) {
            list.flows.create()
            message = screen<WorldMessageScreen>(gui)
        }
        assertNotNull(message)
        assertEquals(message!!.text.message, text(context, "createWorld.preparing"))
        await { screen<CreateWorldScreen>(gui) != null }
    }

    fun `worlds are listed sorted, searched and their buttons follow the selection`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        world(store, "Beta", 200, gameType = 1, allowCommands = true)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        assertEquals(screen.model.entries.map { it.displayName }, listOf("Beta", "Alpha"))
        assertEquals(screen.info(screen.model.entries[0]).message, "${text(context, "gameMode.creative")}, ${text(context, "selectWorld.commands")}, ${text(context, "selectWorld.version")} 26.4")
        assertTrue(screen.play.disabled)
        assertTrue(screen.delete.disabled)
        assertEquals(screen.position(screen.search), Vec2f(113, 21))
        assertEquals(screen.position(screen.play), Vec2f(59, 188))
        assertEquals(screen.position(screen.back), Vec2f(296, 212))
        assertTrue(screen.focusedElement === screen.search)
        fire(context) {
            screen.search.value = "alp"
            screen.model.search("alp")
            screen.changed()
        }
        awaitFrames(context, 2)
        assertEquals(screen.model.entries.map { it.displayName }, listOf("Alpha"))
        fire(context) {
            screen.model.selectRow(0)
            screen.changed()
        }
        awaitFrames(context, 2)
        assertFalse(screen.play.disabled)
        assertFalse(screen.edit.disabled)
        assertFalse(screen.delete.disabled)
        assertEquals(screen.play.textElement.chatComponent.message, text(context, "selectWorld.select"))
    }

    fun `edit renames the world, backup zips it and delete removes it after the confirmation`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        world(store, "Beta", 200)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) { screen.flows.edit(screen.model.entries.first { it.folder == "Alpha" }) }
        await { screen<EditWorldScreen>(gui) != null }
        awaitFrames(context, 2)
        val edit = screen<EditWorldScreen>(gui)!!
        assertEquals(edit.name.value, "Alpha")
        assertEquals(edit.position(edit.saveButton), Vec2f(113, 217))
        fire(context) { edit.name.value = "   " }
        awaitFrames(context, 2)
        assertTrue(edit.saveButton.disabled)
        fire(context) { edit.name.value = " " }
        awaitFrames(context, 2)
        assertTrue(edit.saveButton.disabled)
        fire(context) {
            edit.name.value = "  Gamma  "
            edit.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        }
        await { screen<SelectWorldScreen>(gui) === screen && screen.model.entries.any { it.displayName == "Gamma" } }
        assertEquals(store.get(alpha.id)?.name, "Gamma")

        fire(context) { screen.flows.edit(screen.model.entries.first { it.folder == "Alpha" }) }
        await { screen<EditWorldScreen>(gui) != null }
        fire(context) { screen<EditWorldScreen>(gui)!!.backup.onSubmit() }
        await { screen<WorldWaitingScreen>(gui) != null || screen<SelectWorldScreen>(gui) === screen }
        await { screen<SelectWorldScreen>(gui) === screen }
        assertEquals(Files.list(store.backups).use { stream -> stream.filter { it.fileName.toString().endsWith("_Alpha.zip") }.count() }, 1L)

        fire(context) { screen.flows.delete(screen.model.entries.first { it.folder == "Alpha" }) }
        await { screen<ConfirmScreen>(gui) != null }
        fire(context) { screen<ConfirmScreen>(gui)!!.yesButton.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === screen && screen.model.entries.map { it.folder } == listOf("Beta") }
        assertFalse(Files.exists(store.directory(alpha)))
        assertTrue(store.get(alpha.id) == null)
    }

    fun `deleting a world held by another holder of its lock keeps it listed as locked and deletes nothing`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        val summary: WorldSummary = screen.model.entries.single()
        store.lock(alpha).use {
            fire(context) { screen.flows.delete(summary) }
            await { screen<ConfirmScreen>(gui) != null }
            fire(context) { screen<ConfirmScreen>(gui)!!.yesButton.onSubmit() }
            await { screen<SelectWorldScreen>(gui) === screen && screen.model.entries.singleOrNull()?.locked == true }
            val locked = screen.model.entries.single()
            assertEquals(WorldSummary.State.LOCKED, locked.state)
            fire(context) {
                screen.model.selectRow(0)
                screen.changed()
            }
            awaitFrames(context, 2)
            assertEquals(screen.info(locked).message, text(context, "selectWorld.locked"))
            assertTrue(screen.play.disabled)
            assertTrue(screen.edit.disabled)
            assertTrue(screen.recreate.disabled)
            assertFalse(screen.delete.disabled)
        }
        assertTrue(Files.exists(store.saveFolder(alpha) / WorldFiles.LEVEL))
        assertNotNull(store.get(alpha.id))
        fire(context) { screen.reload() }
        await { screen.model.entries.singleOrNull()?.locked == false }
        assertEquals(WorldSummary.State.NORMAL, screen.model.entries.single().state)
    }

    fun `a world is playable again once the server of a client that died has ended`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val directory = store.directory(alpha)
        val secret = ServerConfig.secret()
        val port = PortAllocator.allocate()
        ServerFiles.properties(directory, mapOf("management-server-port" to "$port", "management-server-secret" to secret))
        val server = holder(store, "lock", Files.createFile(store.saveFolder(alpha) / WorldFiles.SESSION_LOCK))
        val stop = CountDownLatch(1)
        try {
            FakeManagement(port, secret) { _, id, _, output ->
                FakeManagement.send(output, """{"jsonrpc":"2.0","id":$id,"result":true}""")
                stop.countDown()
            }
            val handle = ProcessHandle.of(server.pid).orElseThrow()
            StaleProcesses.write(directory, listOf(RecordedProcess("server", server.pid, port, StaleProcesses.command(handle)!!, Instant.fromEpochMilliseconds(handle.info().startInstant().orElseThrow().toEpochMilli()))))
            val screen = open(context, gui, SelectWorldScreen(gui, store))
            await { !screen.model.loading }
            assertEquals(screen.model.entries.single().state, WorldSummary.State.LOCKED)
            fire(context) {
                screen.model.selectRow(0)
                screen.changed()
            }
            assertTrue(stop.await(30, TimeUnit.SECONDS))
            assertTrue(screen.play.disabled)
            server.close()
            await { screen.model.entries.singleOrNull()?.state == WorldSummary.State.NORMAL }
            fire(context) {} // the buttons follow the entries within the same frame
            assertEquals(screen.model.selected?.folder, "Alpha")
            assertFalse(screen.play.disabled)
        } finally {
            server.close()
        }
    }

    fun `editing a world whose folder vanished returns to the list`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        world(store, "Beta", 50)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        store.directory(alpha).toFile().deleteRecursively()
        fire(context) { screen.flows.edit(screen.model.entries.first { it.world == alpha }) }
        val failure = text(context, "selectWorld.access_failure")
        await { gui.toasts?.showing?.filterIsInstance<ToastsElement.SystemToast>()?.any { it.title.message == failure && it.message?.message == alpha.directoryName } == true }
        assertTrue(screen<SelectWorldScreen>(gui) === screen)
        assertTrue(Files.isDirectory(store.directory(alpha)))
    }

    fun `a long display name is clamped at 231 pixels`() = run { context, gui, store ->
        world(store, "W".repeat(60), 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        val name = TextComponent(screen.model.entries.single().displayName)
        assertTrue(TextLayout.width(name, context.font) > WorldListSpec.CLAMP)
        val clamped = screen.clamped(name)
        assertTrue(clamped.message.endsWith("..."))
        assertTrue(TextLayout.width(clamped, context.font) <= WorldListSpec.CLAMP)
    }

    fun `an incompatible world's icon tooltip wraps at 175 beside the cursor`() = run { context, gui, store ->
        val alpha = store.create(SingleplayerWorld(name = "Alpha"))
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to mapOf("version" to 19133, "DataVersion" to 5136, "LevelName" to "Alpha", "Version" to mapOf("Name" to "26.4", "Id" to 5136, "Series" to "foo"))), false, true)
        GZIPOutputStream(Files.newOutputStream(Files.createDirectories(store.saveFolder(alpha)) / WorldFiles.LEVEL)).use { it.write(buffer.toArray()) }
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) { screen.list.onMouseMove(Vec2f(85, 9), Vec2f(85, 58)) }
        awaitFrames(context, 2)
        val popper = gui.popper.shown.single() as TextPopper
        assertEquals(popper.wrap, WorldListSpec.TOOLTIP_WRAP)
        assertNull(popper.widget)
    }

    fun `keyboard focus entering the list selects its first row and Down past the end leaves it without a selection`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) { screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS) }
        awaitFrames(context, 2)
        assertTrue(screen.focusedElement === screen.list)
        assertEquals(screen.model.selected?.folder, "Alpha")
        fire(context) { screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS) }
        awaitFrames(context, 2)
        assertNull(screen.model.selected)
        assertFalse(screen.focusedElement === screen.list)
    }

    fun `opening the backups folder fails into a toast and keeps the edit screen`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        Files.writeString(store.backups, "")
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) { screen.flows.edit(screen.model.entries.single()) }
        await { screen<EditWorldScreen>(gui) != null }
        val edit = screen<EditWorldScreen>(gui)!!
        fire(context) { edit.backupFolder.onSubmit() }
        awaitFrames(context, 2)
        assertTrue(screen<EditWorldScreen>(gui) === edit)
        assertTrue(Files.isRegularFile(store.backups))
    }

    fun `playing a world whose folder vanished opens the recovery screen without a restore`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        store.directory(alpha).toFile().deleteRecursively()
        fire(context) { screen.open(screen.model.entries.single()) }
        await { screen<RecoveryScreen>(gui) != null }
        val recovery = screen<RecoveryScreen>(gui)!!
        assertTrue(recovery.restore.disabled)
        val parts = (recovery.message as BaseComponent).parts.filterIsInstance<TextComponent>().filter { it.message.isNotEmpty() }
        assertEquals(parts.filter { it.color == HudCanvas.argb(WorldListSpec.GRAY) }.map { it.message }, listOf(alpha.directoryName))
        assertTrue(parts.size > 1)
        assertTrue(Files.isDirectory(store.directory(alpha)))
        fire(context) { recovery.report.onSubmit() }
        await { screen<URLConfirmationDialog>(gui) != null }
        assertEquals(screen<URLConfirmationDialog>(gui)!!.url.toString(), WorldFlows.BUG_TRACKER)
        fire(context) { gui.gui.pop() }
        await { screen<RecoveryScreen>(gui) === recovery }
        fire(context) { recovery.back.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === screen }
        store.lock(alpha).close()
    }

    /** A `level.dat` cut off, empty or missing: Restore puts `level.dat_old` in its place, after a backup. */
    fun `a damaged world is restored from its old level data`() = run { context, gui, store ->
        val damages = listOf<Pair<String, (Path) -> Unit>>(
            "Cut" to { Files.write(it, Files.readAllBytes(it).let { bytes -> bytes.copyOf(bytes.size / 2) }) },
            "Empty" to { Files.write(it, ByteArray(0)) },
            "Missing" to { Files.delete(it) },
        )
        for ((name, damage) in damages) {
            val save = store.saveFolder(world(store, name, 100))
            Files.copy(save.resolve(WorldFiles.LEVEL), save.resolve(WorldFiles.LEVEL_OLD))
            damage(save.resolve(WorldFiles.LEVEL))
        }
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        for ((name, _) in damages) {
            val entry = list.model.entries.single { it.folder == name }
            assertEquals(entry.kind, WorldSummary.Kind.BROKEN, name)
            fire(context) { list.open(entry) }
            await { screen<RecoveryScreen>(gui) != null }
            val recovery = screen<RecoveryScreen>(gui)!!
            assertFalse(recovery.restore.disabled, name)
            fire(context) { recovery.restore.onSubmit() }
            await { screen<ConfirmScreen>(gui) != null }
            assertEquals(screen<ConfirmScreen>(gui)!!.title.plain, ScreenText.tr(context, "recover_world.done.title").plain)
            fire(context) { screen<ConfirmScreen>(gui)!!.noButton.onSubmit() }
            await { list.model.entries.single { it.folder == name }.kind == WorldSummary.Kind.NORMAL }
            assertEquals(list.model.entries.single { it.folder == name }.displayName, name)
            val files = Files.list(entry.save).use { files -> files.map { it.fileName.toString() }.toList() }
            assertFalse(WorldFiles.LEVEL_OLD in files)
            assertEquals(files.count { it.startsWith(WorldFiles.CORRUPTED) }, if (name == "Missing") 0 else 1, "$files")
        }
        assertEquals(Files.list(store.backups).use { it.count() }, 3L)
    }

    fun `playing a world whose folder can not be created goes to the title screen`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        store.directory(alpha).toFile().deleteRecursively()
        store.saves.toFile().setWritable(false)
        try {
            fire(context) { screen.open(screen.model.entries.single()) }
            await { screen<TitleScreen>(gui) != null }
        } finally {
            store.saves.toFile().setWritable(true)
        }
        assertFalse(Files.exists(store.directory(alpha)))
    }

    fun `an unreadable world folder fails play with a toast and the title screen`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        val save = store.saveFolder(alpha).toFile()
        save.setReadable(false, false)
        try {
            if (Files.isReadable(save.toPath())) throw SkipException("Folder permissions are not enforced")
            fire(context) { screen.flows.open(screen.model.entries.single()) }
            await { screen<TitleScreen>(gui) != null }
            val failure = text(context, "selectWorld.access_failure")
            await { gui.toasts?.showing?.filterIsInstance<ToastsElement.SystemToast>()?.any { it.title.message == failure && it.message?.message == "Alpha" } == true }
        } finally {
            save.setReadable(true, false)
        }
    }

    fun `an unreadable world folder fails edit with a toast`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        val save = store.saveFolder(alpha).toFile()
        save.setReadable(false, false)
        try {
            if (Files.isReadable(save.toPath())) throw SkipException("Folder permissions are not enforced")
            fire(context) { screen.flows.edit(screen.model.entries.single()) }
            val failure = text(context, "selectWorld.access_failure")
            await { gui.toasts?.showing?.filterIsInstance<ToastsElement.SystemToast>()?.any { it.title.message == failure && it.message?.message == "Alpha" } == true }
            awaitFrames(context, 2)
            assertEquals(screen<SelectWorldScreen>(gui), screen)
        } finally {
            save.setReadable(true, false)
        }
    }

    fun `an unreadable world folder fails re-create with an alert`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        val save = store.saveFolder(alpha).toFile()
        save.setReadable(false, false)
        try {
            if (Files.isReadable(save.toPath())) throw SkipException("Folder permissions are not enforced")
            fire(context) { screen.flows.recreate(screen.model.entries.single()) }
            await { screen<WorldAlertScreen>(gui) != null }
            val alert = screen<WorldAlertScreen>(gui)!!
            assertEquals(alert.title.message, text(context, "selectWorld.recreate.error.title"))
            assertEquals(alert.message.message, text(context, "selectWorld.recreate.error.text"))
        } finally {
            save.setReadable(true, false)
        }
    }

    fun `recovery screen text is centred in the shared column`() = run { context, gui, store ->
        val save = Path.of("recovery-missing")
        val width = 427
        fun columnWidth(screen: RecoveryScreen): Int {
            val messageLines = screen.lines(screen.message, width - 50)
            val issueLines = screen.issues.flatMap { screen.lines(it, width - 50) }
            return maxOf(HudCanvas.width(gui, screen.title), (messageLines + issueLines).maxOfOrNull { HudCanvas.width(gui, it) } ?: 0, 2 * WorldListSpec.Recovery.BUTTON + WorldListSpec.Recovery.ROW_GAP)
        }
        fun differs(screen: RecoveryScreen): Boolean {
            val cw = columnWidth(screen)
            val x = (width - cw) / 2
            val titleWidth = HudCanvas.width(gui, screen.title)
            if (width / 2 - titleWidth / 2 != x + (cw - titleWidth) / 2) return true
            if (screen.lines(screen.message, width - 50).any { width / 2 - HudCanvas.width(gui, it) / 2 != x + (cw - HudCanvas.width(gui, it)) / 2 }) return true
            val block = screen.issues.flatMap { screen.lines(it, width - 50) }.maxOfOrNull { HudCanvas.width(gui, it) } ?: 0
            return x + (cw - block) / 2 != (width - block) / 2
        }
        val folder = "i"
        assertTrue(differs(RecoveryScreen(gui, save, folder, {}, {}, {})), "the fixed folder differs between screen and column centring")
        val screen = RecoveryScreen(gui, save, folder, {}, {}, {})
        fire(context) { gui.gui.push(screen) }
        awaitFrames(context, 2)
        val chars = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }.chars
        val cw = columnWidth(screen)
        val x = (width - cw) / 2
        val messageLines = screen.lines(screen.message, width - 50)
        val issueLines = screen.issues.flatMap { screen.lines(it, width - 50) }
        val layout = WorldListSpec.Recovery.layout(width, 240, cw, messageLines.size, issueLines.size)
        fun leftOf(y: Int): Int {
            val band = chars.filter { it.start.y >= y && it.start.y < y + 9 }
            assertTrue(band.isNotEmpty(), "no text at y=$y")
            return band.minOf { it.start.x }.toInt()
        }
        assertEquals(leftOf(layout.title), x + (cw - HudCanvas.width(gui, screen.title)) / 2)
        for ((index, line) in messageLines.withIndex()) assertEquals(leftOf(layout.message + index * 9), x + (cw - HudCanvas.width(gui, line)) / 2)
        val block = issueLines.maxOf { HudCanvas.width(gui, it) }
        for ((index, line) in issueLines.withIndex()) assertEquals(leftOf(layout.issues + index * 9), x + (cw - block) / 2, line.message)
    }

    fun `deleting the last world opens world creation and leaving it goes to the title screen`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) { screen.flows.delete(screen.model.entries.single()) }
        await { screen<ConfirmScreen>(gui) != null }
        fire(context) { screen<ConfirmScreen>(gui)!!.yesButton.onSubmit() }
        await { screen<CreateWorldScreen>(gui) != null }
        fire(context) { gui.gui.popOrPause() }
        await { screen<TitleScreen>(gui) != null }
    }

    fun `damaged terrain settings with a good backup are said to be restored`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val save = store.saveFolder(alpha)
        CreationFiles.newTerrainSettings(save, 77L, CreationFiles.normal)
        store.access(alpha).use { it.backup() }
        Files.write(save / WorldGenSettings.FILE, byteArrayOf(31, -117, 8, 0))
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        fire(context) { list.open(list.model.entries.single()) }
        val warning = awaitScreen<ConfirmScreen>(gui)
        assertEquals(warning.message.chatComponent.message, "They will be restored from a backup.")
        fire(context) { warning.noButton.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === list }
    }

    fun `missing or damaged terrain settings warn before opening and Cancel leaves the save alone`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val file = store.saveFolder(alpha) / WorldGenSettings.FILE
        val list = open(context, gui, SelectWorldScreen(gui, store))
        for (damage in listOf(null, byteArrayOf(31, -117, 8, 0))) {
            if (damage != null) {
                Files.createDirectories(file.parent)
                Files.write(file, damage)
            }
            await { !list.model.loading }
            fire(context) { list.open(list.model.entries.single()) }
            await { screen<ConfirmScreen>(gui) != null }
            val warning = screen<ConfirmScreen>(gui)!!
            assertEquals(warning.yesButton.textElement.chatComponent.message, "Back up and open")
            assertEquals(warning.noButton.textElement.chatComponent.message, "Cancel")
            assertEquals(warning.message.chatComponent.message, "New areas may not match the old ones.")
            fire(context) { warning.noButton.onSubmit() }
            await { screen<SelectWorldScreen>(gui) === list }
            assertEquals(file.takeIf(Files::exists)?.let(Files::readAllBytes)?.toList(), damage?.toList())
            assertFalse(Files.exists(store.backups))
            store.access(alpha).close()
        }
    }

    fun `cancelling while the confirmed terrain backup is syncing leaves the world untouched`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val save = store.saveFolder(alpha)
        val level = Files.readAllBytes(save / WorldFiles.LEVEL)
        val file = save / WorldGenSettings.FILE
        val damage = byteArrayOf(31, -117, 8, 0)
        Files.createDirectories(file.parent)
        Files.write(file, damage)
        val syncing = CountDownLatch(1)
        val release = CountDownLatch(1)
        val disk = KeptFiles.disk
        val runtime = BlockingRuntime()
        val manager = SingleplayerManager(store, runtime, accepted = { true })
        KeptFiles.disk = object : KeptFiles.Disk() {
            override fun force(file: Path, channel: FileChannel) {
                if (file.parent == store.backups) {
                    syncing.countDown()
                    check(release.await(30, TimeUnit.SECONDS))
                }
                super.force(file, channel)
            }
        }
        try {
            OtherProfileManager.selected.singleplayer.eula = true
            val list = open(context, gui, SelectWorldScreen(gui, store, managers = { manager }))
            await { !list.model.loading }
            fire(context) { list.open(list.model.entries.single()) }
            val warning = awaitScreen<ConfirmScreen>(gui, *openFailures)
            fire(context) { warning.yesButton.onSubmit() }
            val starting = awaitScreen<StartingWorldScreen>(gui, *openFailures)
            assertTrue(syncing.await(10, TimeUnit.SECONDS))
            val field = StartingWorldScreen::class.java.getDeclaredField("status").apply { isAccessible = true }
            val status = field.get(starting) as TextElement
            await { status.chatComponent.message == text(context, "selectWorld.waitingForBackup.title") }
            fire(context) { buttons(starting).single().onSubmit() }
            release.countDown()
            await { screen<SelectWorldScreen>(gui) === list && manager.state == SingleplayerState.STOPPED && list.flows.stopping.isEmpty() }
            assertEquals(Files.readAllBytes(file).toList(), damage.toList())
            assertEquals(Files.readAllBytes(save / WorldFiles.LEVEL).toList(), level.toList())
            assertFalse(Files.exists(file.resolveSibling("${file.fileName}.corrupt")))
            assertTrue(Files.list(store.backups).use { it.findAny().isEmpty })
            assertFalse(clientLocked(store, alpha))
            assertFalse(saveLocked(store, alpha))
        } finally {
            release.countDown()
            runtime.release.countDown()
            manager.stop()
            KeptFiles.disk = disk
        }
    }

    fun `playing a world without an overworld fails the data pack step, also in safe mode`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha, mapOf("seed" to 1L, "dimensions" to dimensions("minecraft:the_nether")))
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) { screen.open(screen.model.entries.single()) }
        await { screen<DataPackFailureScreen>(gui) != null }
        val listed = screen.model.entries.single()
        fire(context) { screen<DataPackFailureScreen>(gui)!!.back.onSubmit() }
        // The rows stay until the reload has ended: the lock taken below would show it a world in use, which does not open.
        await { screen<SelectWorldScreen>(gui) === screen && screen.model.entries.single() !== listed }
        store.lock(alpha).close()
        fire(context) { screen.open(screen.model.entries.single()) }
        await { screen<DataPackFailureScreen>(gui) != null }
        fire(context) { screen<DataPackFailureScreen>(gui)!!.safeMode.onSubmit() }
        await { screen<WorldAlertScreen>(gui) != null }
        val alert = screen<WorldAlertScreen>(gui)!!
        assertEquals(alert.title.message, text(context, "datapackFailure.safeMode.failed.title"))
        assertEquals(alert.message.message, text(context, "datapackFailure.safeMode.failed.description"))
        fire(context) { alert.button.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === screen }
        store.lock(alpha).close()
    }

    fun `playing a world with legacy customized options asks for a backup`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha, mapOf("seed" to 1L, "legacy_custom_options" to "x", "dimensions" to dimensions("minecraft:overworld")))
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) { screen.open(screen.model.entries.single()) }
        await { screen<BackupConfirmScreen>(gui) != null }
        assertEquals(screen<BackupConfirmScreen>(gui)!!.title.message, text(context, "selectWorld.backupQuestion.customized"))
        fire(context) { screen<BackupConfirmScreen>(gui)!!.onEscape() }
        await { screen<SelectWorldScreen>(gui) === screen }
        store.lock(alpha).close()
    }

    fun `re-create without valid world generation settings shows the alert`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        for (dimensions in listOf(null, dimensions("minecraft:the_nether"), emptyMap())) {
            if (dimensions != null) worldGen(store, alpha, mapOf("seed" to 1L, "dimensions" to dimensions))
            fire(context) { screen.flows.recreate(screen.model.entries.single()) }
            await { screen<WorldAlertScreen>(gui) != null }
            assertEquals(screen<WorldAlertScreen>(gui)!!.title.message, text(context, "selectWorld.recreate.error.title"))
            fire(context) { screen<WorldAlertScreen>(gui)!!.button.onSubmit() }
            await { screen<SelectWorldScreen>(gui) === screen }
        }
    }

    fun `re-create of a legacy customized world confirms first`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha, mapOf("seed" to 7L, "legacy_custom_options" to "x", "dimensions" to dimensions("minecraft:overworld")))
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) { screen.flows.recreate(screen.model.entries.single()) }
        await { screen<ConfirmScreen>(gui) != null }
        assertEquals(screen<ConfirmScreen>(gui)!!.title.message, text(context, "selectWorld.recreate.customized.title"))
        fire(context) { screen<ConfirmScreen>(gui)!!.noButton.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === screen }
        fire(context) { screen.flows.recreate(screen.model.entries.single()) }
        await { screen<ConfirmScreen>(gui) != null }
        fire(context) { screen<ConfirmScreen>(gui)!!.yesButton.onSubmit() }
        await { screen<CreateWorldScreen>(gui) != null }
    }

    fun `the upgrade progress screen follows the server's upgrade`() = run { context, gui, _ ->
        var upgrade: WorldUpgrade? = null
        var failed = false
        var stops = 0
        val outcomes = mutableListOf<UpgradeWorldScreen.Outcome>()
        fun push(): UpgradeWorldScreen {
            val screen = UpgradeWorldScreen(gui, { upgrade }, { failed }, { stops++ }) { outcomes += it }
            fire(context) { gui.gui.push(screen) }
            awaitFrames(context, 2)
            return screen
        }

        val first = push()
        assertEquals(first.position(first.cancel), Vec2f(113, 220))
        assertEquals(first.title.message, text(context, "upgradeWorld.title"))
        upgrade = WorldUpgrade(0.25f)
        fire(context) { first.cancel.onSubmit() }
        awaitFrames(context, 2)
        assertTrue(first.cancel.disabled)
        assertEquals(stops, 1)
        assertTrue(outcomes.isEmpty())
        fire(context) { first.onEscape() }
        assertTrue(screen<UpgradeWorldScreen>(gui) === first)
        upgrade = WorldUpgrade(1.0f, finished = true)
        await { outcomes.isNotEmpty() }
        assertEquals(outcomes, listOf(UpgradeWorldScreen.Outcome.CANCELLED))

        outcomes.clear()
        upgrade = WorldUpgrade(0.5f)
        push()
        upgrade = upgrade!!.copy(finished = true)
        await { outcomes.isNotEmpty() }
        assertEquals(outcomes, listOf(UpgradeWorldScreen.Outcome.FINISHED))

        outcomes.clear()
        upgrade = WorldUpgrade()
        push()
        failed = true
        await { outcomes.isNotEmpty() }
        assertEquals(outcomes, listOf(UpgradeWorldScreen.Outcome.ABORTED))
    }

    fun `a data pack failure after a finished upgrade still asks to join first`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val manager = SingleplayerManager(store)
        setObserved(manager, "upgrade", WorldUpgrade(finished = true))
        setObserved(manager, "state", SingleplayerState.CRASHED)
        val crash = CrashReport(alpha.id, "Server", CrashKind.DATA_PACKS, 1, Duration.ZERO, Instant.fromEpochMilliseconds(0), store.saves / "crash.log", null, emptyList())
        val starting = StartingWorldScreen(gui, alpha, store, manager = manager, flows = list.flows, open = true, account = OfflineAccount("Player", null), launch = { throw SingleplayerCrashException(crash) })
        fire(context) { gui.gui.push(starting) }
        await { screen<ConfirmScreen>(gui)?.title?.message == text(context, "upgradeWorld.done") }
        val join = screen<ConfirmScreen>(gui)!!
        assertEquals(join.message.chatComponent.message, text(context, "upgradeWorld.joinNow"))
        assertNull(screen<DataPackFailureScreen>(gui))
        fire(context) { join.yesButton.onSubmit() }
        await { screen<DataPackFailureScreen>(gui) != null }
    }

    fun `an opened world loads its data packs behind Preparing Resources`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val heading = { screen: StartingWorldScreen -> screen.heading.chatComponent.message }
        assertEquals(heading(StartingWorldScreen(gui, alpha, store, flows = list.flows, open = true)), text(context, "selectWorld.resource_load"))
        assertEquals(heading(StartingWorldScreen(gui, alpha, store)), text(context, "selectWorld.data_read"))
    }

    fun `the world start screen adds no screen usage when nothing is selected`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = StartingWorldScreen(gui, alpha, store)
        val said = ArrayList<String>()
        val narrator = Narrator(object : NarratorBackend {
            override val active = true
            override fun say(text: String, interrupt: Boolean, volume: Float) { said += text }
            override fun clear() = Unit
        }, { NarratorModes.ALL })
        narrator.translator = { key, data -> ScreenText.tr(context, key, *data).message }
        ScreenNarrator(narrator).open(screen)
        assertEquals(said, listOf(screen.heading.chatComponent.message))
    }

    @Suppress("UNCHECKED_CAST")
    private fun setObserved(owner: Any, name: String, value: Any?) {
        val field = owner.javaClass.getDeclaredField("$name\$delegate").apply { isAccessible = true }
        (field.get(owner) as DataObserver<Any?>).set(value)
    }

    fun `an upgrade asks to join now, and a stopped one reports it`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        val starting = StartingWorldScreen(gui, alpha, store, flows = screen.flows)

        fire(context) { screen.flows.upgraded(starting, UpgradeWorldScreen.Outcome.FINISHED) }
        await { screen<ConfirmScreen>(gui) != null }
        val done = screen<ConfirmScreen>(gui)!!
        assertEquals(done.title.message, text(context, "upgradeWorld.done"))
        assertEquals(done.message.chatComponent.message, text(context, "upgradeWorld.joinNow"))
        assertEquals(done.yesButton.textElement.chatComponent.message, text(context, "gui.yes"))
        fire(context) { done.noButton.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === screen }

        fire(context) { screen.flows.upgraded(StartingWorldScreen(gui, alpha, store, flows = screen.flows), UpgradeWorldScreen.Outcome.ABORTED) }
        await { screen<ConfirmScreen>(gui) != null }
        val aborted = screen<ConfirmScreen>(gui)!!
        assertEquals(aborted.title.message, text(context, "upgradeWorld.aborted.title"))
        assertEquals(aborted.yesButton.textElement.chatComponent.message, text(context, "gui.back"))
        fire(context) { aborted.noButton.onSubmit() }
        await { screen<URLConfirmationDialog>(gui) != null }
        assertEquals(screen<URLConfirmationDialog>(gui)!!.url.toString(), WorldFlows.BUG_TRACKER)
        fire(context) { gui.gui.pop() }
        await { screen<ConfirmScreen>(gui) === aborted }
        fire(context) { aborted.yesButton.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === screen }

        fire(context) { screen.flows.upgraded(StartingWorldScreen(gui, alpha, store, flows = screen.flows), UpgradeWorldScreen.Outcome.CANCELLED) }
        await { screen<WorldAlertScreen>(gui) != null }
        val cancelled = screen<WorldAlertScreen>(gui)!!
        assertEquals(cancelled.title.message, text(context, "upgradeWorld.canceled.title"))
        assertEquals(cancelled.button.textElement.chatComponent.message, text(context, "gui.ok"))
        fire(context) { cancelled.button.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === screen }
    }

    fun `data packs the server could not load offer safe mode`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) { screen.flows.dataPacks(alpha, false) }
        await { screen<DataPackFailureScreen>(gui) != null }
        val failure = screen<DataPackFailureScreen>(gui)!!
        awaitFrames(context, 2)
        assertEquals(failure.position(failure.safeMode), Vec2f(58, 136))
        assertEquals(failure.position(failure.back), Vec2f(218, 136))
        fire(context) { failure.onEscape() }
        assertTrue(screen<DataPackFailureScreen>(gui) === failure)
        fire(context) { failure.back.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === screen }

        fire(context) { screen.flows.dataPacks(alpha, true) }
        await { screen<WorldAlertScreen>(gui) != null }
        assertEquals(screen<WorldAlertScreen>(gui)!!.title.message, text(context, "datapackFailure.safeMode.failed.title"))
        fire(context) { screen<WorldAlertScreen>(gui)!!.button.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === screen }
    }

    /** Statements 32, 38 and 41 step 2 with the save's `session.lock` (Data and identifiers) taken by another process after listing. */
    fun `edit, re-create and open refuse a save lock taken after listing`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha, mapOf("seed" to 1L, "dimensions" to dimensions("minecraft:overworld")))
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val summary = list.model.entries.single()
        val level = Files.readAllBytes(summary.save / WorldFiles.LEVEL)
        val session = Files.writeString(summary.save / WorldFiles.SESSION_LOCK, "☃")
        holder(store, "lock", session).use { holder ->
            fire(context) { list.flows.edit(summary) }
            await { screen<SelectWorldScreen>(gui) === list }
            val failure = text(context, "selectWorld.access_failure")
            await { gui.toasts?.showing?.filterIsInstance<ToastsElement.SystemToast>()?.any { it.title.message == failure && it.message?.message == "Alpha" } == true }
            assertFalse(clientLocked(store, alpha))

            fire(context) { list.flows.recreate(summary) }
            await { screen<WorldAlertScreen>(gui) != null || screen<CreateWorldScreen>(gui) != null }
            assertEquals(screen<WorldAlertScreen>(gui)!!.title.message, text(context, "selectWorld.recreate.error.title"))
            fire(context) { screen<WorldAlertScreen>(gui)!!.button.onSubmit() }

            fire(context) { list.open(summary) }
            await { screen<TitleScreen>(gui) != null || screen<ServerDownloadScreen>(gui) != null }
            assertNotNull(screen<TitleScreen>(gui))
            assertFalse(clientLocked(store, alpha))
            holder.stop("stop")
        }
        assertEquals(Files.readAllBytes(summary.save / WorldFiles.LEVEL), level)
    }

    fun `edit and re-create read a first save finished after listing`() = run { context, gui, store ->
        val alpha = store.create(SingleplayerWorld(name = "Alpha"))
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val summary = list.model.entries.single()
        assertTrue(summary.fresh)
        level(summary.save, "Birch", 200)
        worldGen(store, alpha, mapOf("seed" to 42L, "dimensions" to dimensions("minecraft:overworld")))

        fire(context) { list.flows.edit(summary) }
        await { screen<EditWorldScreen>(gui) != null }
        assertEquals(screen<EditWorldScreen>(gui)!!.name.value, "Birch")
        fire(context) { screen<EditWorldScreen>(gui)!!.cancel.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === list }

        fire(context) { list.flows.recreate(summary) }
        await { screen<CreateWorldScreen>(gui) != null }
        assertEquals(screen<CreateWorldScreen>(gui)!!.name.value, "Birch")
        assertEquals(screen<CreateWorldScreen>(gui)!!.seed.value, "42")
    }

    fun `edit and re-create of an unsaved world leave its save uncreated`() = run { context, gui, store ->
        val alpha = store.create(SingleplayerWorld(name = "Alpha"))
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val summary = list.model.entries.single()
        fire(context) { list.flows.edit(summary) }
        await { screen<EditWorldScreen>(gui) != null }
        val edit = screen<EditWorldScreen>(gui)!!
        assertTrue(clientLocked(store, alpha))
        fire(context) {
            edit.name.value = "Gamma"
            edit.saveButton.onSubmit()
        }
        await { screen<SelectWorldScreen>(gui) === list }
        assertEquals(store.get(alpha.id)?.name, "Gamma")
        fire(context) { list.flows.recreate(summary) }
        await { screen<CreateWorldScreen>(gui) != null }
        assertFalse(Files.exists(summary.save))
        assertFalse(clientLocked(store, alpha))
    }

    fun `an editor of an unsaved world neither renames nor resets the icon of a first save made under another lock`() = run { context, gui, store ->
        val alpha = store.create(SingleplayerWorld(name = "Alpha"))
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val summary = list.model.entries.single()
        fire(context) { list.flows.edit(summary) }
        await { screen<EditWorldScreen>(gui) != null }
        val edit = screen<EditWorldScreen>(gui)!!
        holder(store, "save", summary.save).use { holder ->
            level(summary.save, "Birch", 200)
            val level = Files.readAllBytes(summary.save / WorldFiles.LEVEL)
            val icon = Files.writeString(summary.save / WorldSummary.ICON, "icon")
            fire(context) { edit.resetIcon.onSubmit() }
            assertTrue(Files.exists(icon))
            fire(context) {
                edit.name.value = "Gamma"
                edit.saveButton.onSubmit()
            }
            await { screen<SelectWorldScreen>(gui) === list }
            assertEquals(Files.readAllBytes(summary.save / WorldFiles.LEVEL), level)
            assertEquals(store.get(alpha.id)?.name, "Alpha")
            assertFalse(clientLocked(store, alpha))
            holder.stop("stop")
        }
    }

    fun `reset icon deletes the icon of a first save made since under its own lock`() = run { context, gui, store ->
        val alpha = store.create(SingleplayerWorld(name = "Alpha"))
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        fire(context) { list.flows.edit(list.model.entries.single()) }
        await { screen<EditWorldScreen>(gui) != null }
        val edit = screen<EditWorldScreen>(gui)!!
        level(store.saveFolder(alpha), "Birch", 200)
        val icon = Files.writeString(store.saveFolder(alpha) / WorldSummary.ICON, "icon")
        fire(context) { edit.resetIcon.onSubmit() }
        assertFalse(Files.exists(icon))
        assertTrue(saveLocked(store, alpha))
        fire(context) { edit.cancel.onSubmit() }
        assertFalse(saveLocked(store, alpha))
        assertFalse(clientLocked(store, alpha))
    }

    /** Statement 41: a save first written after step 3 found none is not touched while another process holds it. */
    fun `open refuses a first save made under another lock after reading the world as unsaved`() = run { context, gui, store ->
        val alpha = store.create(SingleplayerWorld(name = "Alpha"))
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val summary = list.model.entries.single()
        val resume = pausedAfter(context) { list.open(summary) }
        assertEquals(screen<WorldMessageScreen>(gui)!!.text.message, text(context, "selectWorld.resource_load"))
        holder(store, "save", summary.save).use { holder ->
            resume.countDown()
            await { screen<TitleScreen>(gui) != null || screen<ServerDownloadScreen>(gui) != null }
            assertNotNull(screen<TitleScreen>(gui))
            assertEquals(Files.readString(summary.save / WorldFiles.LEVEL), "new save")
            assertFalse(clientLocked(store, alpha))
            assertFalse(saveLocked(store, alpha))
            holder.stop("stop")
        }
    }

    fun `open reads a first save made available after reading the world as unsaved`() = run { context, gui, store ->
        val alpha = store.create(SingleplayerWorld(name = "Alpha"))
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val resume = pausedAfter(context) { list.open(list.model.entries.single()) }
        Files.writeString(Files.createDirectories(store.saveFolder(alpha)) / WorldFiles.LEVEL, "damaged")
        resume.countDown()
        await { screen<RecoveryScreen>(gui) != null || screen<ServerDownloadScreen>(gui) != null }
        val recovery = screen<RecoveryScreen>(gui)!!
        assertTrue(saveLocked(store, alpha))
        fire(context) { recovery.back.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === list }
        assertFalse(saveLocked(store, alpha))
        assertFalse(clientLocked(store, alpha))
    }

    /** Statement 37: Cancel on the optimize confirmation returns to an Edit World screen that still holds the locks. */
    fun `declining the server download for optimize keeps the editor locked`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        for (backup in listOf(false, true)) {
            fire(context) { list.flows.edit(list.model.entries.single()) }
            await { screen<EditWorldScreen>(gui) != null }
            val edit = screen<EditWorldScreen>(gui)!!
            fire(context) { edit.optimize.onSubmit() }
            await { screen<BackupConfirmScreen>(gui) != null }
            val confirm = screen<BackupConfirmScreen>(gui)!!
            fire(context) { (if (backup) confirm.confirm else confirm.widgets[confirm.widgets.indexOf(confirm.confirm) + 1] as ButtonElement).onSubmit() }
            await { screen<ServerDownloadScreen>(gui) != null }
            fire(context) { gui.gui.popOrPause() }
            await { screen<EditWorldScreen>(gui) === edit || screen<BackupConfirmScreen>(gui) === confirm || screen<WorldWaitingScreen>(gui) != null }
            if (!backup) fire(context) { confirm.onEscape() }
            assertTrue(screen<EditWorldScreen>(gui) === edit)
            assertTrue(clientLocked(store, alpha))
            assertTrue(saveLocked(store, alpha))
            fire(context) {
                edit.name.value = "Name $backup"
                edit.saveButton.onSubmit()
            }
            await { screen<SelectWorldScreen>(gui) === list && list.model.entries.singleOrNull()?.displayName == "Name $backup" }
            assertFalse(clientLocked(store, alpha))
            assertFalse(saveLocked(store, alpha))
        }
    }

    fun `optimize warns about damaged terrain before starting and Cancel returns to the editor`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val file = store.saveFolder(alpha) / WorldGenSettings.FILE
        val damage = byteArrayOf(31, -117, 8, 0)
        Files.createDirectories(file.parent)
        Files.write(file, damage)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        fire(context) { list.flows.edit(list.model.entries.single()) }
        val edit = awaitScreen<EditWorldScreen>(gui)
        fire(context) { edit.optimize.onSubmit() }
        val options = awaitScreen<BackupConfirmScreen>(gui)
        fire(context) { options.confirm.onSubmit() }
        val warning = awaitScreen<ConfirmScreen>(gui, ServerDownloadScreen::class, OptimizeScreen::class)
        assertEquals(warning.yesButton.textElement.chatComponent.message, "Back up and open")
        assertEquals(warning.message.chatComponent.message, "New areas may not match the old ones.")
        fire(context) { warning.noButton.onSubmit() }
        await { screen<EditWorldScreen>(gui) === edit }
        assertEquals(Files.readAllBytes(file).toList(), damage.toList())
        assertFalse(Files.exists(store.backups))
        assertTrue(clientLocked(store, alpha))
        assertTrue(saveLocked(store, alpha))
        fire(context) { edit.cancel.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === list }
    }

    fun `confirming terrain recovery in Optimize makes one complete backup before the optimizer starts`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        alpha.seed = "-91"
        val file = store.saveFolder(alpha) / WorldGenSettings.FILE
        val damage = byteArrayOf(31, -117, 8, 0)
        Files.write(Files.createDirectories(file.parent) / file.fileName, damage)
        val runtime = BlockingRuntime()
        val manager = SingleplayerManager(store, runtime, accepted = { true })
        try {
            OtherProfileManager.selected.singleplayer.eula = true
            val list = open(context, gui, SelectWorldScreen(gui, store, managers = { manager }))
            await { !list.model.loading }
            fire(context) { list.flows.edit(list.model.entries.single()) }
            val edit = awaitScreen<EditWorldScreen>(gui)
            fire(context) { edit.optimize.onSubmit() }
            val options = awaitScreen<BackupConfirmScreen>(gui)
            fire(context) { options.confirm.onSubmit() }
            val warning = awaitScreen<ConfirmScreen>(gui, ServerDownloadScreen::class, OptimizeScreen::class)
            fire(context) { warning.yesButton.onSubmit() }
            val optimize = awaitScreen<OptimizeScreen>(gui)
            await { manager.state == SingleplayerState.INSTALLING }
            val zip = Files.list(store.backups).use { it.toList().single() }
            java.util.zip.ZipFile(zip.toFile()).use { archive ->
                val entry = archive.getEntry("${alpha.directoryName}/${WorldGenSettings.FILE}")
                assertEquals(archive.getInputStream(entry).readAllBytes().toList(), damage.toList())
            }
            assertEquals((WorldGenSettings.read(store.saveFolder(alpha)) as WorldGenSettings.Result.Valid).settings.seed, -91L)
            fire(context) { optimize.cancel.onSubmit() }
            await { screen<SelectWorldScreen>(gui) === list && manager.state == SingleplayerState.STOPPED }
        } finally {
            runtime.release.countDown()
            manager.stop()
        }
    }

    fun `Optimize reports a full disk during its terrain backup and leaves the settings alone`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val file = store.saveFolder(alpha) / WorldGenSettings.FILE
        val damage = byteArrayOf(31, -117, 8, 0)
        Files.createDirectories(file.parent)
        Files.write(file, damage)
        val manager = SingleplayerManager(store, FailingRuntime, accepted = { true })
        val disk = KeptFiles.disk
        KeptFiles.disk = object : KeptFiles.Disk() {
            override fun force(archive: Path, channel: FileChannel) {
                if (archive.parent == store.backups) throw FileSystemException(archive.toString(), null, DiskSpaceFailure.reasons.first())
                super.force(archive, channel)
            }
        }
        try {
            val list = open(context, gui, SelectWorldScreen(gui, store))
            fire(context) { list.show(OptimizeScreen(gui, list, alpha, "Alpha", false, manager, repairTerrain = true)) }
            await { screen<TitleScreen>(gui) != null }
            val (title, hint) = text(context, CrashKind.DISK_SPACE_TEXT).split('\n')
            await { gui.toasts?.showing?.filterIsInstance<ToastsElement.SystemToast>()?.any { it.title.message == title && it.message?.message == hint } == true }
            assertEquals(Files.readAllBytes(file).toList(), damage.toList())
            assertTrue(Files.list(store.backups).use { it.findAny().isEmpty })
        } finally {
            manager.stop()
            KeptFiles.disk = disk
        }
    }

    fun `the erase cache checkbox label is light gray`() = run { context, gui, store ->
        val screen = BackupConfirmScreen(gui, TextComponent("t"), TextComponent("m"), checkbox = true, onCancel = {}) { _, _ -> }
        fire(context) { gui.gui.push(screen) }
        awaitFrames(context, 2)
        assertEquals(screen.eraseCache?.color, HudCanvas.argb(WorldListSpec.CHECKBOX_LABEL))
    }

    /** An optimizer that can not start opens the title screen and keeps the world locked; the list still shows it as locked. */
    fun `an optimizer start failure keeps the world locked`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val manager = SingleplayerManager(store, FailingRuntime, accepted = { true })
        fire(context) { list.show(OptimizeScreen(gui, list, alpha, "Alpha", false, manager)) }
        await { screen<TitleScreen>(gui) != null }
        assertTrue(clientLocked(store, alpha))
        assertTrue(saveLocked(store, alpha))
        val locked = store.summaries().single()
        assertTrue(locked.locked)
        assertEquals(WorldSummary.State.LOCKED, locked.state)
        manager.stop()
        assertFalse(clientLocked(store, alpha))
        assertFalse(saveLocked(store, alpha))
        assertEquals(WorldSummary.State.NORMAL, store.summaries().single().state)
    }

    /**
     * Opens Optimize on the only world, after [backup] or skipping it, and returns its title; [edit] runs while the Edit screen holds the world.
     * The runtime waits until the title was read, then fails, and the manager releases the world it kept locked.
     */
    private fun optimizeTitle(context: RenderContext, gui: GUIRenderer, store: WorldStore, backup: Boolean, edit: () -> Unit = {}): String {
        val runtime = BlockingRuntime()
        val manager = SingleplayerManager(store, runtime, accepted = { true })
        OtherProfileManager.selected.singleplayer.eula = true
        try {
            val list = open(context, gui, SelectWorldScreen(gui, store, managers = { manager }))
            await { !list.model.loading }
            fire(context) { list.flows.edit(list.model.entries.single()) }
            await { screen<EditWorldScreen>(gui) != null }
            edit()
            fire(context) { screen<EditWorldScreen>(gui)!!.optimize.onSubmit() }
            await { screen<BackupConfirmScreen>(gui) != null }
            fire(context) {
                val confirm = screen<BackupConfirmScreen>(gui)!!
                (if (backup) confirm.confirm else confirm.widgets[confirm.widgets.indexOf(confirm.confirm) + 1] as ButtonElement).onSubmit()
            }
            await { screen<OptimizeScreen>(gui) != null }
            return screen<OptimizeScreen>(gui)!!.narrationTitle
        } finally {
            runtime.release.countDown()
            await { screen<TitleScreen>(gui) != null }
            manager.stop()
        }
    }

    private fun optimizeTitle(context: RenderContext, name: String) = ScreenText.tr(context, "optimizeWorld.title", name).plain

    /** Without counts from the server only the status shows, as with another version's log. */
    fun `the optimizer shows the chunks the server counts`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val runtime = BlockingRuntime()
        val manager = SingleplayerManager(store, runtime, accepted = { true })
        try {
            val screen = OptimizeScreen(gui, list, alpha, "Alpha", false, manager)
            fire(context) { list.show(screen) }
            awaitFrames(context, 2)
            fun drawn() = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }
            fun RecordingGuiConsumer.text(y: Int) = chars.any { it.start.y >= y && it.start.y < y + 9 }
            fun RecordingGuiConsumer.box(x0: Int, y0: Int, x1: Int, y1: Int) = quads.any { it.start == Vec2f(x0, y0) && it.end == Vec2f(x1, y1) }

            val before = drawn()
            assertTrue(before.text(149))
            for (y in listOf(40, 52, 64, 161, 180)) assertFalse(before.text(y), "text at $y")
            assertFalse(before.box(62, 159, 364, 171))

            SingleplayerManager::class.java.getDeclaredField("optimized").apply { isAccessible = true }.set(manager, WorldOptimize(450, 529))
            val after = drawn()
            for (y in listOf(64, 149, 161, 180)) assertTrue(after.text(y), "no text at $y")
            for (y in listOf(40, 52)) assertFalse(after.text(y), "text at $y")
            assertTrue(after.box(62, 159, 364, 171))
            fun RecordingGuiConsumer.status() = chars.filter { it.start.y >= 149 && it.start.y < 158 }.map { it.start.x }
            assertNotEquals(after.status(), before.status()) // counting, then upgrading
            assertTrue(after.box(63, 160, 63 + 255, 170))
        } finally {
            runtime.release.countDown()
            await { screen<TitleScreen>(gui) != null }
            manager.stop()
        }
    }

    fun `the optimize title shows an empty level name`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha)
        level(store.saveFolder(alpha), "", 100)
        assertEquals(optimizeTitle(context, gui, store, backup = false), optimizeTitle(context, ""))
        assertFalse(clientLocked(store, alpha))
        assertFalse(saveLocked(store, alpha))
    }

    /** The backup is named after the folder, the title after the LevelName the save holds when Optimize starts, not the one the list read. */
    fun `the optimize title reads the level name the backup saved`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha)
        level(store.saveFolder(alpha), "Listed Name", 100)
        val title = optimizeTitle(context, gui, store, backup = true) { level(store.saveFolder(alpha), "Saved Name", 100) }
        assertEquals(title, optimizeTitle(context, "Saved Name"))
        val backups = Files.list(store.backups).use { files -> files.map { it.fileName.toString() }.toList() }
        assertEquals(backups.size, 1)
        assertTrue(backups.single().endsWith("_${alpha.directoryName}.zip"))
        assertFalse(clientLocked(store, alpha))
        assertFalse(saveLocked(store, alpha))
    }

    fun `the optimize title of a world not saved yet is its stored name`() = run { context, gui, store ->
        val fresh = store.create(SingleplayerWorld(name = "Fresh"))
        assertEquals(optimizeTitle(context, gui, store, backup = false), optimizeTitle(context, "Fresh"))
        assertFalse(clientLocked(store, fresh))
    }

    /** The list loads at once after a cancelled start and again once its world is free; Escape does nothing (ui/screens 11). */
    fun `a cancelled start reloads the list once it released the world`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        world(store, "Beta", 50)
        val loads = AtomicInteger()
        var lockedWhileLoading = false
        val list = open(context, gui, SelectWorldScreen(gui, store) {
            lockedWhileLoading = clientLocked(it, alpha)
            loads.incrementAndGet()
            it.summaries()
        })
        await { !list.model.loading }
        val locked = CountDownLatch(1)
        val release = CountDownLatch(1)
        val starting = StartingWorldScreen(gui, alpha, store, account = OfflineAccount("Player", null), flows = list.flows, launch = {
            store.lock(alpha).use {
                locked.countDown()
                release.await(30, TimeUnit.SECONDS)
            }
            error("cancelled")
        })
        fire(context) {
            list.reloadOnReturn = true
            gui.gui.push(starting)
        }
        assertTrue(locked.await(30, TimeUnit.SECONDS))
        fire(context) { gui.gui.popOrPause() }
        assertTrue(screen<StartingWorldScreen>(gui) === starting)
        fire(context) { buttons(starting).single().onSubmit() }
        await { screen<SelectWorldScreen>(gui) === list }
        val waiting = "Waiting for the world's server to stop..."
        await { loads.get() == 2 }
        fun assertWaiting(list: SelectWorldScreen) {
            await { list.model.entries.map { it.folder } == listOf("Alpha", "Beta") && list.model.entries[0].stopping }
            fire(context) { list.model.selectRow(0); list.changed() }
            assertEquals(list.info(list.model.entries[0]).plain, waiting)
            assertTrue(list.play.disabled && list.edit.disabled && list.recreate.disabled)
            assertFalse(list.model.entries[1].locked)
            fire(context) { list.model.selectRow(1); list.changed() }
            assertFalse(list.play.disabled || list.edit.disabled || list.recreate.disabled)
        }
        assertWaiting(list)
        val later = SelectWorldScreen(gui, store)
        fire(context) { gui.gui.push(later) }
        assertWaiting(later)
        fire(context) { gui.gui.pop() }
        release.countDown()
        await { loads.get() == 3 && list.model.entries.none { it.locked } }
        await { later.apply { fire(context) { poll() } }.model.entries.none { it.locked } }
        awaitFrames(context, 3)
        assertFalse(lockedWhileLoading)
        assertTrue(screen<SelectWorldScreen>(gui) === list)
        assertEquals(list.model.entries.map { it.folder }, listOf("Alpha", "Beta"))
        assertEquals(loads.get(), 3)
    }

    /** The world was not listed before its start. */
    fun `a created world whose start was cancelled is listed while its server stops`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val fresh = store.create(SingleplayerWorld(name = "Fresh"))
        val release = CountDownLatch(1)
        list.flows.stop(fresh) { release.await(30, TimeUnit.SECONDS) }
        try {
            fire(context) { list.reload() }
            await { list.model.entries.size == 2 }
            val row = list.model.entries.single { it.displayName == "Fresh" }
            assertTrue(row.locked)
            assertEquals(list.info(row).plain, "Waiting for the world's server to stop...")
        } finally {
            release.countDown()
        }
        await { list.model.entries.none { it.locked } }
        assertEquals(list.model.entries.size, 2)
    }

    /** Another thread probes or takes a world's lock, which may take long: the frames go on. */
    fun `marking the worlds being stopped waits for no lock`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val fresh = store.create(SingleplayerWorld(name = "Fresh"))
        val release = CountDownLatch(1)
        val probing = CountDownLatch(1)
        list.flows.stop(fresh) { release.await(60, TimeUnit.SECONDS) }
        val probe = Thread {
            WorldLock.unlessHeld(store.directory(fresh) / "other", Unit) {
                probing.countDown()
                release.await(60, TimeUnit.SECONDS)
            }
        }.apply { start() }
        try {
            assertTrue(probing.await(30, TimeUnit.SECONDS))
            val drawn = CompletableFuture<Unit>()
            context.queue += {
                list.reload()
                context.afterFrame += { drawn.complete(Unit) }
            }
            drawn.get(10, TimeUnit.SECONDS)
        } finally {
            release.countDown()
            probe.join()
        }
        await { list.model.entries.size == 2 && list.model.entries.none { it.locked } }
    }

    fun `a start cancelled after its result was queued neither joins nor shows the failure`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        var joined = false
        for (failure in listOf(false, true)) {
            val worker = CompletableFuture<Thread>()
            val starting = StartingWorldScreen(gui, alpha, store, account = OfflineAccount("Player", null), flows = list.flows, launch = {
                worker.complete(Thread.currentThread())
                if (failure) error("late failure")
                SingleplayerEndpoint("127.0.0.1", 1)
            }) { joined = true }
            fire(context) {
                gui.gui.push(starting)
                worker.get(30, TimeUnit.SECONDS).join(30000)
                buttons(starting).single().onSubmit()
            }
            awaitFrames(context, 3)
            assertTrue(screen<SelectWorldScreen>(gui) === list)
            assertFalse(joined)
            assertNull(CLI.session)
        }
    }

    fun `a failed handoff leaves its session attached nowhere`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        var session: PlaySession? = null
        val starting = StartingWorldScreen(gui, alpha, store, account = OfflineAccount("Player", null), flows = list.flows, launch = { SingleplayerEndpoint("127.0.0.1", 1) }) {
            session = it
            error("handoff failed")
        }
        fire(context) { gui.gui.push(starting) }
        await { session != null && screen<StartingWorldScreen>(gui) == null }
        assertNull(CLI.session)
        assertNull(SingleplayerSessions.manager(session!!))
    }

    /** Statement 41 step 7 is the open flow's; a created world's start has no data pack branch (ui/world-create 79 and 83). */
    fun `failing data packs offer safe mode when opening a world, not when creating one`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val crash = CrashReport(alpha.id, "Server", CrashKind.DATA_PACKS, 1, Duration.ZERO, Instant.fromEpochMilliseconds(0), store.saves / "crash.log", null, emptyList())
        for (open in listOf(false, true)) {
            fire(context) { gui.gui.push(StartingWorldScreen(gui, alpha, store, account = OfflineAccount("Player", null), flows = list.flows, open = open, launch = { throw SingleplayerCrashException(crash) })) }
            if (open) await { screen<DataPackFailureScreen>(gui) != null } else await { screen<DisconnectedScreen>(gui) != null }
            assertEquals(screen<DataPackFailureScreen>(gui) != null, open)
            fire(context) {
                gui.gui.clear()
                gui.gui.push(list)
            }
            await { screen<SelectWorldScreen>(gui) === list }
        }
    }

    fun `accepting the server download shows the next screen without the list in between`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        val next = WorldMessageScreen(gui, TextComponent("next"))
        fire(context) {
            list.reloadOnReturn = true
            ServerDownloadScreen.open(gui) { gui.gui.push(next) }
        }
        val consent = screen<ServerDownloadScreen>(gui)!!
        fire(context) { buttons(consent)[1].onSubmit() }
        assertTrue(screen<WorldMessageScreen>(gui) === next)
        assertNull(gui.gui.find(consent))
        assertTrue(list.reloadOnReturn)
        assertTrue(ServerDownloadScreen.accepted)
    }

    fun `a world folder without a profile entry is listed`() = run { context, gui, store ->
        level(Files.createDirectories(store.saveFolder(SingleplayerWorld(directory = "Lost"))), "Castle", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        assertEquals(list.model.entries.map { it.displayName }, listOf("Castle"))
    }

    fun `playing without an account opens the accounts screen`() = run { context, gui, store ->
        gui.environment.profiles.account.selected = null
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        fire(context) { list.open(list.model.entries.single()) }
        await { screen<AccountsScreen>(gui) != null || screen<ServerDownloadScreen>(gui) != null }
        assertNotNull(screen<AccountsScreen>(gui))
        assertFalse(clientLocked(store, alpha))
        fire(context) { gui.gui.popOrPause() }
        await { screen<SelectWorldScreen>(gui) === list }
    }

    fun `creating a world without an account asks for one before anything is written`() = run { context, gui, store ->
        gui.environment.profiles.account.selected = null
        world(store, "Alpha", 100)
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        fire(context) { list.create.submit() }
        await { screen<CreateWorldScreen>(gui) != null }
        val create = screen<CreateWorldScreen>(gui)!!
        fire(context) {
            create.state.name = "Beta"
            create.create()
        }
        await { screen<AccountsScreen>(gui) != null || store.worlds.size > 1 }
        assertNotNull(screen<AccountsScreen>(gui))
        assertEquals(store.worlds.map { it.name }, listOf("Alpha"))
        fire(context) { gui.gui.pop() }
        await { screen<CreateWorldScreen>(gui) === create }
        assertEquals(create.state.name, "Beta")
        assertEquals(Files.list(store.directory(store.worlds.single()).parent).use { it.toList() }.size, 1)
        gui.environment.profiles.account.apply { selected = entries.values.first() }
        fire(context) { create.create() }
        await { store.worlds.any { it.name == "Beta" } }
    }

    /** data/resource-packs 70: leaving the open before the world was joined removes the world's pack. */
    fun `declining the server download drops the world pack`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha)
        Files.write(Files.createDirectories(store.saveFolder(alpha) / "resourcepacks") / "resources.zip", byteArrayOf(1, 2, 3))
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        fire(context) { list.open(list.model.entries.single()) }
        await { screen<ServerDownloadScreen>(gui) != null || screen<ConfirmScreen>(gui) != null }
        screen<ConfirmScreen>(gui)?.let { failure -> fire(context) { failure.yesButton.onSubmit() } }
        await { screen<ServerDownloadScreen>(gui) != null }
        assertTrue(PackService.server.world)
        fire(context) { gui.gui.popOrPause() }
        await { screen<SelectWorldScreen>(gui) === list }
        val drained = CountDownLatch(1)
        PackService.run { drained.countDown() }
        assertTrue(drained.await(30, TimeUnit.SECONDS))
        assertFalse(PackService.server.world)
        assertTrue(PackService.manager.entries.isEmpty())
    }

    /** Statement 19: only the summaries of the latest load are shown. */
    fun `a superseded summary load is never shown`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        val loads = AtomicInteger()
        val stale = CompletableFuture<Thread>()
        val releaseStale = CountDownLatch(1)
        val releaseLatest = CountDownLatch(1)
        val list = open(context, gui, SelectWorldScreen(gui, store) {
            when (loads.incrementAndGet()) {
                2 -> {
                    stale.complete(Thread.currentThread())
                    releaseStale.await(30, TimeUnit.SECONDS)
                    emptyList()
                }
                3 -> {
                    releaseLatest.await(30, TimeUnit.SECONDS)
                    it.summaries()
                }
                else -> it.summaries()
            }
        })
        await { !list.model.loading }
        fire(context) { list.reload() }
        val thread = stale.get(30, TimeUnit.SECONDS)
        fire(context) { list.reload() }
        releaseStale.countDown()
        thread.join(30000)
        awaitFrames(context, 3)
        assertTrue(screen<SelectWorldScreen>(gui) === list)
        assertEquals(list.model.entries.map { it.folder }, listOf("Alpha"))
        releaseLatest.countDown()
        await { loads.get() == 3 }
        awaitFrames(context, 3)
        assertTrue(screen<SelectWorldScreen>(gui) === list)
    }

    fun `quick play singleplayer opens a save folder without a profile entry`() = run { context, gui, store ->
        val folder = SingleplayerWorld(directory = "World")
        level(Files.createDirectories(store.saveFolder(folder)), "World", 100)
        worldGen(store, folder)
        fire(context) { QuickPlayJoin.singleplayer(gui, folder.directoryName, store) }
        val download = awaitScreen<ServerDownloadScreen>(gui, *openFailures)
        assertTrue(screen<ServerDownloadScreen>(gui) === download)
        fire(context) { download.onEscape() }
        await { screen<TitleScreen>(gui) != null }
        assertNull(screen<DisconnectedScreen>(gui))
        assertEquals(store.worlds.map { it.directoryName }, listOf("World")) // the start keeps its state in the entry
    }

    fun `quick play singleplayer chooses the most recently played save`() = run { context, gui, store ->
        worldGen(store, world(store, "A", 100))
        worldGen(store, world(store, "B", 200))
        fire(context) { QuickPlayJoin.singleplayer(gui, "", store) }
        val consent = awaitScreen<ServerDownloadScreen>(gui, *openFailures)
        assertTrue(screen<ServerDownloadScreen>(gui) === consent)
        var chosen: String? = null
        fire(context) {
            buttons(consent)[1].onSubmit()
            val starting = screen<StartingWorldScreen>(gui)
            if (starting != null) {
                val field = StartingWorldScreen::class.java.getDeclaredField("world").apply { isAccessible = true }
                chosen = (field.get(starting) as SingleplayerWorld).directoryName
                buttons(starting).single().onSubmit()
            }
        }
        assertEquals("B", chosen)
        await { screen<TitleScreen>(gui) != null }
        assertNull(screen<DisconnectedScreen>(gui))
    }

    fun `a title flow screen whose escape only pops keeps the title screen`() = run { context, gui, store ->
        val flows = WorldFlows(gui, store)
        val popping = PoppingScreen(gui)
        fire(context) {
            val host = WorldFlows::class.java.getDeclaredField("host").apply { isAccessible = true }.get(flows)
            host.javaClass.getMethod("show", LayoutedElement::class.java).apply { isAccessible = true }.invoke(host, popping)
        }
        assertTrue(screen<PoppingScreen>(gui) === popping)
        assertEquals(gui.gui.screens.size, 2)
        assertTrue(gui.gui.screens.last() is TitleScreen)
        fire(context) { gui.gui.popOrPause() }
        assertNull(screen<PoppingScreen>(gui))
        assertNotNull(screen<TitleScreen>(gui))
        assertEquals(gui.gui.screens.size, 1)
    }

    fun `quick play singleplayer opening failure opens the title screen`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val previousAccount = gui.environment.profiles.account.selected
        val previousEula = OtherProfileManager.selected.singleplayer.eula
        try {
            gui.environment.profiles.account.selected = OfflineAccount("Player", null)
            OtherProfileManager.selected.singleplayer.eula = true
            store.lock(alpha).use {
                fire(context) { QuickPlayJoin.singleplayer(gui, alpha.directoryName, store) }
                val failure = text(context, "selectWorld.access_failure")
                await { gui.toasts?.showing?.filterIsInstance<ToastsElement.SystemToast>()?.any { it.title.message == failure && it.message?.message == "Alpha" } == true }
                fire(context) { }
                awaitScreen<TitleScreen>(gui, ServerDownloadScreen::class, *openFailures)
                assertEquals(gui.gui.screens.size, 1)
                assertNull(screen<DisconnectedScreen>(gui))
            }
        } finally {
            gui.environment.profiles.account.selected = previousAccount
            OtherProfileManager.selected.singleplayer.eula = previousEula
        }
    }

    fun `quick play singleplayer runs the world opening checks`() = run { context, gui, store ->
        val incompatible = store.create(SingleplayerWorld(name = "Incompatible"))
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to mapOf("version" to 19133, "DataVersion" to 5136, "LevelName" to "Incompatible", "Version" to mapOf("Name" to "26.4", "Id" to 5136, "Series" to "foo"))), false, true)
        GZIPOutputStream(Files.newOutputStream(Files.createDirectories(store.saveFolder(incompatible)) / WorldFiles.LEVEL)).use { it.write(buffer.toArray()) }
        fire(context) { QuickPlayJoin.singleplayer(gui, incompatible.directoryName, store) }
        val alert = awaitScreen<WorldAlertScreen>(gui, ServerDownloadScreen::class, *openFailures)
        assertEquals(alert.title.message, text(context, "selectWorld.incompatible.title"))
        assertEquals(alert.message.message, ScreenText.tr(context, "selectWorld.incompatible.description", "26.4").message)
        fire(context) { alert.button.onSubmit() }
        await { screen<TitleScreen>(gui) != null }

        val downgrade = world(store, "Downgrade", 100)
        val old = OutByteBuffer()
        old.writeNBT(mapOf("Data" to mapOf("version" to 19133, "DataVersion" to 5136, "LevelName" to "Downgrade", "Version" to mapOf("Name" to "26.4", "Id" to 5137, "Series" to "main"))), false, true)
        GZIPOutputStream(Files.newOutputStream(store.saveFolder(downgrade) / WorldFiles.LEVEL)).use { it.write(old.toArray()) }
        fire(context) { QuickPlayJoin.singleplayer(gui, downgrade.directoryName, store) }
        val backup = awaitScreen<BackupConfirmScreen>(gui, ServerDownloadScreen::class, *openFailures)
        assertEquals(backup.title.message, text(context, "selectWorld.backupQuestion.downgrade"))
        fire(context) { backup.onEscape() }
        await { screen<TitleScreen>(gui) != null }

        val customized = world(store, "Customized", 100)
        worldGen(store, customized, mapOf("seed" to 1L, "legacy_custom_options" to "x", "dimensions" to dimensions("minecraft:overworld")))
        fire(context) { QuickPlayJoin.singleplayer(gui, customized.directoryName, store) }
        val warning = awaitScreen<BackupConfirmScreen>(gui, ServerDownloadScreen::class, *openFailures)
        assertEquals(warning.title.message, text(context, "selectWorld.backupQuestion.customized"))
        fire(context) { warning.onEscape() }
        await { screen<TitleScreen>(gui) != null }

        val packed = world(store, "Packed", 100)
        worldGen(store, packed)
        Files.write(Files.createDirectories(store.saveFolder(packed) / "resourcepacks") / "resources.zip", byteArrayOf(1, 2, 3))
        fire(context) { QuickPlayJoin.singleplayer(gui, packed.directoryName, store) }
        val pack = awaitScreen<ConfirmScreen>(gui, ServerDownloadScreen::class, *openFailures)
        assertEquals(pack.title.message, text(context, "multiplayer.texturePrompt.failure.line1"))
        assertEquals(pack.message.chatComponent.message, text(context, "multiplayer.texturePrompt.failure.line2"))
        fire(context) { pack.noButton.onSubmit() }
        await { screen<TitleScreen>(gui) != null }
        await { !PackService.server.world }
        assertFalse(PackService.server.world)
    }

    fun `an empty version name reads as unknown`() = run { context, gui, store ->
        val incompatible = world(store, "Incompatible", 200, series = "foo", versionName = "")
        val downgrade = world(store, "Downgrade", 100, versionId = 5137, versionName = "")
        val unknown = text(context, "selectWorld.versionUnknown")
        val list = open(context, gui, SelectWorldScreen(gui, store))
        await { !list.model.loading }
        assertEquals(list.info(list.model.entries.first()).message, ScreenText.tr(context, "selectWorld.incompatible.info", unknown).message)

        fire(context) { QuickPlayJoin.singleplayer(gui, incompatible.directoryName, store) }
        val alert = awaitScreen<WorldAlertScreen>(gui, ServerDownloadScreen::class, *openFailures)
        assertEquals(alert.message.message, ScreenText.tr(context, "selectWorld.incompatible.description", unknown).message)
        fire(context) { alert.button.onSubmit() }
        await { screen<TitleScreen>(gui) != null }

        fire(context) { QuickPlayJoin.singleplayer(gui, downgrade.directoryName, store) }
        val backup = awaitScreen<BackupConfirmScreen>(gui, ServerDownloadScreen::class, *openFailures)
        assertEquals(backup.message.message, ScreenText.tr(context, "selectWorld.backupWarning.downgrade", unknown, "26.4").message)
    }

    fun `quick play log records the world level name`() = run { context, gui, store ->
        val alpha = world(store, "Profile Name", 100)
        level(store.saveFolder(alpha), "Level Name", 100)
        val previous = QuickPlayLog.world
        var data: QuickPlayLog.WorldData? = null
        try {
            fire(context) {
                gui.gui.push(StartingWorldScreen(gui, alpha, store, account = OfflineAccount("Player", null), launch = { SingleplayerEndpoint("127.0.0.1", 1) }) {
                    data = QuickPlayLog.world
                    error("stop")
                })
            }
            await { data != null && screen<StartingWorldScreen>(gui) == null }
            assertEquals(data, QuickPlayLog.WorldData(QuickPlayLog.Type.SINGLEPLAYER, alpha.directoryName, "Level Name"))
        } finally {
            QuickPlayLog.world = previous
        }
    }

    fun `world entry lines draw with a shadow`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        awaitFrames(context, 2)
        val chars = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }.chars
        for ((top, shadow) in listOf(54 to 0x3F3F3F, 65 to 0x202020, 74 to 0x202020)) {
            val band = chars.filter { it.start.x >= 115.0f && it.start.y >= top && it.start.y < top + 9 }
            assertTrue(band.any { it.tint.rgb == shadow }, "no shadow at line top $top: $band")
        }
    }

    fun `hover tooltips and hand follow a search refill under a still pointer`() = run { context, gui, store ->
        world(store, "Old", 100, versionId = 5137)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) {
            gui.widgetInput.setType(InputType.MOUSE)
            screen.list.onMouseMove(Vec2f(85, 9), Vec2f(85, 58))
        }
        awaitFrames(context, 2)
        assertTrue(gui.popper.shown.isNotEmpty())
        assertEquals(context.window.cursorShape, CursorShapes.HAND)
        fire(context) { screen.search.value = "zzz" }
        awaitFrames(context, 2)
        assertTrue(screen.model.entries.isEmpty())
        assertFalse(screen.list.canFocus)
        assertTrue(screen.narratables().any { it.element === screen.list })
        assertTrue(gui.popper.shown.isEmpty())
        assertEquals(context.window.cursorShape, CursorShapes.ARROW)
    }

    fun `a cut off line tooltip hides when a search refill leaves no row under the pointer`() = run { context, gui, store ->
        world(store, "W".repeat(60), 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) {
            gui.widgetInput.setType(InputType.MOUSE)
            screen.list.onMouseMove(Vec2f(120, 9), Vec2f(120, 58))
        }
        awaitFrames(context, 2)
        assertTrue(gui.popper.shown.isNotEmpty())
        fire(context) { screen.search.value = "zzz" }
        awaitFrames(context, 2)
        assertTrue(gui.popper.shown.isEmpty())
    }

    fun `hover tooltips and hand follow the wheel under a still pointer`() = run { context, gui, store ->
        world(store, "Top", 500)
        world(store, "Old", 400, series = "foo")
        world(store, "Three", 300)
        world(store, "Four", 200)
        world(store, "Five", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        val position = Vec2f(85, 9)
        fire(context) {
            gui.widgetInput.setType(InputType.MOUSE)
            screen.list.onMouseMove(position, Vec2f(85, 58))
        }
        awaitFrames(context, 2)
        assertEquals(screen.list.hoveredRow, 0)
        assertTrue(gui.popper.shown.isEmpty())
        assertEquals(context.window.cursorShape, CursorShapes.HAND)
        fire(context) { screen.list.onScroll(position, Vec2f(0.0f, -2.0f)) }
        awaitFrames(context, 2)
        assertEquals(screen.model.scroll, 36.0)
        assertEquals(screen.list.hoveredRow, 1)
        assertTrue(gui.popper.shown.isNotEmpty())
        assertEquals(context.window.cursorShape, CursorShapes.ARROW)
    }

    fun `the scroll bar drags and shows its cursor`() = run { context, gui, store ->
        for (index in 0 until 5) world(store, "W$index", (500 - index * 100).toLong())
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        awaitFrames(context, 2)
        val over = Vec2f(356, 59)
        fire(context) {
            gui.widgetInput.setType(InputType.MOUSE)
            screen.onMouseMove(over, over)
        }
        awaitFrames(context, 2)
        assertEquals(context.window.cursorShape, CursorShapes.HAND)
        fire(context) { screen.onMouseAction(over, MouseButtons.LEFT, MouseActions.PRESS, 1) }
        awaitFrames(context, 1)
        assertEquals(context.window.cursorShape, CursorShapes.VERTICAL_RESIZE)
        fire(context) { screen.onMouseMove(Vec2f(356, 69), Vec2f(356, 69)) }
        assertEquals(screen.model.scroll, 530.0 / 38.0, 1e-6)
        fire(context) { screen.onMouseMove(Vec2f(396, 1000), Vec2f(396, 1000)) }
        assertEquals(screen.model.scroll, 53.0)
        fire(context) { screen.onMouseAction(Vec2f(396, 1000), MouseButtons.LEFT, MouseActions.RELEASE, 1) }
        awaitFrames(context, 2)
        assertEquals(context.window.cursorShape, CursorShapes.ARROW)
        fire(context) { screen.onMouseMove(over, over) }
        awaitFrames(context, 2)
        assertEquals(screen.model.scroll, 53.0)
        assertEquals(context.window.cursorShape, CursorShapes.HAND)
    }

    fun `clicking beside the rows keeps focus and selection`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) {
            gui.widgetInput.setType(InputType.MOUSE)
            screen.onMouseAction(Vec2f(10, 70), MouseButtons.LEFT, MouseActions.PRESS, 1)
            screen.onMouseAction(Vec2f(10, 70), MouseButtons.LEFT, MouseActions.RELEASE, 1)
        }
        assertTrue(screen.focusedElement === screen.search)
        assertNull(screen.model.selected)
        fire(context) {
            screen.onMouseAction(Vec2f(150, 70), MouseButtons.LEFT, MouseActions.PRESS, 1)
            screen.onMouseAction(Vec2f(150, 70), MouseButtons.LEFT, MouseActions.RELEASE, 1)
        }
        assertTrue(screen.focusedElement === screen.list)
        assertEquals(screen.model.selected?.folder, "Alpha")
    }

    fun `search and name boxes start in edit mode after arrow navigation`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        val screen = SelectWorldScreen(gui, store)
        fire(context) {
            gui.widgetInput.setType(InputType.KEYBOARD_ARROW)
            gui.gui.push(screen)
        }
        awaitFrames(context, 2)
        await { !screen.model.loading }
        fire(context) { screen.search.onCharPress('a'.code) }
        assertEquals(screen.search.value, "a")
        fire(context) {
            screen.search.value = ""
            gui.widgetInput.setType(InputType.KEYBOARD_ARROW)
            screen.flows.edit(screen.model.entries.single())
        }
        await { screen<EditWorldScreen>(gui) != null }
        awaitFrames(context, 2)
        val edit = screen<EditWorldScreen>(gui)!!
        fire(context) { edit.name.onCharPress('b'.code) }
        assertEquals(edit.name.value, "Alphab")
    }

    private fun fire(context: RenderContext, action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private inline fun <reified T> screen(guiRenderer: GUIRenderer): T? {
        return (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T
    }

    private fun await(condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (!condition()) {
            if (timeout.hasPassedNow()) throw AssertionError("Timed out")
            Thread.sleep(10)
        }
    }

    /**
     * Waits until [T] is the current screen and returns it; fails at once when one of [failures] becomes current instead.
     * Screens a flow passes through (like the title screen a world flow shows its screens over) are waited past.
     */
    private inline fun <reified T : Any> awaitScreen(guiRenderer: GUIRenderer, vararg failures: KClass<*>): T {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (true) {
            val current = (guiRenderer.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout
            if (current is T) return current
            if (current != null && failures.any { it.isInstance(current) }) throw AssertionError("Expected ${T::class.simpleName}, but ${current::class.simpleName} opened")
            if (timeout.hasPassedNow()) throw AssertionError("Timed out waiting for ${T::class.simpleName}, current screen: ${current?.let { it::class.simpleName }}")
            Thread.sleep(10)
        }
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        await { context.renderStats.totalFrames >= start + frames }
    }

    private fun text(context: RenderContext, key: String) = ScreenText.tr(context, key).message

    fun `world list narrates the selected row with position and focused usage`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        world(store, "Beta", 200)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading && screen.model.entries.size == 2 }
        fire(context) { screen.model.select(screen.model.entries[0]); screen.focus(screen.list) }
        val entry = screen.narratables().first { it.element === screen.list }
        val collector = NarrationCollector()
        collector.update(NarrationTriggers.SYSTEM, { key, data -> ScreenText.tr(context, key, *data).message }) { entry.narrate(it) }
        val text = collector.collect(true)
        assertTrue(text.contains(ScreenText.tr(context, "narrator.position.list", 1, 2).message))
        assertTrue(text.contains(ScreenText.tr(context, "narration.selection.usage").message))
    }

    fun `world list refills speak at once and real navigation only in the delayed keyboard pass`() = run { context, gui, store ->
        world(store, "Alpha", 100)
        world(store, "Beta", 200)
        val said = CopyOnWriteArrayList<String>()
        val narrator = Narrator(object : NarratorBackend {
            override val active = true
            override fun say(text: String, interrupt: Boolean, volume: Float) {
                said += text
            }

            override fun clear() = Unit
        }, { NarratorModes.ALL })
        GUIManager::class.java.getDeclaredField("narration\$delegate").apply { isAccessible = true }.set(gui.gui, lazyOf(ScreenNarrator(narrator)))
        val release = CountDownLatch(1)
        val screen = open(context, gui, SelectWorldScreen(gui, store) { release.await(); it.summaries() })
        fire(context) {
            gui.widgetInput.setType(InputType.MOUSE)
            val row = Vec2f(screen.list.size.x / 2 - WorldListSpec.ROW_WIDTH / 2 + 20, WorldListSpec.rowTop(0, 0.0) + 5.0f)
            screen.list.onMouseMove(row, row)
        }
        awaitFrames(context, 2)
        val beforeLoad = said.size
        release.countDown()
        await { !screen.model.loading && screen.model.entries.size == 2 }
        awaitFrames(context, 1)
        assertTrue(said.drop(beforeLoad).any { "Alpha" in it || "Beta" in it }, "the summaries' refill spoke the hovered row without any input: $said")

        fun spoken(action: () -> Unit): Int {
            val count = AtomicInteger(-1)
            fire(context) {
                val before = said.size
                action()
                count.set(said.size - before)
            }
            await { count.get() >= 0 }
            return count.get()
        }
        assertEquals(spoken { screen.model.select(screen.model.entries[1]); screen.focus(screen.list); screen.changed() }, 0)
        assertTrue(spoken { screen.focus(screen.search); screen.search.value = "alp" } > 0, "a search refill speaks at once")

        assertTrue(spoken { screen.search.value = "" } > 0)
        assertEquals(spoken { gui.widgetInput.setType(InputType.KEYBOARD_ARROW); screen.focus(screen.list) }, 0)
        val before = said.size
        val pressed = System.nanoTime()
        assertEquals(spoken { gui.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS); gui.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.RELEASE) }, 0, "navigation speaks nothing at once")
        await { said.size > before }
        assertTrue(System.nanoTime() - pressed >= 150_000_000L, "navigation spoke in the keyboard pass 200 ms after the key")
    }

    /** A server runtime that can not be resolved once [release] opens, so the optimizer shows until then and fails without a download. */
    private class BlockingRuntime : SingleplayerRuntime {
        val release = CountDownLatch(1)
        override fun resolve(gameVersion: String): RuntimeManifest {
            release.await(30, TimeUnit.SECONDS)
            throw IOException("No runtime for $gameVersion")
        }

        override fun install(manifest: RuntimeManifest, progress: (OwnText) -> Unit): InstalledRuntime = throw UnsupportedOperationException()
        override fun server(directory: Path, config: ServerConfig, runtime: InstalledRuntime): ServerHandle = throw UnsupportedOperationException()
    }

    /** A server runtime that can not be resolved, so a start fails once the world is locked. */
    private object FailingRuntime : SingleplayerRuntime {
        override fun resolve(gameVersion: String): RuntimeManifest = throw IOException("No runtime for $gameVersion")
        override fun install(manifest: RuntimeManifest, progress: (OwnText) -> Unit): InstalledRuntime = throw UnsupportedOperationException()
        override fun server(directory: Path, config: ServerConfig, runtime: InstalledRuntime): ServerHandle = throw UnsupportedOperationException()
    }

    private class PoppingScreen(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
        override fun layout(width: Int, height: Int) = Unit
    }
}
