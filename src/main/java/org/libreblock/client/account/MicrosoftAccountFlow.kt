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

import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.data.accounts.types.microsoft.MicrosoftAccount
import org.libreblock.util.account.microsoft.AuthenticationResponse
import org.libreblock.util.account.microsoft.DeviceCodeLogin
import org.libreblock.util.account.microsoft.MicrosoftOAuthUtils
import org.libreblock.util.account.microsoft.code.MicrosoftDeviceCode

class MicrosoftAccountFlow(
    private val profile: AccountProfile,
    private val obtainDeviceCode: ((MicrosoftDeviceCode) -> Unit, (Throwable) -> Unit, (AuthenticationResponse) -> Unit) -> DeviceCodeLogin = MicrosoftOAuthUtils::obtainDeviceCodeAsync,
    private val login: (AuthenticationResponse) -> MicrosoftAccount = { MicrosoftOAuthUtils.loginToMicrosoftAccount(it) },
) {
    enum class Stage {
        IDLE,
        OBTAINING_CODE,
        WAITING,
        LOGGING_IN,
        DONE,
        ERROR,
    }

    @Volatile
    var stage: Stage = Stage.IDLE
        private set

    @Volatile
    var deviceCode: MicrosoftDeviceCode? = null
        private set

    @Volatile
    var error: Throwable? = null
        private set

    @Volatile
    var account: MicrosoftAccount? = null
        private set

    @Volatile
    private var cancelled = false

    @Volatile
    private var request: DeviceCodeLogin? = null

    fun start() {
        request?.cancel()
        cancelled = false
        error = null
        account = null
        deviceCode = null
        stage = Stage.OBTAINING_CODE
        val request = obtainDeviceCode(::onDeviceCode, ::fail, ::onAuthentication)
        this.request = request
        if (cancelled) request.cancel()
    }

    /** Ends the sign-in: the server is not asked again. */
    fun cancel() {
        cancelled = true
        request?.cancel()
    }

    private fun onDeviceCode(code: MicrosoftDeviceCode) {
        if (cancelled) return
        deviceCode = code
        stage = Stage.WAITING
    }

    private fun onAuthentication(response: AuthenticationResponse) {
        if (cancelled) return
        stage = Stage.LOGGING_IN
        try {
            val account = login(response)
            if (cancelled) return
            AccountService.add(profile, account)
            this.account = account
            stage = Stage.DONE
        } catch (exception: Throwable) {
            fail(exception)
        }
    }

    private fun fail(exception: Throwable) {
        if (cancelled) return
        error = exception
        stage = Stage.ERROR
    }
}
