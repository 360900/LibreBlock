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

package org.libreblock.util.account.microsoft

import org.junit.jupiter.api.Test
import org.libreblock.client.account.MicrosoftAccountFlow
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.util.account.microsoft.code.MicrosoftDeviceCode
import java.net.URI
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class DeviceCodeLoginTest {
    private val scheduled = ArrayList<() -> Unit>()
    private var obtained = 0
    private var checks = 0
    private var answer: () -> AuthenticationResponse? = { null }
    private val events = ArrayList<String>()
    private lateinit var login: DeviceCodeLogin

    private fun code(expires: Int = 900) = MicrosoftDeviceCode("device", "USER-CODE", URI.create("https://microsoft.com/link").toURL(), expires, 5, "message")

    private fun response() = AuthenticationResponse(AuthenticationResponse.TokenTypes.BEARER, "scope", 3600, "access", null, "refresh")

    private fun create(expires: Int = 900, onCode: (MicrosoftDeviceCode) -> Unit = { events += "code" }, onError: (Throwable) -> Unit = { events += "error" }, onSuccess: (AuthenticationResponse) -> Unit = { events += "success" }) = DeviceCodeLogin(
        onCode, onError, onSuccess,
        obtain = { obtained++; code(expires) },
        check = { checks++; answer() },
        async = { scheduled += it },
        later = { delay, task -> assertEquals(5.seconds, delay); scheduled += task },
    ).also { login = it }

    /** Runs what is scheduled now; what that schedules waits for the next step. */
    private fun step() {
        val tasks = ArrayList(scheduled)
        scheduled.clear()
        for (task in tasks) task()
    }

    @Test
    fun `asks once per interval until the answer comes`() {
        create().start()
        repeat(4) { step() }
        assertEquals(4, checks)
        answer = ::response
        repeat(4) { step() }
        assertEquals(5, checks)
        assertEquals(listOf("code", "success"), events)
        assertTrue(scheduled.isEmpty())
    }

    @Test
    fun `a cancelled login never asks again`() {
        create().start()
        repeat(2) { step() }
        login.cancel()
        repeat(3) { step() }
        assertEquals(2, checks)
        assertEquals(listOf("code"), events)
        assertTrue(scheduled.isEmpty())
    }

    @Test
    fun `cancelled before the code arrives it does not ask at all`() {
        create().start()
        login.cancel()
        repeat(2) { step() }
        assertEquals(0, obtained)
        assertEquals(0, checks)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `an answer after the cancel is dropped`() {
        create().start()
        answer = { login.cancel(); response() }
        repeat(2) { step() }
        assertEquals(1, checks)
        assertEquals(listOf("code"), events)
        assertTrue(scheduled.isEmpty())
    }

    @Test
    fun `a refusal ends the login`() {
        create().start()
        answer = { throw IllegalStateException("declined") }
        repeat(3) { step() }
        assertEquals(1, checks)
        assertEquals(listOf("code", "error"), events)
    }

    @Test
    fun `an expired code ends the login`() {
        create(expires = -1).start()
        repeat(3) { step() }
        assertEquals(1, checks)
        assertEquals(listOf("code", "error"), events)
    }

    @Test
    fun `closing the sign-in flow stops the requests`() {
        val profile = AccountProfile()
        val flow = MicrosoftAccountFlow(profile, obtainDeviceCode = { code, error, success -> create(onCode = code, onError = error, onSuccess = success).apply { start() } }, login = { error("closed") })
        flow.start()
        repeat(3) { step() }
        assertEquals(MicrosoftAccountFlow.Stage.WAITING, flow.stage)
        flow.cancel()
        repeat(3) { step() }
        assertEquals(3, checks)
        assertNull(profile.selected)
    }

    @Test
    fun `a flow started again gives up its first code`() {
        val flow = MicrosoftAccountFlow(AccountProfile(), obtainDeviceCode = { code, error, success -> create(onCode = code, onError = error, onSuccess = success).apply { start() } }, login = { error("no answer") })
        flow.start()
        step()
        flow.start()
        repeat(3) { step() }
        assertEquals(2, obtained)
        assertEquals(1 + 3, checks)
    }
}
