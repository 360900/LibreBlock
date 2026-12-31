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

import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.shutdown.AbstractShutdownReason
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.string.WhitespaceUtil.removeWhitespaces
import org.libreblock.client.Client
import org.libreblock.client.DisconnectMessages
import org.libreblock.client.account.AccountRefresh
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** [refresh] keeps the command-line account's token fresh while no client watches it as the selected account. */
class AutoConnectArgument(
    private val refresh: AccountRefresh = AccountRefresh(),
    private val shutdown: (AbstractShutdownReason) -> Unit = { ShutdownManager.shutdown(reason = it) },
    val connect: () -> AutoConnectFactory?,
) : OptionGroup() {
    val version by option("--protocol-version", help = "Game version to join with, found out by itself by default").default(Versions.AUTOMATIC.name) // Versions might not be loaded yet
    val account by option("--account", help = "Id of a saved account, or a name to play offline")

    val requested: Boolean get() = connect.invoke() != null

    private fun getAccount(profile: AccountProfile): Account {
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


    /** Selects the account of the command line without joining: for a client that was started again. */
    fun select(profile: AccountProfile = AccountProfileManager.selected) {
        profile.use(resolve(profile.entries, account ?: return))
    }

    /** Starts the join once the startup assets are loaded, with the account's cached token: login never waits on the account service. */
    fun connect() {
        val connect = connect.invoke()
        val version = (if (connect == null) Versions[version] else connect.version(version)) ?: throw UsageError("no such protocol version: $version", "--protocol-version")
        if (connect == null) return
        val profile = AccountProfileManager.selected
        val account = getAccount(profile)
        watch(account, profile)

        fun create(): PlaySession {
            val session = connect.create(version, account)
            if (RenderingOptions.disabled) exitWith(session)
            return session
        }

        if (RenderingOptions.disabled) {
            try {
                create().connect()
            } catch (error: Throwable) {
                logFailure(error)
                ShutdownManager.shutdown(error.message, AbstractShutdownReason.CRASH)
            }
            return
        }
        val client = Client.active ?: Client.obtain(SelectedProfiles())
        client.afterStartup { client.connect(::create, quickPlay = true) }
    }

    /** Without a window the process ends with [session]: with 0 when this side left, else with an error, after a line that tells why. */
    internal fun exitWith(session: PlaySession) {
        var kick: ChatComponent? = null
        var exiting = false
        session.events.listen<KickEvent> { kick = it.reason }
        session::state.observe(this) {
            if (!it.disconnected || exiting) return@observe
            exiting = true
            if (it == PlaySessionStates.ERROR) return@observe shutdown(AbstractShutdownReason.CRASH) // the session logged the error
            val reason = kick
            if (reason == null && (session.connection as? NetworkConnection)?.ended != true) {
                Log.log(LogMessageType.AUTO_CONNECT, LogLevels.INFO) { "Disconnected from server, exiting..." }
                return@observe shutdown(AbstractShutdownReason.DEFAULT)
            }
            Log.log(LogMessageType.AUTO_CONNECT, LogLevels.WARN) { BaseComponent("Disconnected from server: ", reason ?: "the server closed the connection") }
            shutdown(AbstractShutdownReason.CRASH)
        }
        session::error.observe(this) { shutdown(AbstractShutdownReason.CRASH) }
    }

    /**
     * Keeps [account]'s token fresh in the background for as long as it plays.
     * A window's client watches only the account selected in [profile], so this watches [account] whenever it is not that one, and always without a window.
     */
    internal fun watch(account: Account, profile: AccountProfile) {
        if (RenderingOptions.disabled) {
            refresh.watch(account)
            return
        }
        profile::selected.observe(this, instant = true) { selected -> refresh.watch(account.takeUnless { it === selected }) }
    }

    companion object {

        /** One line when the network ended the join, the stack trace of any other error. */
        fun logFailure(error: Throwable) {
            val reason = DisconnectMessages.joinFailed(error) ?: return Log.log(LogMessageType.AUTO_CONNECT, LogLevels.FATAL) { error }
            Log.log(LogMessageType.AUTO_CONNECT, LogLevels.WARN) { "Can not connect: $reason" }
        }

        /** The stored account with the id [requested], else a temporary offline account with that name (doc/Headless.md). */
        fun resolve(entries: Map<String, Account>, requested: String): Account {
            entries[requested]?.let { return it }
            Log.log(LogMessageType.AUTO_CONNECT, LogLevels.INFO) { "No saved account has the id of --account, using a temporary offline account with that name" }
            return OfflineAccount(requested, null)
        }
    }
}
