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

package org.libreblock.data.accounts.types.microsoft

import com.fasterxml.jackson.databind.JsonNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.util.account.microsoft.MicrosoftAPIException
import org.libreblock.util.account.microsoft.minecraft.MinecraftAPIException
import org.libreblock.util.account.microsoft.xbox.XboxAPIException
import org.libreblock.util.account.minecraft.MinecraftTokens
import org.libreblock.util.http.exceptions.AuthenticationException
import org.libreblock.util.http.exceptions.HTTPException
import org.libreblock.util.json.Jackson
import java.io.IOException
import java.lang.reflect.Modifier
import java.net.http.HttpTimeoutException
import java.util.*
import kotlin.time.Instant

class MicrosoftAccountTest {
    private val expires = Instant.fromEpochSeconds(1_000_000)

    private fun account() = MicrosoftAccount(
        uuid = UUID.fromString("00000000-0000-4000-8000-000000000001"),
        storage = null,
        username = "Test",
        msa = MicrosoftTokens("msa-access", "msa-refresh", expires),
        minecraft = MinecraftTokens("cached-access", expires),
        properties = PlayerProperties(),
    )

    @Test
    fun `the session join does not wait on the account lock a check or refresh holds`() {
        assertFalse(Modifier.isSynchronized(MicrosoftAccount::class.java.getMethod("join", String::class.java).modifiers))
        assertTrue(Modifier.isSynchronized(MicrosoftAccount::class.java.getMethod("refreshSession").modifiers))
    }

    @Test
    fun `the session token expiry is the cached token's`() {
        assertEquals(expires, account().sessionExpires)
    }

    @Test
    fun `only the tokens are saved`() {
        val tree = Jackson.MAPPER.valueToTree<JsonNode>(account())
        assertFalse(tree.has("sessionExpires"))
        assertTrue(tree.has("minecraft"))
        assertTrue(tree.has("msa"))
    }

    @Test
    fun `only the account service refusing the tokens asks to sign in again`() {
        for (status in listOf(400, 401, 403)) {
            assertTrue(MicrosoftAccount.isRejection(MicrosoftAPIException(status, null)), "microsoft $status")
            assertTrue(MicrosoftAccount.isRejection(XboxAPIException(status, null)), "xbox $status")
            assertTrue(MicrosoftAccount.isRejection(MinecraftAPIException(status, null)), "minecraft $status")
        }
        assertTrue(MicrosoftAccount.isRejection(AuthenticationException(401)))
    }

    @Test
    fun `server errors, rate limits and network failures keep the account`() {
        for (status in listOf(408, 429, 500, 502, 503, 504)) {
            assertFalse(MicrosoftAccount.isRejection(MicrosoftAPIException(status, null)), "microsoft $status")
            assertFalse(MicrosoftAccount.isRejection(XboxAPIException(status, null)), "xbox $status")
            assertFalse(MicrosoftAccount.isRejection(MinecraftAPIException(status, null)), "minecraft $status")
            assertFalse(MicrosoftAccount.isRejection(HTTPException(status)), "http $status")
        }
        assertFalse(MicrosoftAccount.isRejection(IOException("unreachable")))
        assertFalse(MicrosoftAccount.isRejection(HttpTimeoutException("timed out")))
        assertFalse(MicrosoftAccount.isRejection(IllegalArgumentException("unexpected body")))
    }
}
