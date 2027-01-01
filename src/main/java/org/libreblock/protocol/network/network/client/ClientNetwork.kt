/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.network.client

import com.viaversion.viaversion.api.connection.UserConnection
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.packet.receiver.PacketReceiver
import org.libreblock.protocol.network.network.client.netty.packet.sender.PacketSender
import org.libreblock.protocol.network.network.client.netty.pipeline.ConfigurationHold
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.protocol.encryption.LoginKeyExchange
import javax.crypto.Cipher
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

interface ClientNetwork {
    val connection: NetworkConnection
    val encrypted: Boolean
    val detached: Boolean

    val compressionThreshold: Int

    var pendingLoginExchange: LoginKeyExchange?
    var pendingCompression: Int?
    var loginKeyReceived: Boolean
    var loginKeySent: Boolean
    var loginKeyPending: Boolean

    val receiver: PacketReceiver
    val sender: PacketSender

    fun connect()
    fun disconnect()
    fun detach()

    /** Closes for a server transfer: reading and dispatching stop, packets already sent leave first, in the current phase. */
    fun handOff() = disconnect()

    fun setupEncryption(encrypt: Cipher, decrypt: Cipher)
    fun setupCompression(threshold: Int)
    fun applyInboundOptions(options: Byte)
    fun applyOutboundOptions(options: Byte)

    fun send(packet: C2SPacket) = sender.send(packet)
    fun forceSend(packet: C2SPacket)

    val translation: UserConnection? get() = null

    /** See [org.libreblock.protocol.ServerConnection.know]; keeps its place among the packets sent. */
    fun know(item: ViaItem) = Unit

    /** Runs [task] on the thread that handles inbound packets, after the read in progress; dropped once the connection is closed. */
    fun execute(task: () -> Unit)

    /** Runs [task] on the thread that handles inbound packets, after the read in progress, also once the connection is closed; at once without one. */
    fun serial(task: () -> Unit) = task()

    /**
     * Leaves everything the server sends from now on undecoded until [finish] ran, see [ConfigurationHold]. Called by the handler of the finished configuration.
     * Null if nothing can be held back: [finish] is left to the caller then.
     */
    fun hold(limit: Long = ConfigurationHold.LIMIT, capacity: Long = ConfigurationHold.CAPACITY, playLimit: Long = ConfigurationHold.PLAY_LIMIT, finish: () -> Unit): ConfigurationHold? = null

    fun handleError(error: Throwable)
}
