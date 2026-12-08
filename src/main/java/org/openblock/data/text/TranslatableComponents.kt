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

package org.openblock.data.text

import org.openblock.config.profile.profiles.eros.server.entries.AbstractServer
import org.openblock.data.accounts.Account
import org.openblock.data.language.IntegratedLanguage
import org.openblock.data.registries.identified.Namespaces.openblock

object TranslatableComponents {
    val GENERAL_EMPTY = openblock("general.empty")
    val GENERAL_CANCEL = openblock("general.cancel")
    val GENERAL_CONFIRM = openblock("general.confirm")
    val GENERAL_DELETE = openblock("general.delete")
    val GENERAL_IGNORE = openblock("general.ignore")
    val GENERAL_EXIT = openblock("general.exit")
    val GENERAL_REFRESH = openblock("general.refresh")

    @Deprecated("yah")
    val EROS_DELETE_SERVER_CONFIRM_DESCRIPTION = { name: ChatComponent, address: String -> IntegratedLanguage.LANGUAGE.forceTranslate(openblock("server_info.delete.dialog.description"), name, address) }

    @Deprecated("yah")
    val ACCOUNT_CARD_CONNECTION_COUNT = { count: Int -> IntegratedLanguage.LANGUAGE.forceTranslate(openblock("main.account.card.session_count"), count) }

    @Deprecated("yah")
    val CONNECTION_KICK_DESCRIPTION = { server: AbstractServer, account: Account -> IntegratedLanguage.LANGUAGE.forceTranslate(openblock("session.kick.description"), server.name, account.username) }

    @Deprecated("yah")
    val CONNECTION_LOGIN_KICK_DESCRIPTION = { server: AbstractServer, account: Account -> IntegratedLanguage.LANGUAGE.forceTranslate(openblock("session.login_kick.description"), server.name, account.username) }
}
