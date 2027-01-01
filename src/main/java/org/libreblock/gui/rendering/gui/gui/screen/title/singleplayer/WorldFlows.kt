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

import org.libreblock.client.resourcepack.PackService
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.SymlinkWarningScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.singleplayer.CrashKind
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldGenSettings
import org.libreblock.singleplayer.WorldRecreation
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.WorldSummary
import org.libreblock.singleplayer.creation.GenerationRepair
import java.io.IOException
import java.nio.file.Path
import java.time.LocalDateTime
import java.util.concurrent.CompletableFuture

internal fun GUIRenderer.worldDiskSpaceToast() {
    val lines = ScreenText.tr(context, CrashKind.DISK_SPACE_TEXT).message.split('\n', limit = 2)
    systemToast(TextComponent(lines.first()), lines.getOrNull(1)?.let { TextComponent(it) })
}

private interface Host {
    fun show(screen: LayoutedElement)
    fun back(reload: Boolean)
    fun reloadOnReturn()
    val onFailure: (() -> Unit)?
    val list: SelectWorldScreen? get() = null
}

private class ListHost(override val list: SelectWorldScreen) : Host {
    override fun show(screen: LayoutedElement) = list.show(screen)
    override fun back(reload: Boolean) = list.back(reload)
    override fun reloadOnReturn() { list.reloadOnReturn = true }
    override val onFailure: (() -> Unit)? = null
}

private class TitleHost(private val gui: GUIRenderer) : Host {
    override fun show(screen: LayoutedElement) {
        gui.gui.open(TitleScreen)
        gui.gui.push(screen)
    }

    override fun back(reload: Boolean) {
        gui.gui.open(TitleScreen)
    }

    override fun reloadOnReturn() = Unit
    override val onFailure: (() -> Unit)? = { gui.gui.open(TitleScreen) }
}

