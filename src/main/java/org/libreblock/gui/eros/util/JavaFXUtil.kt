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

package org.libreblock.gui.eros.util

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.url.URLUtil.toURL
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.eros.controller.JavaFXController
import org.libreblock.gui.eros.controller.JavaFXWindowController
import org.libreblock.gui.eros.util.text.JavaFXTextRenderer
import org.libreblock.util.system.SystemUtil
import javafx.application.HostServices
import javafx.application.Platform
import javafx.css.StyleableProperty
import javafx.fxml.FXMLLoader
import javafx.scene.AccessibleRole
import javafx.scene.Cursor
import javafx.scene.Node
import javafx.scene.Parent
import javafx.scene.Scene
import javafx.scene.control.Labeled
import javafx.scene.image.Image
import javafx.scene.text.Text
import javafx.scene.text.TextFlow
import javafx.stage.Modality
import javafx.stage.Stage
import java.io.File

object JavaFXUtil {
    private const val DEFAULT_STYLE = "resource:libreblock:eros/style.css"
    lateinit var JAVA_FX_THREAD: Thread
    lateinit var LIBREBLOCK_ICONS: List<Image>
    lateinit var HOST_SERVICES: HostServices

    private fun <T : JavaFXController> loadController(title: Any, fxmlLoader: FXMLLoader, parent: Parent, modality: Modality): T {
        val stage = Stage()
        stage.initModality(modality)
        stage.title = IntegratedLanguage.LANGUAGE.translate(title).message
        stage.scene = Scene(parent)
        stage.icons.setAll(LIBREBLOCK_ICONS)
        stage.scene.stylesheets.add(DEFAULT_STYLE)

        val controller: T = fxmlLoader.getController()
        if (controller is JavaFXWindowController) {
            controller.stage = stage
        }
        controller.postInit()

        return controller
    }

    fun <T : JavaFXController> openModalAsync(title: Any, layout: ResourceLocation, controller: T? = null, modality: Modality = Modality.WINDOW_MODAL, callback: ((T) -> Unit)? = null) {
        DefaultThreadPool += add@{
            val fxmlLoader = createLoader()
            controller?.let { fxmlLoader.setController(it) }
            val parent: Parent = fxmlLoader.load(IntegratedAssets.DEFAULT[layout])
            if (callback == null) {
                return@add
            }
            runLater { callback(loadController(title, fxmlLoader, parent, modality)) }
        }
    }

    var TextFlow.text: Any?
        get() = TODO("Can not get the text of a TextFlow (yet)")
        set(value) {
            this.children.setAll(JavaFXTextRenderer.render(IntegratedLanguage.LANGUAGE.translate(value)))
        }

    var Labeled.ctext: Any?
        get() = this.text
        set(value) {
            this.text = IntegratedLanguage.LANGUAGE.translate(value).message
        }

    fun Text.hyperlink(link: String) {
        val url = link.toURL()
        this.setOnMouseClicked { DefaultThreadPool += { SystemUtil.api?.openURL(url) } }
        this.accessibleRole = AccessibleRole.HYPERLINK
        this.styleClass.setAll("hyperlink")
        this.clickable()
    }

    fun Text.file(path: File) {
        this.setOnMouseClicked { DefaultThreadPool += { SystemUtil.api?.openFile(path) } }
        this.accessibleRole = AccessibleRole.HYPERLINK
        this.styleClass.setAll("hyperlink")
        this.clickable()
    }

    fun Node.clickable() {
        this.styleClass.add("button")
        this.cursorProperty().unsafeCast<StyleableProperty<Cursor>>().applyStyle(null, Cursor.HAND)
    }

    inline fun runLater(crossinline runnable: () -> Unit) {
        if (Thread.currentThread() === JAVA_FX_THREAD) {
            runnable.invoke()
            return
        }

        Platform.runLater { runnable.invoke() }
    }

    fun Stage.bringToFront() {
        isAlwaysOnTop = true
        this.requestFocus()
        this.toFront()
        isAlwaysOnTop = false
    }

    fun createLoader(): FXMLLoader {
        val loader = FXMLLoader()

        if (loader.classLoader == null) {
            loader.classLoader = FXMLLoader::class.java.classLoader
        }

        return loader
    }
}
