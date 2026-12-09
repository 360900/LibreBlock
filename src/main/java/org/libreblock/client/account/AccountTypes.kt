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

package org.libreblock.client.account

import org.libreblock.data.accounts.types.microsoft.MicrosoftAccount
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.kordamp.ikonli.fontawesome5.FontAwesomeBrands
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid

object AccountTypes {
    val MICROSOFT = AccountType<MicrosoftAccount>(
        identifier = MicrosoftAccount.identifier,
        translationKey = libreblock("main.account.type.microsoft"),
        additionalDetails = listOf(
            libreblock("main.account.account_info.uuid") to { it.uuid },
        ),
        icon = FontAwesomeBrands.MICROSOFT,
    )

    val OFFLINE = AccountType<OfflineAccount>(
        identifier = OfflineAccount.identifier,
        translationKey = libreblock("main.account.type.offline"),
        icon = FontAwesomeSolid.MAP,
    )

    val ALL = listOf(MICROSOFT, OFFLINE)
}
