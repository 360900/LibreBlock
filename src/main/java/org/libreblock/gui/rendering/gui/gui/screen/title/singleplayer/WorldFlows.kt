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
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.SymlinkWarningScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldGenSettings
import org.libreblock.singleplayer.WorldLock
import org.libreblock.singleplayer.WorldRecreation
import org.libreblock.singleplayer.WorldSummary
import java.net.URI
import java.time.LocalDateTime

/** The flows started from the world list: open, edit, delete, re-create, backup and recovery (spec ui/world-list statements 28 to 51). */
class WorldFlows(private val list: SelectWorldScreen) {
    private val gui get() = list.guiRenderer
    private val store get() = list.store

    fun tr(key: String, vararg data: Any?): ChatComponent = ScreenText.tr(gui.context, key, *data)

    private fun colored(text: ChatComponent, color: Int): ChatComponent = TextComponent(text.message, color = HudCanvas.argb(color))

    /** Runs [action] on the render thread after the current frame, so a message screen shown before is drawn first. */
    private fun later(action: () -> Unit) {
        gui.context.queue += action
    }

    private fun background(name: String, action: () -> Unit) = Thread(action, name).apply {
        isDaemon = true
        start()
    }

    fun toTitle() {
        gui.context.rendering.client?.backToTitle() ?: run {
            gui.gui.clear()
            gui.gui.push(TitleScreen)
        }
    }

    private fun toast(key: String, folder: String) = gui.systemToast(tr(key), TextComponent(folder))

    private fun message(key: String) = list.show(WorldMessageScreen(gui, tr(key)))

    /** Statements 19 and 28; the creation screen is part 2 (spec ui/world-create), whose new world starts at once (its statement 83). */
    fun create(toTitle: Boolean = false, recreation: WorldRecreation? = null) {
        list.show(CreateWorldScreen(gui, store, recreation, { world -> start(world) }) { if (toTitle) toTitle() else list.back(true) })
    }

    private fun start(world: SingleplayerWorld) {
        list.back(false)
        list.reloadOnReturn = true
        ServerDownloadScreen.open(gui) { StartingWorldScreen.open(gui, world, store) }
    }

    /** Statements 30 and 31. */
    fun delete(summary: WorldSummary) {
        list.show(ConfirmScreen(gui, tr("selectWorld.deleteQuestion"), tr("selectWorld.deleteWarning", summary.displayName), tr("selectWorld.deleteButton"), tr("gui.cancel")) { yes ->
            if (yes && summary.world?.let { store.delete(it) } != true) toast("selectWorld.delete_failure", summary.folder)
            list.back(true)
        })
    }

    private fun lock(world: SingleplayerWorld): WorldLock? = try {
        store.lock(world)
    } catch (_: Exception) {
        null
    }

    /** Statement 32: on a lock or read failure the message screen stays current, as in 26.4. */
    fun edit(summary: WorldSummary) {
        val world = summary.world ?: return
        message("selectWorld.data_read")
        later {
            if (store.rejectedLink(world) != null) return@later list.show(SymlinkWarningScreen(gui, "world") { list.back(false) })
            val lock = lock(world)
            val readable = lock != null && (summary.fresh || runCatching { WorldFiles.read(store.saveFolder(world).resolve(WorldFiles.LEVEL)) }.isSuccess)
            if (lock == null || !readable) {
                lock?.close()
                toast("selectWorld.access_failure", summary.folder)
                list.reload()
                return@later
            }
            list.show(EditWorldScreen(gui, list, summary, world, lock))
        }
    }

