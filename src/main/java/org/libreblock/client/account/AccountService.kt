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

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.registries.identified.ResourceLocation

object AccountService {

    fun accounts(profile: AccountProfile, type: ResourceLocation? = null): List<Account> {
        return profile.entries.values.filter { type == null || it.type == type }
    }

    fun count(profile: AccountProfile, type: ResourceLocation): Int {
        return accounts(profile, type).size
    }

    fun add(profile: AccountProfile, account: Account, select: Boolean = true) {
        account.storage = profile.storage
        profile.entries[account.id] = account
        if (select) {
            profile.selected = account
        }
    }

    fun addOffline(profile: AccountProfile, username: String, select: Boolean = true): OfflineAccount {
        val account = OfflineAccount(username, profile.storage)
        add(profile, account, select)
        return account
    }

    fun remove(profile: AccountProfile, account: Account) {
        val selected = profile.selected == account
        val accounts = accounts(profile)
        val index = accounts.indexOf(account)
        profile.entries -= account.id
        if (selected) profile.selected = accounts.getOrNull(index + 1) ?: accounts.getOrNull(index - 1)
    }

    fun select(profile: AccountProfile, account: Account?) {
        profile.selected = account
    }

    fun check(account: Account, profile: AccountProfile, select: Boolean, latch: AbstractLatch? = null) {
        if (account.state == AccountStates.CHECKING || account.state == AccountStates.REFRESHING) {
            return
        }
        account.tryCheck(latch)
        if (select) {
            profile.selected = account
        }
    }
}
