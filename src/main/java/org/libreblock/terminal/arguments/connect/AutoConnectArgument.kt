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

package org.libreblock.terminal.arguments.connect

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.shutdown.AbstractShutdownReason
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.string.WhitespaceUtil.removeWhitespaces
import org.libreblock.client.Client
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class AutoConnectArgument(val connect: () -> AutoConnectFactory?) : OptionGroup() {
    val version by option("--protocol-version").default(Versions.AUTOMATIC.name) // Versions might not be loaded yet
    val account by option("--account")

    val requested: Boolean get() = connect.invoke() != null

    private fun getAccount(): Account {
        val profile = AccountProfileManager.selected
        val account = this.account
        if (account == null) {
            profile.selected?.let { return it }

            var name = System.getProperty("user.name").removeWhitespaces()
            if (name.isBlank()) {
                name = "unknown"
            }
            Log.log(LogMessageType.AUTO_CONNECT, LogLevels.INFO) { "No account specified, using temporary offline account: $name" }
            return OfflineAccount(name, null)
        }
        return resolve(profile.entries, account)
    }


    fun connect() {
        val version = Versions[version] ?: throw IllegalArgumentException("No such protocol version: $version")

        val connect = connect.invoke() ?: return
        val account = getAccount()

        Log.log(LogMessageType.AUTO_CONNECT, LogLevels.INFO) { "Checking account $account..." }
        try {
            account.tryCheck(null)
        } catch (error: Throwable) { // only a server that authenticates needs a working account
            Log.log(LogMessageType.AUTO_CONNECT, LogLevels.WARN) { "Could not check account $account: $error" }
        }

        fun create(): PlaySession {
            val session = connect.create(version, account)
            if (RenderingOptions.disabled) {
                session::state.observe(this) {
                    if (it.disconnected) {
                        Log.log(LogMessageType.AUTO_CONNECT, LogLevels.INFO) { "Disconnected from server, exiting..." }
                        ShutdownManager.shutdown()
                    }
                }
                session::error.observe(this) { ShutdownManager.shutdown(reason = AbstractShutdownReason.CRASH) }
            }
            return session
        }

        if (RenderingOptions.disabled) {
            try {
                create().connect()
            } catch (error: Throwable) {
                Log.log(LogMessageType.AUTO_CONNECT, LogLevels.FATAL) { error }
                ShutdownManager.shutdown(error.message, AbstractShutdownReason.CRASH)
            }
            return
        }
        Client.obtain(SelectedProfiles()).connect(::create, quickPlay = true)
    }

    companion object {

        /** The stored account with the id [requested], else a temporary offline account with that name (doc/Headless.md). */
        fun resolve(entries: Map<String, Account>, requested: String): Account {
            entries[requested]?.let { return it }
            Log.log(LogMessageType.AUTO_CONNECT, LogLevels.INFO) { "Account $requested not found, using temporary offline account: $requested" }
            return OfflineAccount(requested, null)
        }
    }
}
