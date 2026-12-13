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
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.BackupConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.CreateWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.DataPackFailureScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.EditWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.RecoveryScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldAlertScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SelectWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.StartingWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.UpgradeWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldErrorScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldFlows
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldMessageScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldWaitingScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.SingleplayerProfileManager
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldGenSettings
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.WorldSummary
import org.libreblock.singleplayer.process.WorldUpgrade
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import kotlin.io.path.div
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The Select World flows of spec ui/world-list on a 427 by 240 GUI. */
@Test(groups = ["rendering"], singleThreaded = true)
class WorldListScreenTest {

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
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val guiRenderer = client.context.renderer[GUIRenderer]!!
            awaitFrames(client.context, 2)
            assertEquals(guiRenderer.scaledSize, Vec2f(427, 240))
            test(client.context, guiRenderer, store)
        } finally {
            client.stop()
            ProfileOptions.path = previousPath
            ProfileOptions.saving = previousSaving
            config.toFile().deleteRecursively()
            data.toFile().deleteRecursively()
        }
    }

    private fun world(store: WorldStore, name: String, lastPlayed: Long, gameType: Int = 0, allowCommands: Boolean = false): SingleplayerWorld {
        val world = store.create(SingleplayerWorld(name = name, allowCommands = allowCommands))
        val save = Files.createDirectories(store.saveFolder(world))
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to mapOf("version" to 19133, "DataVersion" to 5136, "LevelName" to name, "LastPlayed" to lastPlayed, "GameType" to gameType, "Version" to mapOf("Name" to "26.4", "Id" to 5136, "Series" to "main"))), false, true)
        GZIPOutputStream(Files.newOutputStream(save / WorldFiles.LEVEL)).use { it.write(buffer.toArray()) }
        return world
    }

    /** The world generation settings file of other/gaps-12 statement 14. */
    private fun worldGen(store: WorldStore, world: SingleplayerWorld, data: Map<String, Any>) {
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

    fun `deleting a world held by another holder of its lock deletes nothing`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        val summary: WorldSummary = screen.model.entries.single()
        store.lock(alpha).use {
            fire(context) { screen.flows.delete(summary) }
            await { screen<ConfirmScreen>(gui) != null }
            fire(context) { screen<ConfirmScreen>(gui)!!.yesButton.onSubmit() }
            await { screen<SelectWorldScreen>(gui) === screen }
        }
        assertTrue(Files.exists(store.saveFolder(alpha) / WorldFiles.LEVEL))
        assertNotNull(store.get(alpha.id))
    }

    fun `editing a world whose folder vanished stays on the data read message`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        store.directory(alpha).toFile().deleteRecursively()
        fire(context) { screen.flows.edit(screen.model.entries.single()) }
        awaitFrames(context, 4)
        assertNotNull(screen<WorldMessageScreen>(gui))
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

    fun `playing a world without an overworld fails the data pack step, also in safe mode`() = run { context, gui, store ->
        val alpha = world(store, "Alpha", 100)
        worldGen(store, alpha, mapOf("seed" to 1L, "dimensions" to dimensions("minecraft:the_nether")))
        val screen = open(context, gui, SelectWorldScreen(gui, store))
        await { !screen.model.loading }
        fire(context) { screen.open(screen.model.entries.single()) }
        await { screen<DataPackFailureScreen>(gui) != null }
        fire(context) { screen<DataPackFailureScreen>(gui)!!.back.onSubmit() }
        await { screen<SelectWorldScreen>(gui) === screen && !screen.model.loading }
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
        val outcomes = mutableListOf<UpgradeWorldScreen.Outcome>()
        fun push(): UpgradeWorldScreen {
            val screen = UpgradeWorldScreen(gui, { upgrade }, { failed }) { outcomes += it }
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

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        await { context.renderStats.totalFrames >= start + frames }
    }

    private fun text(context: RenderContext, key: String) = ScreenText.tr(context, key).message
}
