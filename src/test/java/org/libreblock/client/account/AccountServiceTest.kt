/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.accounts.types.microsoft.MicrosoftAccount
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.registries.identified.ResourceLocation
import java.util.*

class AccountServiceTest {

    @Test
    fun `add account`() {
        val profile = AccountProfile()
        val account = OfflineAccount("Test", null)

        AccountService.add(profile, account)

        assertEquals(account, profile.entries[account.id])
        assertEquals(account, profile.selected)
    }

    @Test
    fun `filter accounts by type`() {
        val profile = AccountProfile()
        val offline = OfflineAccount("Offline", null)
        val other = TestAccount("Other")
        AccountService.add(profile, offline, select = false)
        AccountService.add(profile, other, select = false)

        assertEquals(listOf(offline), AccountService.accounts(profile, OfflineAccount.identifier))
        assertEquals(listOf(other), AccountService.accounts(profile, other.type))
        assertEquals(2, AccountService.accounts(profile).size)
    }

    @Test
    fun `remove account clears selection`() {
        val profile = AccountProfile()
        val account = OfflineAccount("Test", null)
        AccountService.add(profile, account)

        AccountService.remove(profile, account)

        assertNull(profile.selected)
        assertNull(profile.entries[account.id])
    }

    @Test
    fun `check account selects it`() {
        val profile = AccountProfile()
        val account = OfflineAccount("Test", null)
        AccountService.add(profile, account, select = false)

        AccountService.check(account, profile, select = true)

        assertEquals(account, profile.selected)
    }

    @Test
    fun `skip account that is already checked`() {
        val profile = AccountProfile()
        val account = TestAccount("Test", AccountStates.CHECKING)

        AccountService.check(account, profile, select = true)

        assertNull(profile.selected)
    }

    @Test
    fun `account type metadata`() {
        assertEquals(MicrosoftAccount.identifier, AccountTypes.MICROSOFT.identifier)
        assertEquals(OfflineAccount.identifier, AccountTypes.OFFLINE.identifier)
        assertEquals(listOf(AccountTypes.MICROSOFT, AccountTypes.OFFLINE), AccountTypes.ALL)
    }

    private class TestAccount(username: String, override var state: AccountStates = AccountStates.UNCHECKED) : Account(username, null) {
        override val id = username
        override val type = ResourceLocation("libreblock", "test_account")
        override val properties = PlayerProperties()
        override val uuid: UUID = UUID.randomUUID()
        override val capabilities: Set<AccountCapabilities> = AccountCapabilities.set()

        override fun join(serverId: String) = Unit
        override fun logout() = Unit
        override fun check(latch: AbstractLatch?) = Unit
    }
}
