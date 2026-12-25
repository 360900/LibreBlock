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

package org.libreblock.util.logging

import org.libreblock.client.crash.CrashReport
import org.libreblock.test.LogCapture
import org.libreblock.util.account.microsoft.AuthenticationResponse
import org.libreblock.util.account.microsoft.DeviceCodeLogin
import org.libreblock.util.account.microsoft.code.MicrosoftDeviceCode
import org.libreblock.util.account.microsoft.minecraft.MinecraftProfile
import org.libreblock.util.account.minecraft.MinecraftTokens
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.net.URI
import kotlin.time.Clock

@Test(groups = ["account"])
class LogSecretsTest {

    private fun logged(run: () -> Unit): String {
        val async = LogOptions.async
        val verbose = LogOptions.verbose
        LogOptions.async = false
        LogOptions.verbose = true
        try {
            return LogCapture.errors(run).joinToString("\n")
        } finally {
            LogOptions.async = async
            LogOptions.verbose = verbose
        }
    }

    private fun code() = MicrosoftDeviceCode("device-code-1234567890", "WXYZ7Q9KR", URI.create("https://microsoft.com/link").toURL(), 900, 5, "message")

    private fun login(check: (MicrosoftDeviceCode) -> AuthenticationResponse?) = logged {
        DeviceCodeLogin({}, {}, {}, obtain = ::code, check = check, async = { it() }, later = { _, _ -> }).start()
    }

    fun `a sign-in logs neither its code nor its tokens`() {
        val log = login { AuthenticationResponse(AuthenticationResponse.TokenTypes.BEARER, "scope", 3600, "access-token-abcdef", null, "refresh-token-abcdef") }
        assertTrue("logging in" in log, log)
        for (secret in listOf("WXYZ7Q9KR", "device-code-1234567890", "access-token-abcdef", "refresh-token-abcdef")) assertFalse(secret in log, log)
    }

    fun `an error that quotes the code or a token hides it`() {
        val tokens = MinecraftTokens("minecraft-token-abcdef", Clock.System.now())
        val log = login { throw IllegalStateException("refused $it with ${tokens.accessToken}") }
        assertTrue("refused" in log, log)
        for (secret in listOf("WXYZ7Q9KR", "device-code-1234567890", "minecraft-token-abcdef")) assertFalse(secret in log, log)
    }

    fun `a crash report that quotes a token hides it`() {
        val tokens = MinecraftTokens("minecraft-token-report", Clock.System.now())
        val text = CrashReport.of(IllegalStateException("refused with ${tokens.accessToken}"), "Test").text()
        assertTrue("refused with ${LogSecrets.HIDDEN}" in text, text)
        assertFalse(tokens.accessToken in text, text)
    }

    fun `the id of an online account is hidden, its name is not`() {
        val profile = MinecraftProfile("7f3c9a10b2d44e5f8a6b1c2d3e4f5a6b", "Somebody", null, null)
        val log = logged { Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "${profile.name} https://example.org/profile/${profile.id} ${profile.uuid}" } }
        assertTrue("Somebody" in log, log)
        assertFalse(profile.id in log, log)
        assertFalse(profile.uuid.toString() in log, log)
    }

    fun `waiting for the log includes the line that is being printed`() {
        val async = LogOptions.async
        LogOptions.async = true
        try {
            val lines = LogCapture.errors {
                Log.log(LogMessageType.OTHER, LogLevels.WARN) { "x".repeat(300_000) + "end of the long line" }
                Thread.sleep(1)
                Log.await()
            }
            assertTrue(lines.any { "end of the long line" in it })
        } finally {
            LogOptions.async = async
        }
    }
}
