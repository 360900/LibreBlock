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

package org.libreblock.gui.eros.dialog

import de.bixilon.kutil.exception.ExceptionUtil.toStackTrace
import de.bixilon.kutil.reflection.ReflectionUtil.realName
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.TranslatableComponents.GENERAL_IGNORE
import org.libreblock.gui.eros.ErosOptions
import org.libreblock.gui.eros.controller.DialogController
import org.libreblock.gui.eros.crash.ErosCrashReport.Companion.crash
import org.libreblock.gui.eros.util.JavaFXInitializer
import org.libreblock.gui.eros.util.JavaFXUtil
import org.libreblock.gui.eros.util.JavaFXUtil.ctext
import org.libreblock.gui.eros.util.JavaFXUtil.text
import javafx.fxml.FXML
import javafx.scene.control.Button
import javafx.scene.control.TextArea
import javafx.scene.text.TextFlow


class ErosErrorReport : DialogController() {
    @FXML private lateinit var headerFX: TextFlow
    @FXML private lateinit var descriptionFX: TextFlow
    @FXML private lateinit var detailsFX: TextArea
    @FXML private lateinit var ignoreFX: Button
    @FXML private lateinit var fatalCrashFX: Button

    var exception: Throwable? = null
        set(value) {
            field = value
            detailsFX.text = exception?.toStackTrace()
        }

    @FXML
    fun ignore() {
        stage.close()
    }

    @FXML
    fun fatalCrash() {
        stage.close()
        exception?.crash("Hard crash intended!")
    }

    override fun init() {
        super.init()
        headerFX.text = HEADER
        descriptionFX.text = DESCRIPTION

        ignoreFX.ctext = GENERAL_IGNORE
        fatalCrashFX.ctext = FATAL_CRASH
    }


    companion object {
        private val LAYOUT = libreblock("eros/dialog/error.fxml")
        private val TITLE = { exception: Throwable? -> IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("error.title"), exception?.let { it::class.java.realName }) }
        private val HEADER = libreblock("error.header")
        private val DESCRIPTION = libreblock("error.description")
        private val FATAL_CRASH = libreblock("error.fatal_crash")

        fun Throwable?.report() {
            if (ErosOptions.disabled) {
                return
            }
            if (!JavaFXInitializer.ensureStarted()) {
                this?.printStackTrace()
                return
            }

            JavaFXUtil.openModalAsync<ErosErrorReport>(TITLE(this), LAYOUT) {
                it.exception = this
                it.stage.show()
            }
        }
    }
}