    /** Statement 45: the waiting screen, the zip in the background, then a toast; [then] gets whether it succeeded. */
    fun backup(world: SingleplayerWorld, folder: String, then: (Boolean) -> Unit) {
        list.show(WorldWaitingScreen(gui, tr("selectWorld.waitingForBackup.title"), tr("selectWorld.waitingForBackup.message")))
        background("world-backup") {
            val result = try {
                Result.success(store.backup(world))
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
            if (store.rejectedLink(world) != null) return@later list.show(SymlinkWarningScreen(gui, "world") { list.back(false) })
            val lock = lock(world)
            val recreation = lock?.let {
                try {
                    if (summary.fresh) WorldRecreation.fresh(world)
                    else WorldRecreation.read(store.saveFolder(world)) { path -> toast("pack.copyFailure", path.toString()) }.copy(allowCommands = world.allowCommands)
                } catch (_: Exception) {
                    null
                } finally {
                    it.close()
                }
            }
            if (recreation == null) return@later list.show(WorldAlertScreen(gui, tr("selectWorld.recreate.error.title"), tr("selectWorld.recreate.error.text"), tr("gui.back"), toTitle = ::toTitle) { list.back(false) })
            if (!recreation.customized) return@later create(recreation = recreation)
            list.show(ConfirmScreen(gui, tr("selectWorld.recreate.customized.title"), tr("selectWorld.recreate.customized.text"), tr("gui.proceed"), tr("gui.cancel")) { proceed ->
                if (proceed) create(recreation = recreation) else {
                    recreation.dataPacks?.toFile()?.deleteRecursively()
                    list.back(false)
                }
            })
        }
    }

    /** Statement 41 steps 1 and 2. */
    fun open(summary: WorldSummary) {
        val world = summary.world ?: return
        message("selectWorld.data_read")
        later {
            if (store.rejectedLink(world) != null) return@later list.show(SymlinkWarningScreen(gui, "world") { toTitle() })
            val lock = lock(world)
            if (lock == null) {
                toast("selectWorld.access_failure", summary.folder)
                return@later toTitle()
            }
            read(summary, world, lock)
        }
    }

    private fun cancel(lock: WorldLock) {
        lock.close()
        list.back(true)
    }

    /** Statement 41 steps 3 to 5; a store world the server has not saved yet skips the read. */
    private fun read(summary: WorldSummary, world: SingleplayerWorld, lock: WorldLock) {
        message("selectWorld.data_read")
        val save = store.saveFolder(world)
        val level = if (summary.fresh && !WorldFiles.candidate(save)) summary else try {
            WorldFiles.parse(WorldFiles.read(save.resolve(WorldFiles.LEVEL)), summary)
        } catch (_: Exception) {
            return recovery(summary, world, lock)
        }
        if (!level.compatible) {
            lock.close()
            return list.show(WorldAlertScreen(gui, tr("selectWorld.incompatible.title"), tr("selectWorld.incompatible.description", level.versionName), tr("gui.back"), WorldSummary.ERROR, ::toTitle) { list.back(true) })
        }
        val suffix = level.backupStatus.suffix ?: return resources(level, world, lock)
        val downgrade = level.backupStatus == WorldSummary.BackupStatus.DOWNGRADE
        list.show(BackupConfirmScreen(gui, tr("selectWorld.backupQuestion.$suffix"), tr("selectWorld.backupWarning.$suffix", level.versionName, WorldSummary.VERSION_NAME), titleColor = if (downgrade) WorldListSpec.DOWNGRADE_TITLE else HudCanvas.WHITE, onCancel = { cancel(lock) }) { backup, _ ->
            if (backup) backup(world, summary.folder) { resources(level, world, lock) } else resources(level, world, lock)
        })
    }

    /**
     * Statement 41 step 7: the server loads the data packs, the client reads the world generation settings (spec other/gaps-12 statement 17.2).
     * A missing or failing file opens silently, the server picking fresh settings; one without an overworld fails the step, also in safe mode.
     */
    private fun resources(level: WorldSummary, world: SingleplayerWorld, lock: WorldLock, safeMode: Boolean = false) {
        message("selectWorld.resource_load")
        later {
            val settings = when (val result = WorldGenSettings.read(store.saveFolder(world))) {
                is WorldGenSettings.Result.Valid -> result.settings
                is WorldGenSettings.Result.NoOverworld -> return@later if (!safeMode) list.show(DataPackFailureScreen(gui, { resources(level, world, lock, true) }) { cancel(lock) }) else {
                    lock.close()
                    list.show(WorldAlertScreen(gui, tr("datapackFailure.safeMode.failed.title"), tr("datapackFailure.safeMode.failed.description"), tr("gui.back"), toTitle = ::toTitle) { list.back(true) })
                }
                WorldGenSettings.Result.Unreadable -> null
            }
            experimental(level, world, lock, settings?.legacyCustomOptions != null)
        }
    }

    /** Statement 41 step 8; the server loads the world's settings, so the client asks for worlds with legacy customized options or experimental features enabled. */
    private fun experimental(level: WorldSummary, world: SingleplayerWorld, lock: WorldLock, customized: Boolean) {
        if (!customized && !level.experimental) return worldPack(world, lock)
        val suffix = if (customized) "customized" else "experimental"
        list.show(BackupConfirmScreen(gui, tr("selectWorld.backupQuestion.$suffix"), tr("selectWorld.backupWarning.$suffix"), onCancel = { cancel(lock) }) { backup, _ ->
            if (backup) backup(world, level.folder) { worldPack(world, lock) } else worldPack(world, lock)
        })
    }

    /** Statement 41 step 9: the client applies the world's resource pack itself (spec data/resource-packs 70); the server pushes none. */
    private fun worldPack(world: SingleplayerWorld, lock: WorldLock) {
        val file = WorldFiles.worldPack(store.saveFolder(world)) ?: return diskSpace(world, lock)
        PackService.pushWorld(file) { applied ->
            later {
                if (applied) return@later diskSpace(world, lock)
                list.show(ConfirmScreen(gui, tr("multiplayer.texturePrompt.failure.line1"), tr("multiplayer.texturePrompt.failure.line2"), tr("gui.proceed"), tr("gui.cancel")) { proceed ->
                    if (proceed) diskSpace(world, lock) else abandon(lock)
                })
            }
        }
    }

    /** Statement 41 step 10. */
    private fun diskSpace(world: SingleplayerWorld, lock: WorldLock) {
        if (!WorldFiles.lowDiskSpace(WorldFiles.usableSpace(store.saveFolder(world)))) return start(world, lock)
        list.show(ConfirmScreen(gui, colored(tr("selectWorld.warning.lowDiskSpace.title"), WorldSummary.RED), tr("selectWorld.warning.lowDiskSpace.description"), tr("gui.continue"), tr("gui.back")) { yes ->
            if (yes) start(world, lock) else abandon(lock)
        })
    }

    /** Removes the world's resource pack pushed by step 9, when no world is joined. */
    fun abandon() = PackService.dropWorld()

    private fun abandon(lock: WorldLock) {
        abandon()
        cancel(lock)
    }

    /** Statement 41 step 11: the server takes the lock itself, so the open flow releases it first; [safeMode] starts it with only the built-in data pack. */
    private fun start(world: SingleplayerWorld, lock: WorldLock?, safeMode: Boolean = false) {
        lock?.close()
        list.back(false)
        list.reloadOnReturn = true
        ServerDownloadScreen.open(gui) { gui.gui.push(StartingWorldScreen(gui, world, store, flows = this, safeMode = safeMode)) }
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

            UpgradeWorldScreen.Outcome.CANCELLED -> ended(screen, WorldAlertScreen(gui, tr("upgradeWorld.canceled.title"), tr("upgradeWorld.canceled.message"), tr("gui.ok"), toTitle = ::toTitle) { list.back(true) })
            UpgradeWorldScreen.Outcome.ABORTED -> ended(screen, aborted())
        }
    }