/** The world flows shared by the world list and quick play: open, edit, delete, re-create, backup and recovery. */
class WorldFlows private constructor(
    private val gui: GUIRenderer,
    private val store: WorldStore,
    private val host: Host,
) {
    constructor(list: SelectWorldScreen) : this(list.guiRenderer, list.store, ListHost(list))

    constructor(gui: GUIRenderer, store: WorldStore) : this(gui, store, TitleHost(gui))

    /** The folders of this store's worlds that left starts and optimizations are still stopping, each with the end of its stops. */
    val stopping: Map<Path, CompletableFuture<*>> get() = synchronized(STOPS) { STOPS.filterKeys { it.startsWith(store.root) }.mapValues { it.value.ended } }

    fun tr(key: String, vararg data: Any?): ChatComponent = ScreenText.tr(gui.context, key, *data)

    /** Runs [action] on the render thread after the current frame, so a message screen shown before is drawn first. */
    private fun later(action: () -> Unit) {
        gui.context.queue += action
    }

    private fun background(name: String, action: () -> Unit) = Thread(action, name).apply {
        isDaemon = true
        start()
    }

    fun stop(world: SingleplayerWorld, action: () -> Unit) {
        val directory = store.saveFolder(world)
        val stop = synchronized(STOPS) { STOPS.getOrPut(directory, ::Stop).also { it.running++ } }
        background("singleplayer-stop") {
            try {
                action()
            } finally {
                val last = synchronized(STOPS) { (--stop.running == 0).also { if (it) STOPS.remove(directory) } }
                if (last) stop.ended.complete(Unit)
            }
        }
    }

    fun toTitle() {
        gui.context.rendering.client?.backToTitle() ?: gui.gui.open(TitleScreen)
    }

    private fun toast(key: String, folder: String) = gui.systemToast(tr(key), TextComponent(folder))

    private fun message(key: String) = host.show(WorldMessageScreen(gui, tr(key)))

    private val account get() = gui.environment.account ?: gui.environment.profiles.account.selected

    /** Without an account the accounts screen opens over the creation screen, before the world has a folder. */
    private fun hasAccount(): Boolean {
        if (account != null) return true
        AccountsScreen.open(gui)
        return false
    }

    /** Statements 19 and 28; the creation screen is part 2 (spec ui/world-create), whose new world starts at once (its statement 83). */
    fun create(toTitle: Boolean = false, recreation: WorldRecreation? = null) {
        host.show(WorldMessageScreen(gui, tr("createWorld.preparing")))
        later {
            host.show(CreateWorldScreen(gui, store, recreation, { world -> start(world, open = false) }, ::hasAccount) { if (toTitle) toTitle() else host.back(true) })
        }
    }

    /** Statements 30 and 31. */
    fun delete(summary: WorldSummary) {
        host.show(ConfirmScreen(gui, tr("selectWorld.deleteQuestion"), tr("selectWorld.deleteWarning", summary.displayName), tr("selectWorld.deleteButton"), tr("gui.cancel")) { yes ->
            if (yes && summary.world?.let { store.delete(it) } != true) toast("selectWorld.delete_failure", summary.folder)
            host.back(true)
        })
    }

    /** A listed world the server has not saved yet keeps its save uncreated. */
    private fun access(summary: WorldSummary, world: SingleplayerWorld): WorldStore.Access? = try {
        store.access(world, create = !summary.fresh)
    } catch (_: Exception) {
        null
    }

    /** Read under the locks: a listed world still unsaved skips it, one saved since is read like any other. */
    private fun level(summary: WorldSummary, access: WorldStore.Access): WorldSummary? = if (summary.fresh && !access.saved) summary else try {
        WorldFiles.parse(WorldFiles.read(access.save.resolve(WorldFiles.LEVEL)), summary.copy(fresh = false))
    } catch (_: Exception) {
        null
    }

    /** Whether [world]'s save holds a rejected link; null when traversing it fails. */
    private fun rejectedLink(world: SingleplayerWorld): Boolean? = try {
        store.rejectedLink(world) != null
    } catch (_: IOException) {
        null
    }

    fun edit(summary: WorldSummary) {
        val world = summary.world ?: return
        val screen = host.list ?: return
        message("selectWorld.data_read")
        later {
            val link = rejectedLink(world)
            if (link == true) return@later host.show(SymlinkWarningScreen(gui, "world") { host.back(false) })
            val access = if (link == false) access(summary, world) else null
            val level = access?.let { level(summary, it) }
            if (access == null || level == null) {
                access?.close()
                toast("selectWorld.access_failure", summary.folder)
                host.back(true)
                return@later
            }
            host.show(EditWorldScreen(gui, screen, level, world, access))
        }
    }

    /** Statement 45: the waiting screen, the zip in the background, then a toast; [then] gets whether it succeeded. */
    fun backup(access: WorldStore.Access, folder: String, then: (Boolean) -> Unit) {
        host.show(WorldWaitingScreen(gui, tr("selectWorld.waitingForBackup.title"), tr("selectWorld.waitingForBackup.message")))
        background("world-backup") {
            val result = try {
                Result.success(access.backup())
            } catch (error: Throwable) {
                Result.failure(error)
            }
            later {
                result.onSuccess { gui.systemToast(tr("selectWorld.edit.backupCreated", folder), tr("selectWorld.edit.backupSize", WorldFiles.backupSize(it))) }
                result.onFailure { gui.systemToast(tr("selectWorld.edit.backupFailed"), TextComponent(WorldFiles.backupFailure(it))) }
                then(result.isSuccess)
            }
        }
    }

    /** Statements 38 to 40. */
    fun recreate(summary: WorldSummary) {
        val world = summary.world ?: return
        message("selectWorld.data_read")
        later {
            val link = rejectedLink(world)
            if (link == true) return@later host.show(SymlinkWarningScreen(gui, "world") { host.back(false) })
            val recreation = (if (link == false) access(summary, world) else null)?.use {
                try {
                    if (summary.fresh && !it.saved) WorldRecreation.fresh(world, it.save) { path -> toast("pack.copyFailure", path.toString()) }
                    else WorldRecreation.read(it.save) { path -> toast("pack.copyFailure", path.toString()) }.copy(allowCommands = world.allowCommands)
                } catch (_: Exception) {
                    null
                }
            }
            if (recreation == null) return@later host.show(WorldAlertScreen(gui, tr("selectWorld.recreate.error.title"), tr("selectWorld.recreate.error.text"), tr("gui.back"), toTitle = ::toTitle) { host.back(false) })
            if (!recreation.customized) return@later create(recreation = recreation)
            host.show(ConfirmScreen(gui, tr("selectWorld.recreate.customized.title"), tr("selectWorld.recreate.customized.text"), tr("gui.proceed"), tr("gui.cancel")) { proceed ->
                if (proceed) create(recreation = recreation) else {
                    recreation.dataPacks?.toFile()?.deleteRecursively()
                    host.back(false)
                }
            })
        }
    }

    /** Statement 41 steps 1 and 2. */
    fun open(summary: WorldSummary) {
        val world = summary.world ?: return
        message("selectWorld.data_read")
        later {
            val link = rejectedLink(world)
            if (link == true) return@later host.show(SymlinkWarningScreen(gui, "world") { toTitle() })
            val access = if (link == false) access(summary, world) else null
            if (access == null) {
                toast("selectWorld.access_failure", summary.folder)
                return@later toTitle()
            }
            read(summary, world, access)
        }
    }

    private fun cancel(lock: WorldStore.Access) {
        lock.close()
        host.back(true)
    }

    /** Statement 41 steps 3 to 5. */
    private fun read(summary: WorldSummary, world: SingleplayerWorld, lock: WorldStore.Access) {
        message("selectWorld.data_read")
        val level = level(summary, lock) ?: return recovery(summary, world, lock)
        val version = level.versionName.ifEmpty { tr(WorldSummary.VERSION_UNKNOWN).message }
        if (!level.compatible) {
            lock.close()
            return host.show(WorldAlertScreen(gui, tr("selectWorld.incompatible.title"), tr("selectWorld.incompatible.description", version), tr("gui.back"), WorldSummary.ERROR, ::toTitle) { host.back(true) })
        }
        val suffix = level.backupStatus.suffix ?: return resources(level, world, lock)
        val downgrade = level.backupStatus == WorldSummary.BackupStatus.DOWNGRADE
        host.show(BackupConfirmScreen(gui, tr("selectWorld.backupQuestion.$suffix"), tr("selectWorld.backupWarning.$suffix", version, WorldSummary.VERSION_NAME), titleColor = if (downgrade) WorldListSpec.DOWNGRADE_TITLE else HudCanvas.WHITE, onCancel = { cancel(lock) }) { backup, _ ->
            if (backup) backup(lock, summary.folder) { resources(level, world, lock) } else resources(level, world, lock)
        })
    }

    /** The server loads the packs. The client checks the saved terrain settings before opening. */
    private fun resources(level: WorldSummary, world: SingleplayerWorld, lock: WorldStore.Access, safeMode: Boolean = false) {
        message("selectWorld.resource_load")
        later {
            if (!owned(level, world, lock)) return@later
            val result = WorldGenSettings.read(lock.save)
            val settings = when (result) {
                is WorldGenSettings.Result.Valid -> result.settings
                is WorldGenSettings.Result.NoOverworld -> return@later if (!safeMode) host.show(DataPackFailureScreen(gui, { resources(level, world, lock, true) }) { cancel(lock) }) else {
                    lock.close()
                    host.show(WorldAlertScreen(gui, tr("datapackFailure.safeMode.failed.title"), tr("datapackFailure.safeMode.failed.description"), tr("gui.back"), toTitle = ::toTitle) { host.back(true) })
                }
                WorldGenSettings.Result.Unreadable -> null
            }
            val open = { repairTerrain: Boolean ->
                experimental(level, world, lock, settings?.legacyCustomOptions != null, WorldGenSettings.experimental(lock.save, settings, level.dataPacks), repairTerrain)
            }
            if (result == WorldGenSettings.Result.Unreadable && !level.fresh && !level.needsUpgrade) {
                confirmTerrain(world, { cancel(lock) }) { if (owned(level, world, lock)) open(true) }
            } else {
                open(false)
            }
        }
    }

    internal fun confirmTerrain(world: SingleplayerWorld, cancel: () -> Unit, proceed: () -> Unit) {
        val message = if (GenerationRepair.restorable(world, store.saveFolder(world), store.backups)) tr("singleplayer.terrain.backup") else tr("singleplayer.terrain.lost")
        host.show(ConfirmScreen(gui, tr("singleplayer.terrain.title"), message, tr("singleplayer.terrain.open"), tr("gui.cancel")) { yes ->
            if (yes) proceed() else cancel()
        })
    }

    /** The client asks for worlds with legacy customized options or [unstable] dimensions and data pack registries. */
    private fun experimental(level: WorldSummary, world: SingleplayerWorld, lock: WorldStore.Access, customized: Boolean, unstable: Boolean, repairTerrain: Boolean) {
        val proceed = { worldPack(level, world, lock, repairTerrain) }
        if (!customized && !unstable) return proceed()
        val suffix = if (customized) "customized" else "experimental"
        host.show(BackupConfirmScreen(gui, tr("selectWorld.backupQuestion.$suffix"), tr("selectWorld.backupWarning.$suffix"), onCancel = { cancel(lock) }) { backup, _ ->
            if (backup) backup(lock, level.folder) { proceed() } else proceed()
        })
    }

    /** Statement 41 step 9: the client applies the world's resource pack itself (spec data/resource-packs 70); the server pushes none. */
    private fun worldPack(level: WorldSummary, world: SingleplayerWorld, lock: WorldStore.Access, repairTerrain: Boolean) {
        if (!owned(level, world, lock)) return
        val file = WorldFiles.worldPack(lock.save) ?: return diskSpace(level, world, lock, repairTerrain)
        PackService.pushWorld(file) { applied ->
            later {
                if (applied) return@later diskSpace(level, world, lock, repairTerrain)
                host.show(ConfirmScreen(gui, tr("multiplayer.texturePrompt.failure.line1"), tr("multiplayer.texturePrompt.failure.line2"), tr("gui.proceed"), tr("gui.cancel")) { proceed ->
                    if (proceed) diskSpace(level, world, lock, repairTerrain) else abandon(lock)
                })
            }
        }
    }

    /** Statement 41 step 10. */
    private fun diskSpace(level: WorldSummary, world: SingleplayerWorld, lock: WorldStore.Access, repairTerrain: Boolean) {
        if (!owned(level, world, lock)) return
        if (!WorldFiles.lowDiskSpace(WorldFiles.usableSpace(lock.save))) return start(world, lock, repairTerrain = repairTerrain)
        val title = ScreenText.styled(tr("selectWorld.warning.lowDiskSpace.title")) { it.setFallbackColor(HudCanvas.argb(WorldSummary.RED)) }
        host.show(ConfirmScreen(gui, title, tr("selectWorld.warning.lowDiskSpace.description"), tr("gui.continue"), tr("gui.back")) { yes ->
            if (!yes) abandon(lock) else if (owned(level, world, lock)) start(world, lock, repairTerrain = repairTerrain)
        })
    }

    /** Before each later open step: a save first written since the read is read again, one held elsewhere fails like the lock. */
    private fun owned(level: WorldSummary, world: SingleplayerWorld, lock: WorldStore.Access): Boolean {
        if (!lock.owns()) {
            abandon()
            lock.close()
            toast("selectWorld.access_failure", level.folder)
            toTitle()
            return false
        }
        if (!level.fresh || !lock.saved) return true
        read(level, world, lock)
        return false
    }

    /** Removes the world's resource pack pushed by step 9, when no world is joined. */
    fun abandon() = PackService.dropWorld()

    private fun abandon(lock: WorldStore.Access) {
        abandon()
        cancel(lock)
    }

    /**
     * Statement 41 step 11: the server takes the lock itself, so the open flow releases it first; [safeMode] starts it with only the built-in data pack.
     * A created world, not [open]ed, has no data pack step (ui/world-create 79 and 83).
     */
    private fun start(world: SingleplayerWorld, lock: WorldStore.Access? = null, safeMode: Boolean = false, open: Boolean = true, repairTerrain: Boolean = false) {
        lock?.close()
        if (account == null) {
            abandon()
            host.back(true)
            return AccountsScreen.open(gui)
        }
        host.back(false)
        host.reloadOnReturn()
        ServerDownloadScreen.open(gui, ::abandon) {
            val manager = host.list?.managers?.invoke(store) ?: SingleplayerManager(store)
            gui.gui.push(StartingWorldScreen(gui, world, store, manager, flows = this, open = open, safeMode = safeMode, onFailure = host.onFailure, repairTerrain = repairTerrain))
        }
    }

    /**
     * Statement 41 step 6 and statement 58: the server upgrades the world at start. A finished upgrade asks whether to join now; the server can
     * not stop an upgrade, so Cancel takes effect once it ended. The server reports neither links nor existing files, so every failure shows the
     * aborted screen with the general message.
     */
    fun upgraded(screen: StartingWorldScreen, outcome: UpgradeWorldScreen.Outcome) {
        when (outcome) {
            UpgradeWorldScreen.Outcome.FINISHED -> screen.over(ConfirmScreen(gui, tr("upgradeWorld.done"), tr("upgradeWorld.joinNow"), tr("gui.yes"), tr("gui.no")) { yes ->
                if (yes) screen.join() else ended(screen, null)
            })

            UpgradeWorldScreen.Outcome.CANCELLED -> ended(screen, WorldAlertScreen(gui, tr("upgradeWorld.canceled.title"), tr("upgradeWorld.canceled.message"), tr("gui.ok"), toTitle = ::toTitle) { host.back(true) })
            UpgradeWorldScreen.Outcome.ABORTED -> ended(screen, aborted())
        }
    }

    /** The aborted screen; Report Bug opens LibreBlock's issue tracker (Open question 4) and returns here. */
    private fun aborted() = ConfirmScreen(gui, tr("upgradeWorld.aborted.title"), tr("upgradeWorld.aborted.message"), tr("gui.back"), tr("upgradeWorld.aborted.reportBug"), onEscape = { host.back(true) }) { back ->
        if (back) host.back(true) else URLConfirmationDialog(gui, BUG_TRACKER, trusted = true).show()
    }

    private fun ended(screen: StartingWorldScreen, next: LayoutedElement?) {
        screen.abort()
        abandon()
        if (next == null) host.back(true) else host.show(next)
    }

    /** Statement 41 step 7 on the server: its data packs failed to load; Safe Mode starts it again with only the built-in data pack. */
    fun dataPacks(world: SingleplayerWorld, safeMode: Boolean) {
        if (safeMode) {
            abandon()
            return host.show(WorldAlertScreen(gui, tr("datapackFailure.safeMode.failed.title"), tr("datapackFailure.safeMode.failed.description"), tr("gui.back"), toTitle = ::toTitle) { host.back(true) })
        }
        host.show(DataPackFailureScreen(gui, { start(world, null, true) }) {
            abandon()
            host.back(true)
        })
    }

    /** Statements 46 to 50. */
    private fun recovery(summary: WorldSummary, world: SingleplayerWorld, lock: WorldStore.Access) {
        val save = store.saveFolder(world)
        lateinit var screen: RecoveryScreen
        screen = RecoveryScreen(gui, save, summary.folder, report = { URLConfirmationDialog(gui, BUG_TRACKER, trusted = true).show() }, onRestore = { restore(summary, world, lock) }, onBack = { cancel(lock) })
        host.show(screen)
    }

    private fun restore(summary: WorldSummary, world: SingleplayerWorld, lock: WorldStore.Access) {
        val save = store.saveFolder(world)
        val failed = { host.show(WorldAlertScreen(gui, tr("recover_world.done.title"), tr("recover_world.done.failed"), tr("gui.back"), toTitle = ::toTitle) { cancel(lock) }) }
        if (!WorldFiles.restorable(save)) return failed()
        message("recover_world.restoring")
        later {
            backup(lock, summary.folder) {
                if (!WorldFiles.restore(save, LocalDateTime.now())) return@backup failed()
                host.show(ConfirmScreen(gui, tr("recover_world.done.title"), tr("recover_world.done.success"), tr("gui.continue"), tr("gui.back")) { yes ->
                    if (yes) read(summary, world, lock) else cancel(lock)
                })
            }
        }
    }

    /** The stops of one world that are [running]; [ended] completes once the last one is done and forgotten. */
    private class Stop {
        var running = 0
        val ended = CompletableFuture<Unit>()
    }

    companion object {
        /** Shared by all world lists: one opened later locks the same worlds. */
        private val STOPS = HashMap<Path, Stop>()

        /** LibreBlock's own issue tracker, in place of the publisher's bug tracker (spec ui/world-list Open question 4). */
        const val BUG_TRACKER = "https://github.com/360900/LibreBlock/issues"
    }
}
