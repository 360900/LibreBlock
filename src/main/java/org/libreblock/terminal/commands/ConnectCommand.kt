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

package org.libreblock.terminal.commands

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.client.Client
import org.libreblock.client.JoinPreload
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.server.ServerData
import org.libreblock.commands.nodes.ArgumentNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.parser.brigadier.string.StringParser
import org.libreblock.commands.stack.print.PrintTarget
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.data.accounts.Account
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.status.StatusSession
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.DNSUtil

object ConnectCommand : Command {
    override var node = LiteralNode("connect")
        .addChild(ArgumentNode("address", StringParser(StringParser.StringModes.QUOTED), allowArguments = true) { stack ->
            val address = stack.get<String>("address")!!
            val version = stack.get<String>("version")?.let { ViaTranslation.version(it) ?: throw CommandException("Unknown version $it") }
            val account = AccountProfileManager.selected.selected ?: throw CommandException("No account selected!")
            connected()?.let { throw CommandException(it) }
            DefaultThreadPool += add@{
                if (version == null) {
                    stack.print.print("Pinging server to get version...")
                    val ping = StatusSession(address)
                    ping::status.observe(this) { if (it == null) return@observe; connect(stack.print, address, ping.connection!!.address, account, it.protocolId ?: ProtocolDefinition.PROTOCOL_VERSION) }
                    ping::error.observe(this) { if (it != null) stack.print.print("Could not ping $address: ${it.message ?: it}") }
                    ping.ping()
                    return@add
                }

                val resolved = try {
                    DNSUtil.resolve(address).first()
                } catch (error: IllegalArgumentException) {
                    stack.print.print("Invalid address $address: ${error.message}")
                    return@add
                }
                connect(stack.print, address, resolved, account, version.protocolId)
            }
        }.addChild(ArgumentNode("version", StringParser(StringParser.StringModes.QUOTED), executable = true)))


    private fun connect(print: PrintTarget, typed: String, address: ServerAddress, account: Account, protocol: Int) {
        print.print("Connecting to $address")

        val create = { create(typed, address, account, protocol) }
        if (RenderingOptions.disabled) {
            create().connect()
            return
        }

        val client = try {
            Client.obtain(SelectedProfiles())
        } catch (error: Throwable) {
            if (!ClientCrashes.warnWindowFailure(error)) throw error
            return
        }
        client.afterStartup {
            // Another connection may have started since the command was typed.
            val busy = connected(client)
            if (busy != null) print.print(busy) else client.connect(create)
        }
    }

    internal fun create(typed: String, address: ServerAddress, account: Account, protocol: Int, profiles: SelectedProfiles = SelectedProfiles()): PlaySession {
        val version = Versions[VersionLoader.VANILLA]!!
        val session = JoinPreload.join(Client.active?.preload, profiles, version) { preload ->
            PlaySession(NetworkConnection(address, true, DNSUtil.fixAddress(typed), serverProtocol = protocol), account, version, profiles, preload = preload) // TODO: native network
        }
        return session.apply { server = ServerData(address.toString(), address.toString()).also { it.answered(protocol) } }
    }

    /** Why the client can not connect now, or null. Without a window several sessions may run at once. */
    private fun connected(client: Client? = Client.active): String? {
        val session = client?.session ?: return null
        return "Already connected to ${session.connection.identifier}. Run disconnect first."
    }
}
