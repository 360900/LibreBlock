/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.login

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.accounts.SessionExpiredException
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIError
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIException
import org.libreblock.util.http.exceptions.AuthenticationException
import java.io.IOException
import java.util.*

class SessionJoinTest {

    private class JoinAccount(var onJoin: (String) -> Unit) : Account("Test", null) {
        override val id = "join"
        override val type = libreblock("join_account")
        override val properties: PlayerProperties? = null
        override val uuid = UUID(0, 1)
        override val capabilities = AccountCapabilities.set(AccountCapabilities.ENCRYPTION)
        override fun join(serverId: String) = onJoin(serverId)
        override fun logout() = Unit
        override fun check(latch: AbstractLatch?) = Unit
    }

    private fun refused(error: String, status: Int = 403) = MinecraftAPIException(status, MinecraftAPIError("/session/minecraft/join", errorType = error, error = error, errorMessage = error))

    @Test
    fun `a successful join leaves the account state alone`() {
        val joins = mutableListOf<String>()
        val account = JoinAccount { joins += it }

        EncryptionS2CP.joinSession(account, "hash")

        assertEquals(listOf("hash"), joins)
        assertEquals(AccountStates.UNCHECKED, account.state)
    }

    @Test
    fun `a refused token marks the account expired`() {
        for (failure in listOf(refused("InvalidCredentialsException"), refused("ForbiddenOperationException"), AuthenticationException(401))) {
            val account = JoinAccount { throw failure }

            val error = assertThrows(SessionExpiredException::class.java) { EncryptionS2CP.joinSession(account, "hash") }

            assertSame(failure, error.cause)
            assertEquals(AccountStates.EXPIRED, account.state)
        }
    }

    @Test
    fun `a successful join after an expired one clears the expired state`() {
        val account = JoinAccount { throw refused("InvalidCredentialsException") }
        assertThrows(SessionExpiredException::class.java) { EncryptionS2CP.joinSession(account, "hash") }
        account.onJoin = {}

        EncryptionS2CP.joinSession(account, "hash")

        assertEquals(AccountStates.WORKING, account.state)
    }

    @Test
    fun `other failures are passed on unchanged`() {
        for (failure in listOf(refused("AuthenticationUnavailableException", 503), refused("UserBannedException"), AuthenticationException(503), IOException("down"))) {
            val account = JoinAccount { throw failure }

            val error = assertThrows(Exception::class.java) { EncryptionS2CP.joinSession(account, "hash") }

            assertSame(failure, error)
            assertEquals(AccountStates.UNCHECKED, account.state)
        }
    }
}
