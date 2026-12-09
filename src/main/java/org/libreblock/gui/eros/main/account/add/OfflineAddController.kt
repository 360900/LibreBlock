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

package org.libreblock.gui.eros.main.account.add

import org.libreblock.client.account.AccountService
import org.libreblock.config.profile.profiles.eros.ErosProfileManager
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.eros.controller.JavaFXWindowController
import org.libreblock.gui.eros.main.account.AccountController
import org.libreblock.gui.eros.util.JavaFXUtil
import org.libreblock.gui.eros.util.JavaFXUtil.ctext
import org.libreblock.gui.eros.util.JavaFXUtil.placeholder
import org.libreblock.gui.eros.util.JavaFXUtil.text
import org.libreblock.protocol.protocol.ProtocolDefinition
import javafx.fxml.FXML
import javafx.scene.control.Button
import javafx.scene.control.TextField
import javafx.scene.input.KeyCode
import javafx.scene.input.KeyEvent
import javafx.scene.text.TextFlow
import javafx.stage.Modality

class OfflineAddController(
    private val accountController: AccountController,
) : JavaFXWindowController() {
    private val accountProfile = ErosProfileManager.selected.general.accountProfile
    @FXML private lateinit var headerFX: TextFlow
    @FXML private lateinit var descriptionFX: TextFlow

    @FXML private lateinit var usernameLabelFX: TextFlow
    @FXML private lateinit var usernameFX: TextField

    @FXML private lateinit var addButtonFX: Button
    @FXML private lateinit var cancelButtonFX: Button


    public override fun show() {
        JavaFXUtil.openModalAsync(TITLE, LAYOUT, this, modality = Modality.APPLICATION_MODAL) { super.show() }
    }

    override fun init() {
        super.init()


        headerFX.text = HEADER
        descriptionFX.text = DESCRIPTION
        usernameLabelFX.text = USERNAME_LABEL
        usernameFX.placeholder = USERNAME_PLACEHOLDER
        addButtonFX.ctext = ADD_BUTTON
        cancelButtonFX.ctext = CANCEL_BUTTON

        usernameFX.textProperty().addListener { _, _, new ->
            addButtonFX.isDisable = !ProtocolDefinition.MINECRAFT_NAME_VALIDATOR.matcher(new).matches() || accountProfile.entries.containsKey(new)
        }
    }

    override fun postInit() {
        super.postInit()

        stage.scene.root.addEventFilter(KeyEvent.KEY_PRESSED) {
            if (it.code == KeyCode.ESCAPE) {
                cancel()
            }
        }
    }

    @FXML
    fun add() {
        if (addButtonFX.isDisable) {
            return
        }
        val profile = accountProfile
        val account = OfflineAccount(usernameFX.text, profile.storage)
        AccountService.add(profile, account)

        accountController.refreshList()
        close()
    }

    @FXML
    fun cancel() {
        close()
    }

    companion object {
        private val LAYOUT = libreblock("eros/main/account/add/offline.fxml")

        private val TITLE = libreblock("main.account.add.offline.title")
        private val HEADER = libreblock("main.account.add.offline.header")
        private val DESCRIPTION = libreblock("main.account.add.offline.description")
        private val USERNAME_LABEL = libreblock("main.account.add.offline.username.label")
        private val USERNAME_PLACEHOLDER = libreblock("main.account.add.offline.username.placeholder")
        private val ADD_BUTTON = libreblock("main.account.add.offline.add_button")
        private val CANCEL_BUTTON = libreblock("main.account.add.offline.cancel_button")
    }
}
