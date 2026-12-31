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

import com.fasterxml.jackson.databind.InjectableValues
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.config.profile.storage.StorageProfileManager.Companion.VERSION
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.accounts.types.microsoft.MicrosoftAccount
import org.libreblock.data.accounts.types.microsoft.MicrosoftTokens
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.account.minecraft.MinecraftTokens
import org.libreblock.util.account.microsoft.AuthenticationResponse
import org.libreblock.util.account.microsoft.DeviceCodeLogin
import org.libreblock.util.account.microsoft.code.MicrosoftDeviceCode
import org.libreblock.util.json.Jackson
import java.net.URL
import java.nio.file.Files
import java.util.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import org.libreblock.config.profile.storage.ProfileStorage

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
    fun `the account that is used for one start is saved once it is selected`() {
        val saved = OfflineAccount("Saved", null)
        val used = OfflineAccount("Used", null)
        val profile = AccountProfile().apply { entries[saved.id] = saved; entries[used.id] = used }
        AccountService.select(profile, saved)
        profile.use(used)
        AccountService.select(profile, used)
        assertEquals(used, profile.selected)
        assertEquals(used.id, Jackson.MAPPER.convertValue(profile, Map::class.java)["selected"])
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
    fun `removing the selected account selects a neighbour`() {
        val profile = AccountProfile()
        val (first, second, third) = listOf("First", "Second", "Third").map { AccountService.addOffline(profile, it) }
        AccountService.select(profile, second)

        AccountService.remove(profile, second)
        assertEquals(third, profile.selected)
        AccountService.remove(profile, third)
        assertEquals(first, profile.selected)
    }

    @Test
    fun `removing another account keeps the selection`() {
        val profile = AccountProfile()
        val (first, second) = listOf("First", "Second").map { AccountService.addOffline(profile, it) }

        AccountService.remove(profile, first)
        assertEquals(second, profile.selected)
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

    @Test
    fun `add offline account`() {
        val profile = AccountProfile()

        val account = AccountService.addOffline(profile, "Test")

        assertEquals(account, profile.entries["Test"])
        assertEquals(account, profile.selected)
    }

    @Test
    fun `save and load account round trip`() {
        val directory = Files.createTempDirectory("libreblock-accounts").toFile()
        try {
            val storage = FileStorage("test", AccountProfileManager, directory.resolve("test.json"))
            val profile = AccountProfile(storage)
            storage.profile = profile
            val account = AccountService.addOffline(profile, "Test")

            val tree = Jackson.MAPPER.valueToTree<ObjectNode>(profile)
            tree.put(VERSION, AccountProfileManager.latestVersion)

            val loadedStorage = FileStorage("test", AccountProfileManager, directory.resolve("loaded.json"))
            val loaded = AccountProfile(loadedStorage)
            loadedStorage.profile = loaded
            AccountProfileManager.unsafeUpdate(loaded, tree)

            val loadedAccount = loaded.entries[account.id]
            assertTrue(loadedAccount is OfflineAccount)
            assertEquals(account.username, loadedAccount?.username)
            assertEquals(loadedAccount, loaded.selected)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `an offline account has the offline uuid of its name, also when another one was stored`() {
        val account = OfflineAccount("Tester", null)
        assertEquals(UUID.fromString("f3d28cb0-7225-3cb1-baeb-2dadd2be89ae"), account.uuid)
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(account)
        tree.put("uuid", "00000000-0000-0001-0000-000000000000")
        val reader = Jackson.MAPPER.reader(InjectableValues.Std().addValue(ProfileStorage::class.java, null))
        assertEquals(account.uuid, reader.forType(OfflineAccount::class.java).readValue<OfflineAccount>(tree).uuid)
    }

    @Test
    fun `microsoft flow publishes device code and signs in`() {
        val profile = AccountProfile()
        var codeCallback: ((MicrosoftDeviceCode) -> Unit)? = null
        var successCallback: ((AuthenticationResponse) -> Unit)? = null
        var errorCallback: ((Throwable) -> Unit)? = null
        val account = microsoftAccount()
        val flow = MicrosoftAccountFlow(
            profile,
            obtainDeviceCode = { code, error, success ->
                codeCallback = code
                errorCallback = error
                successCallback = success
                DeviceCodeLogin(code, error, success)
            },
            login = { account },
        )

        flow.start()
        assertEquals(MicrosoftAccountFlow.Stage.OBTAINING_CODE, flow.stage)

        val code = MicrosoftDeviceCode("device", "USER-CODE", URL("https://microsoft.com/link"), 900, 5, "message")
        codeCallback!!.invoke(code)
        assertEquals(MicrosoftAccountFlow.Stage.WAITING, flow.stage)
        assertEquals(code, flow.deviceCode)

        successCallback!!.invoke(response())
        assertEquals(MicrosoftAccountFlow.Stage.DONE, flow.stage)
        assertEquals(account, flow.account)
        assertEquals(account, profile.selected)
        assertEquals(account, profile.entries[account.id])
    }

    @Test
    fun `microsoft flow reports errors and ignores cancelled callbacks`() {
        val profile = AccountProfile()
        var codeCallback: ((MicrosoftDeviceCode) -> Unit)? = null
        var successCallback: ((AuthenticationResponse) -> Unit)? = null
        var errorCallback: ((Throwable) -> Unit)? = null
        val flow = MicrosoftAccountFlow(
            profile,
            obtainDeviceCode = { code, error, success ->
                codeCallback = code
                errorCallback = error
                successCallback = success
                DeviceCodeLogin(code, error, success)
            },
            login = { error("should not log in") },
        )

        flow.start()
        val error = IllegalStateException("denied")
        errorCallback!!.invoke(error)
        assertEquals(MicrosoftAccountFlow.Stage.ERROR, flow.stage)
        assertEquals(error, flow.error)

        flow.cancel()
        codeCallback!!.invoke(MicrosoftDeviceCode("device", "USER-CODE", URL("https://microsoft.com/link"), 900, 5, "message"))
        successCallback!!.invoke(response())
        assertEquals(MicrosoftAccountFlow.Stage.ERROR, flow.stage)
        assertNull(profile.selected)
    }

    private fun response() = AuthenticationResponse(AuthenticationResponse.TokenTypes.BEARER, "scope", 3600, "access", null, "refresh")

    private fun microsoftAccount(): MicrosoftAccount {
        val now = Clock.System.now()
        return MicrosoftAccount(
            uuid = UUID.randomUUID(),
            storage = null,
            username = "Test",
            msa = MicrosoftTokens("access", "refresh", now + 1.hours),
            minecraft = MinecraftTokens("access", now + 1.hours),
            properties = PlayerProperties(),
        )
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
