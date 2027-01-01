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
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldFiles
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.WorldSummary
import org.libreblock.singleplayer.creation.GenerationRepair
import org.libreblock.singleplayer.server.LevelData
import org.libreblock.util.system.SystemUtil
import java.nio.file.Files
import java.time.LocalDateTime

/** The Edit World screen (spec ui/world-list statements 33 to 37), holding the world's locks until it returns to the list or optimizes. */
class EditWorldScreen(
    guiRenderer: GUIRenderer,
    private val list: SelectWorldScreen,
    private val summary: WorldSummary,
    private val world: SingleplayerWorld,
    private val access: WorldStore.Access,
) : WorldScreen(guiRenderer), EscapeHandler {
    private val store = list.store
    private val save = store.saveFolder(world)
    private val title = tr("selectWorld.edit.title")
    override val narrationTitle get() = title.plain
    private val label = colored(tr("selectWorld.enterName"), WorldListSpec.GRAY)
    val name = add(TextBoxElement(guiRenderer, summary.displayName.take(WorldListSpec.NAME_LENGTH), maxLength = WorldListSpec.NAME_LENGTH, onChangeCallback = { updateSave() }).apply { size = Vec2f(WorldListSpec.Edit.WIDTH, ScreenSpec.BUTTON_HEIGHT) })
    val resetIcon = button(tr("selectWorld.edit.resetIcon"), WorldListSpec.Edit.WIDTH) { resetIcon() }
    val openFolder = button(tr("selectWorld.edit.openFolder"), WorldListSpec.Edit.WIDTH) { SystemUtil.api?.openFile(save.toFile()) }
    val backup = button(tr("selectWorld.edit.backup"), WorldListSpec.Edit.WIDTH) { list.flows.backup(access, summary.folder) { leave() } }
    val backupFolder = button(tr("selectWorld.edit.backupFolder"), WorldListSpec.Edit.WIDTH) { openBackups() }
    val optimize = button(tr("selectWorld.edit.optimize"), WorldListSpec.Edit.WIDTH) { optimize() }
    val saveButton = button(tr("selectWorld.edit.save"), WorldListSpec.Edit.HALF) { write() }
    val cancel = button(tr("gui.cancel"), WorldListSpec.Edit.HALF) { leave() }
    private var built = false
    override val keepsState get() = true

    init {
        resetIcon.disabled = !Files.isRegularFile(save.resolve(WorldSummary.ICON))
    }

    /** Statement 34: active while the text is not blank (empty, or every unit whitespace or a space character). */
    private fun updateSave() {
        saveButton.disabled = blank(name.value)
    }

    private fun resetIcon() {
        if (!access.resetIcon()) return guiRenderer.systemToast(tr("selectWorld.access_failure"), TextComponent(summary.folder))
        resetIcon.disabled = true
    }

    /** Statement 35: a read failure gives the access failure toast; every case returns to the list with a reload. */
    private fun write() {
        if (access.rename(name.value) == WorldFiles.NameResult.ACCESS_FAILURE) guiRenderer.systemToast(tr("selectWorld.access_failure"), TextComponent(summary.folder))
        leave()
    }

    private fun leave() {
        access.close()
        list.back(true)
    }

    /** Statement 37: creates the backups folder or shows the failure toast and stays (LibreBlock's choice). */
    private fun openBackups() {
        try {
            Files.createDirectories(store.backups)
        } catch (error: Exception) {
            return guiRenderer.systemToast(tr("selectWorld.edit.backupFailed"), TextComponent(error.toString()))
        }
        SystemUtil.api?.openFile(store.backups.toFile())
    }

    /** Statement 37: the backup confirmation with the erase-cache checkbox; the server optimizes the world (protocol/server-management 68). */
    private fun optimize() {
        list.show(BackupConfirmScreen(guiRenderer, tr("optimizeWorld.confirm.title"), tr("optimizeWorld.confirm.description"), tr("optimizeWorld.confirm.proceed"), checkbox = true, onCancel = { list.show(this) }) { backup, eraseCache ->
            if (GenerationRepair.needsConsent(save)) {
                return@BackupConfirmScreen list.flows.confirmTerrain(world, { list.show(this) }) {
                    list.show(this)
                    optimize(eraseCache, repairTerrain = true)
                }
            }
            if (!backup) return@BackupConfirmScreen optimize(eraseCache)
            list.flows.backup(access, summary.folder) {
                list.show(this)
                optimize(eraseCache)
            }
        })
    }

    /** The locks stay until the optimizer takes the world, so declining the download returns to a locked screen. */
    private fun optimize(eraseCache: Boolean, repairTerrain: Boolean = false) = ServerDownloadScreen.open(guiRenderer) {
        if (!access.owns()) {
            guiRenderer.systemToast(tr("selectWorld.access_failure"), TextComponent(summary.folder))
            return@open leave()
        }
        if (!repairTerrain && access.saved && WorldFiles.restorable(save)) WorldFiles.restore(save, LocalDateTime.now())
        // ui/world-list: the title is the save's LevelName, read while the locks hold it; a world not saved yet keeps the name its summary gives it
        val title = (if (access.saved) LevelData.name(save) else null) ?: summary.levelName
        access.close()
        list.show(OptimizeScreen(guiRenderer, list, world, title, eraseCache, repairTerrain = repairTerrain))
    }

    override fun layout(width: Int, height: Int) {
        val column = WorldListSpec.Edit.layout(width, height)
        move(name, column.origin.x, column.name)
        for ((button, y) in listOf(resetIcon, openFolder, backup, backupFolder, optimize).zip(column.buttons)) move(button, column.origin.x, y)
        move(saveButton, column.save.x, column.save.y)
        move(cancel, column.cancel.x, column.cancel.y)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val column = WorldListSpec.Edit.layout(width, height)
        centred(canvas, title, WorldListSpec.Edit.TITLE_Y)
        canvas.text(label, column.origin.x, column.label)
    }

    override fun onOpen() {
        val first = !built
        built = true
        super.onOpen()
        if (first) focus(name, editing = true)
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE && focusedElement === name && (key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_KP_ENTER)) {
            write()
            return true
        }
        return super.onKey(key, type)
    }

    override fun onEscape() = leave()

    companion object {
        fun blank(text: String) = text.all { Character.isWhitespace(it) || Character.isSpaceChar(it) }
    }
}
