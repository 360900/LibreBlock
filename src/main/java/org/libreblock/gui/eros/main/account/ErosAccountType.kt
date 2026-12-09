/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.eros.main.account

import org.libreblock.client.account.AccountType
import org.libreblock.data.accounts.Account
import org.libreblock.data.language.translate.Translatable
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation
import org.kordamp.ikonli.Ikon

class ErosAccountType<T : Account>(
    val type: AccountType<T>,
    val addHandler: ((accountController: AccountController) -> Unit)? = null,
    val refreshHandler: ((accountController: AccountController, account: T) -> Unit)? = null,
) : Identified, Translatable {
    override val identifier: ResourceLocation get() = type.identifier
    override val translationKey: ResourceLocation? get() = type.translationKey
    val icon: Ikon get() = type.icon
    val additionalDetails: List<Pair<ResourceLocation, (account: T) -> Any?>> get() = type.additionalDetails
}
