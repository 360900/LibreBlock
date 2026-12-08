/*
 * OpenBlock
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

package org.openblock.gui.eros.main.about

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import org.openblock.data.registries.identified.Namespaces.i18n
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.gui.eros.controller.EmbeddedJavaFXController
import org.openblock.gui.eros.crash.ErosCrashReport.Companion.crash
import org.openblock.gui.eros.dialog.ErosErrorReport.Companion.report
import org.openblock.gui.eros.dialog.simple.InfoDialog
import org.openblock.gui.eros.util.JavaFXUtil
import org.openblock.gui.eros.util.JavaFXUtil.ctext
import org.openblock.gui.eros.util.JavaFXUtil.text
import org.openblock.properties.OpenBlockProperties
import org.openblock.terminal.RunConfiguration
import org.openblock.updater.OpenBlockUpdater
import javafx.fxml.FXML
import javafx.scene.control.Button
import javafx.scene.control.TextArea
import javafx.scene.image.ImageView
import javafx.scene.layout.HBox
import javafx.scene.layout.Pane
import javafx.scene.text.TextFlow

class AboutController : EmbeddedJavaFXController<HBox>() {
    @FXML private lateinit var openblockLogoFX: ImageView
    @FXML private lateinit var bixilonLogoFX: Pane

    @FXML private lateinit var checkUpdatesFX: Button
    @FXML private lateinit var createCrashReportFX: Button

    @FXML private lateinit var versionStringFX: TextFlow
    @FXML private lateinit var aboutTextFX: TextFlow
    @FXML private lateinit var copyrightFX: TextArea


    override fun init() {
        openblockLogoFX.image = JavaFXUtil.OPENBLOCK_LOGO
        bixilonLogoFX.children.setAll(JavaFXUtil.BIXILON_LOGO)
        createCrashReportFX.ctext = CRASH_REPORT
        checkUpdatesFX.ctext = CHECK_UPDATES

        versionStringFX.text = RunConfiguration.APPLICATION_NAME
        aboutTextFX.text = TEXT

        checkUpdatesFX.isDisable = !OpenBlockProperties.canUpdate()
    }

    fun createCrashReport() {
        // ToDo: Should this crash/kill OpenBlock?
        Exception("Intended crash").crash()
    }

    fun checkUpdates() {
        // TODO: Show progress
        checkUpdatesFX.isDisable = true
        DefaultThreadPool += {
            try {
                val update = OpenBlockUpdater.check(error = true)
                if (update == null) {
                    InfoDialog(i18n("updater.none.title"), i18n("updater.none.header")).show()
                }
                // no else, because eros is observing the update property and opens it automatically
            } catch (error: Throwable) {
                // TODO: That one is only triggered on server errors
                error.printStackTrace()
                error.report()
            }
            JavaFXUtil.runLater { checkUpdatesFX.isDisable = false }
        }
    }

    companion object {
        val LAYOUT = openblock("eros/main/about/about.fxml")
        private val TEXT = openblock("main.about.text")
        private val CRASH_REPORT = openblock("main.about.crash")
        private val CHECK_UPDATES = openblock("main.about.check_updates")
    }
}
