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

package org.libreblock.protocol.via

import com.viaversion.viaversion.ViaManagerImpl
import com.viaversion.viaversion.api.Via
import com.viaversion.viaversion.api.connection.StorableObject
import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.protocol.version.VersionType
import com.viaversion.viaversion.commands.ViaCommandHandler
import com.viaversion.viaversion.connection.UserConnectionImpl
import com.viaversion.viaversion.protocol.ProtocolManagerImpl
import com.viaversion.viaversion.protocol.ProtocolPipelineImpl
import io.netty.channel.Channel
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** The embedded ViaVersion, which lets this client (protocol 778 only) join servers of older releases by translating every packet between the two protocols. */
object ViaTranslation {
    val CLIENT: ProtocolVersion get() = ProtocolVersion.getProtocol(ProtocolDefinition.PROTOCOL_VERSION)

    @Volatile
    private var loaded = false

    private val INTRODUCED = mapOf(minecraft("zombie_nautilus_variant") to ProtocolVersion.v1_21_11)

    /** Whether a server announcing [protocol] can be joined through the translation: an older release that ViaVersion has a path to (1.8 and later, except 1.9.1). */
    fun supports(protocol: Int): Boolean {
        if (protocol == ProtocolDefinition.PROTOCOL_VERSION || !ProtocolVersion.isRegistered(VersionType.RELEASE, protocol)) return false
        val version = ProtocolVersion.getProtocol(VersionType.RELEASE, protocol)
        if (version.olderThan(ProtocolVersion.v1_8) || !version.olderThan(CLIENT)) return false
        load()
        return Via.getManager().protocolManager.getProtocolPath(CLIENT, version) != null
    }

    /**
     * The entries of synchronized [registry] for a server speaking [protocol]. For a release older than the registry, the translation makes it up with placeholder entries
     * (the zombie nautilus variants as one `minecraft:pale` entry with the missing texture `entity/zombie_nautilus/temperate`); the client's own core pack entries replace them.
     */
    fun registryEntries(protocol: Int, registry: ResourceLocation, entries: List<Pair<ResourceLocation, Any?>>): List<Pair<ResourceLocation, Any?>> {
        val since = INTRODUCED[registry] ?: return entries
        if (!supports(protocol) || !ProtocolVersion.getProtocol(VersionType.RELEASE, protocol).olderThan(since)) return entries
        return CorePackTable.entries(registry.path).map { (name, data) -> minecraft(name) to data }
    }

    /** Starts ViaVersion once and waits until the mappings for [protocol] are loaded, so that joining does not stall the network thread. */
    fun prepare(protocol: Int) {
        load()
        val manager = Via.getManager().protocolManager
        val path = manager.getProtocolPath(CLIENT, ProtocolVersion.getProtocol(VersionType.RELEASE, protocol)) ?: throw IllegalArgumentException("No translation from ${CLIENT.name} to protocol $protocol")
        for (entry in path) manager.completeMappingDataLoading(entry.protocol().javaClass)
    }

    @Synchronized
    fun load() {
        if (loaded) return
        val start = System.nanoTime()
        Via.init(ViaManagerImpl.builder().platform(LibreBlockViaPlatform()).injector(LibreBlockViaInjector).loader(LibreBlockViaLoader).commandHandler(ViaCommandHandler(false)).build())
        Via.getPlatform().conf.reload()
        val manager = Via.getManager() as ViaManagerImpl
        manager.init()
        manager.onServerLoaded()
        manager.protocolManager.setMaxProtocolPathSize(Int.MAX_VALUE)
        manager.protocolManager.setMaxPathDeltaIncrease(-1)
        (manager.protocolManager as ProtocolManagerImpl).refreshVersions()
        loaded = true
        Log.log(LogMessageType.NETWORK, LogLevels.VERBOSE) { "ViaVersion ${Via.getPlatform().pluginVersion} loaded in ${(System.nanoTime() - start) / 1_000_000} ms" }
    }

    /** Puts the translation to a server speaking [protocol] between the framing and the packet codec of [channel]; [client] answers an old server's key exchange. */
    fun inject(channel: Channel, protocol: Int, client: NettyClient?): UserConnection {
        load()
        val user = UserConnectionImpl(channel, true)
        ProtocolPipelineImpl(user)
        user.put(Target(ProtocolVersion.getProtocol(VersionType.RELEASE, protocol), client))
        val pipeline = channel.pipeline()
        pipeline.addBefore(PacketDecoder.NAME, ViaDecoder.NAME, ViaDecoder(user))
        pipeline.addBefore(PacketDecoder.NAME, ViaInboundArrays.NAME, ViaInboundArrays())
        pipeline.addBefore(PacketEncoder.NAME, ViaOutboundArrays.NAME, ViaOutboundArrays())
        pipeline.addBefore(PacketEncoder.NAME, ViaEncoder.NAME, ViaEncoder(user))
        return user
    }

    class Target(val version: ProtocolVersion, val client: NettyClient?) : StorableObject
}
