/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.eros

import de.bixilon.kutil.collections.CollectionUtil.toSynchronizedSet
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.config.profile.profiles.eros.ErosProfileManager
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.data.registries.identified.Namespaces.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.eros.crash.CrashReportState
import org.libreblock.gui.eros.dialog.UpdateAvailableDialog
import org.libreblock.gui.eros.dialog.simple.ConfirmationDialog
import org.libreblock.gui.eros.main.MainErosController
import org.libreblock.gui.eros.modding.invoker.JavaFXEventListener.Companion.javaFX
import org.libreblock.gui.eros.util.JavaFXUtil
import org.libreblock.gui.eros.util.JavaFXUtil.forceInit
import org.libreblock.main.LibreBlockBoot
import org.libreblock.modding.event.events.FinishBootEvent
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.properties.LibreBlockProperties
import org.libreblock.updater.LibreBlockUpdater
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import javafx.stage.Modality
import javafx.stage.Window

object Eros {
    private val TITLE = libreblock("eros_window_title")
    private val LAYOUT = libreblock("eros/main/main.fxml")

    private val latch = SimpleLatch(2)

    lateinit var mainErosController: MainErosController


    var skipErosStartup = false

    var initialized = false
        private set

    var visible: Boolean = false
        private set


    @Synchronized
    fun setVisibility(visible: Boolean) {
        if (visible == this.visible) return
        if (CrashReportState.crashed) return
        if (!initialized) return

        if (visible) {
            mainErosController.stage.show()
        } else {
            for (window in Window.getWindows().toSynchronizedSet()) {
                JavaFXUtil.runLater { window.hide() }
            }
        }
        this.visible = visible
    }


    init {
        GlobalEventMaster.javaFX<FinishBootEvent> {
            if (skipErosStartup) return@javaFX
            start()
        }

        ErosProfileManager::selected.observe(this) {
            if (skipErosStartup || !this::mainErosController.isInitialized) {
                return@observe
            }
            JavaFXUtil.runLater {
                this.mainErosController.stage.close()
                start()
            }
        }
    }

    private fun askForUpdates() {
        if (!LibreBlockProperties.canUpdate()) return
        val profile = OtherProfileManager.selected.updater
        if (!profile.ask) return
        val dialog = ConfirmationDialog(
            title = i18n("updater.ask.title"),
            header = i18n("updater.ask.header"),
            description = i18n("updater.ask.description"),
            cancelButtonText = i18n("updater.ask.no"),
            confirmButtonText = i18n("updater.ask.yes"),
            onCancel = { profile.ask = false; profile.check = false },
            onConfirm = { profile.ask = false; profile.check = true; DefaultThreadPool += { LibreBlockUpdater.check() } },
            modality = Modality.APPLICATION_MODAL,
        )
        dialog.show()
    }

    fun start() {
        if (latch.count >= 1) return
        latch.await()
        mainErosController.stage.show()
        initialized = true
        visible = true

        LibreBlockUpdater::update.observe(this, true) {
            if (it == null) return@observe
            if (it.id == OtherProfileManager.selected.updater.dismiss) return@observe // TODO: if not searched manually
            UpdateAvailableDialog(it).show()
        }

        askForUpdates()
        Log.log(LogMessageType.JAVAFX, LogLevels.VERBOSE) { "Eros up!" }
    }

    fun preload() {
        latch.dec()
        JavaFXUtil.openModalAsync<MainErosController>(TITLE, LAYOUT) {
            mainErosController = it
            catchAll { it.stage.forceInit() }
            latch.dec()
            if (LibreBlockBoot.LATCH.count == 0) {
                start()
            }
        }
    }
}