    /** The aborted screen; Report Bug opens LibreBlock's issue tracker (Open question 4) and returns here. */
    private fun aborted() = ConfirmScreen(gui, tr("upgradeWorld.aborted.title"), tr("upgradeWorld.aborted.message"), tr("gui.back"), tr("upgradeWorld.aborted.reportBug"), onEscape = { list.back(true) }) { back ->
        if (back) list.back(true) else URLConfirmationDialog(gui, URI(BUG_TRACKER).toURL(), trusted = true).show()
    }

    private fun ended(screen: StartingWorldScreen, next: LayoutedElement?) {
        screen.abort()
        abandon()
        if (next == null) list.back(true) else list.show(next)
    }

    /** Statement 41 step 7 on the server: its data packs failed to load; Safe Mode starts it again with only the built-in data pack. */
    fun dataPacks(world: SingleplayerWorld, safeMode: Boolean) {
        if (safeMode) {
            abandon()
            return list.show(WorldAlertScreen(gui, tr("datapackFailure.safeMode.failed.title"), tr("datapackFailure.safeMode.failed.description"), tr("gui.back"), toTitle = ::toTitle) { list.back(true) })
        }
        list.show(DataPackFailureScreen(gui, { start(world, null, true) }) {
            abandon()
            list.back(true)
        })
    }

    /** Statements 46 to 50. */
    private fun recovery(summary: WorldSummary, world: SingleplayerWorld, lock: WorldLock) {
        val save = store.saveFolder(world)
        lateinit var screen: RecoveryScreen
        screen = RecoveryScreen(gui, save, summary.folder, report = { URLConfirmationDialog(gui, URI(BUG_TRACKER).toURL(), trusted = true).show() }, onRestore = { restore(summary, world, lock) }, onBack = { cancel(lock) })
        list.show(screen)
    }

    private fun restore(summary: WorldSummary, world: SingleplayerWorld, lock: WorldLock) {
        val save = store.saveFolder(world)
        val failed = { list.show(WorldAlertScreen(gui, tr("recover_world.done.title"), tr("recover_world.done.failed"), tr("gui.back"), toTitle = ::toTitle) { cancel(lock) }) }
        if (!WorldFiles.restorable(save)) return failed()
        message("recover_world.restoring")
        later {
            backup(world, summary.folder) {
                if (!WorldFiles.restore(save, LocalDateTime.now())) return@backup failed()
                list.show(ConfirmScreen(gui, tr("recover_world.done.title"), tr("recover_world.done.success"), tr("gui.continue"), tr("gui.back")) { yes ->
                    if (yes) read(summary, world, lock) else cancel(lock)
                })
            }
        }
    }

    companion object {
        /** LibreBlock's own issue tracker, in place of the publisher's bug tracker (spec ui/world-list Open question 4). */
        const val BUG_TRACKER = "https://github.com/360900/LibreBlock/issues"
    }
}
