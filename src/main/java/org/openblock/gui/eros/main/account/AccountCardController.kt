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

package org.openblock.gui.eros.main.account

import org.openblock.data.accounts.Account
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.data.text.TranslatableComponents
import org.openblock.gui.eros.card.AbstractCardController
import org.openblock.gui.eros.card.CardFactory
import org.openblock.gui.eros.util.JavaFXAccountUtil.avatar
import org.openblock.gui.eros.util.JavaFXUtil
import org.openblock.gui.eros.util.JavaFXUtil.text
import org.openblock.util.PixelImageView
import org.openblock.util.delegate.JavaFXDelegate.observeFX
import javafx.fxml.FXML
import javafx.scene.text.TextFlow

class AccountCardController : AbstractCardController<Account>() {
    @FXML private lateinit var avatarFX: PixelImageView
    @FXML private lateinit var sessionCountFX: TextFlow
    @FXML private lateinit var stateFX: TextFlow
    @FXML private lateinit var accountNameFX: TextFlow


    override fun clear() {
        avatarFX.image = JavaFXUtil.OPENBLOCK_LOGO
        sessionCountFX.children.clear()
        stateFX.children.clear()
        accountNameFX.children.clear()
    }

    override fun updateItem(item: Account?, empty: Boolean) {
        val previous = this.item
        super.updateItem(item, empty)
        root.isVisible = !empty
        item ?: return
        if (previous === item) {
            return
        }

        avatarFX.image = item.avatar
        accountNameFX.text = item.username
        item::state.observeFX(this) {
            if (this.item == item) {
                stateFX.text = it
            }
        }
        stateFX.text = item.state
        sessionCountFX.text = TranslatableComponents.ACCOUNT_CARD_CONNECTION_COUNT(item.sessions.size)
    }

    companion object : CardFactory<AccountCardController> {
        override val LAYOUT = openblock("eros/main/account/account_card.fxml")
    }
}
