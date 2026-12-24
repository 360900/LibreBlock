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
import com.viaversion.viaversion.api.minecraft.item.DataItem
import com.viaversion.viaversion.api.protocol.ProtocolManager
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.protocol.version.VersionType
import com.viaversion.viaversion.api.type.Types
import com.viaversion.viaversion.commands.ViaCommandHandler
import com.viaversion.viaversion.protocol.ProtocolManagerImpl
import com.viaversion.viaversion.protocol.ProtocolPipelineImpl
import com.viaversion.viaversion.protocols.v1_17_1to1_18.packet.ClientboundPackets1_18
import com.viaversion.viaversion.protocols.v1_18_2to1_19.Protocol1_18_2To1_19
import com.viaversion.viaversion.protocols.v1_18_2to1_19.packet.ClientboundPackets1_19
import com.viaversion.viaversion.connection.UserConnectionImpl
import io.netty.channel.Channel
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.ServerConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.VersionTypes
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** The embedded ViaVersion, which lets this client (protocol 778 only) join servers of older releases by translating every packet between the two protocols. */
object ViaTranslation {
    val CLIENT: ProtocolVersion get() = ProtocolVersion.getProtocol(ProtocolDefinition.PROTOCOL_VERSION)

    @Volatile
    private var loaded = false

    private val INTRODUCED = mapOf(minecraft("zombie_nautilus_variant") to ProtocolVersion.v1_21_11)

    private val ATTACK_RANGE = minecraft("attack_range")
    private val TOOLTIP_DISPLAY = minecraft("tooltip_display")
    private val CUSTOM_DATA = minecraft("custom_data")

    /** Stone's numeric id before 1.13. */
    private const val OLD_STONE = 1

    /** Prefix of the keys ViaVersion keeps its notes under in the custom data. */
    private const val NOTE = "VV|"

    /** Whether a server announcing [protocol] can be joined through the translation: an older release that ViaVersion has a path to (1.8 and later, except 1.9.1). */
    fun supports(protocol: Int): Boolean {
        if (protocol == ProtocolDefinition.PROTOCOL_VERSION || !ProtocolVersion.isRegistered(VersionType.RELEASE, protocol)) return false
        val version = ProtocolVersion.getProtocol(VersionType.RELEASE, protocol)
        if (version.olderThan(ProtocolVersion.v1_8) || !version.olderThan(CLIENT)) return false
        load()
        return Via.getManager().protocolManager.getProtocolPath(CLIENT, version) != null
    }

    /** Whether the server behind [connection] is joined through the translation and older than [release]. */
    fun older(connection: ServerConnection, release: ProtocolVersion) = older(connection.serverProtocol, release)

    private fun older(protocol: Int, release: ProtocolVersion) = supports(protocol) && ProtocolVersion.getProtocol(VersionType.RELEASE, protocol).olderThan(release)

    /** The protocol of the release called [name] (1.8.9, 1.20.4), this client's own included; null when it can not be joined. */
    fun protocol(name: String): Int? {
        if (name == VersionLoader.VANILLA) return ProtocolDefinition.PROTOCOL_VERSION
        val version: ProtocolVersion = ProtocolVersion.getClosest(name) ?: return null
        if (version.versionType != VersionType.RELEASE) return null
        return version.version.takeIf { supports(it) }
    }

    /** The version called [name], also an older release that only the translation knows; it then speaks this client's packets. */
    fun version(name: String): Version? {
        Versions[name]?.let { return it }
        val protocol = protocol(name.lowercase()) ?: return null
        val own = Versions[VersionLoader.VANILLA] ?: return null
        return Version(name.lowercase(), protocol, protocol, VersionTypes.RELEASE, lazy { own.s2c to own.c2s })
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

    /** Whether a server speaking [protocol] has the smithing table with two inputs (1.16 to 1.19.4), a menu this client lacks: the translation opens it as an anvil. */
    fun opensSmithingAsAnvil(protocol: Int) = older(protocol, ProtocolVersion.v1_20) && !older(protocol, ProtocolVersion.v1_16)

    /** Whether a server speaking [protocol] leaves picking an item to the client: the pick requests are newer (1.21.4), the translation drops them. */
    fun picksOnClient(protocol: Int) = older(protocol, ProtocolVersion.v1_21_4)

    /** Whether the release behind [protocol] has the item with this client's id [item]; the translation would hand the server another one. */
    fun hasItem(protocol: Int, item: Int): Boolean {
        if (!supports(protocol)) return true
        var id = item
        // from this client towards the server
        for (entry in Via.getManager().protocolManager.getProtocolPath(CLIENT, ProtocolVersion.getProtocol(VersionType.RELEASE, protocol)) ?: return true) {
            val mappings = entry.protocol().mappingData?.itemMappings
            if (mappings != null) {
                id = mappings.inverse().getNewId(id)
                if (id < 0) return false
            } else if (entry.outputProtocolVersion().olderThan(ProtocolVersion.v1_13)) {
                // No id tables between these; the translation hands stone over for what is newer. An id here holds the damage in its lower four bits.
                val rewriter = entry.protocol().itemRewriter ?: continue
                val old = rewriter.handleItemToServer(UserConnectionImpl(null, true), DataItem(id shr 4, 1, (id and 0xF).toShort(), null)) ?: continue
                if (old.identifier() == OLD_STONE && id shr 4 != OLD_STONE) return false
            }
        }
        return true
    }

    /** [components] of a stack without what the translation adds to it for servers older than 1.21.4: its notes, an attack range and a tooltip display that hides nothing. */
    fun original(components: ItemComponents): ItemComponents {
        val added = LinkedHashMap(components.added)
        added -= ATTACK_RANGE
        val display = added[TOOLTIP_DISPLAY] as? Map<*, *>
        if (display != null && display["hide_tooltip"] != true && (display["hidden_components"] as? Collection<*>).isNullOrEmpty()) added -= TOOLTIP_DISPLAY
        val data = added[CUSTOM_DATA] as? Map<*, *>
        if (data != null) {
            val own = data.filterKeys { !it.toString().startsWith(NOTE) }
            if (own.isEmpty()) added -= CUSTOM_DATA else added[CUSTOM_DATA] = own
        }
        return components.copy(added = added)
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
        val protocol = manager.protocolManager.getProtocol(Protocol1_18_2To1_19::class.java) ?: throw IllegalStateException("No translation from 1.18.2 to 1.19")
        updateAcknowledgedDigging(manager.protocolManager, protocol)
        loaded = true
        Log.log(LogMessageType.NETWORK, LogLevels.VERBOSE) { "ViaVersion ${Via.getPlatform().pluginVersion} loaded in ${(System.nanoTime() - start) / 1_000_000} ms" }
    }

    /**
     * Servers from 1.14.4 to 1.18.2 name the block left after digging only in their digging acknowledgement, which the translation drops: it becomes a block update.
     * The success flag does not tell a refusal: refused digging that ends is flagged successful, with the block still there.
     */
    internal fun updateAcknowledgedDigging(manager: ProtocolManager, protocol: Protocol1_18_2To1_19) {
        manager.completeMappingDataLoading(protocol.javaClass) // a loader thread registers the protocol's own packets, which fails on one that is already there
        protocol.registerClientbound(ClientboundPackets1_18.BLOCK_BREAK_ACK, ClientboundPackets1_19.BLOCK_UPDATE, { packet ->
            packet.passthrough(Types.BLOCK_POSITION1_14)
            packet.write(Types.VAR_INT, protocol.mappingData!!.getNewBlockStateId(packet.read(Types.VAR_INT)))
            packet.read(Types.VAR_INT) // action
            packet.read(Types.BOOLEAN) // successful
        }, true)
    }

    /** Puts the translation to a server speaking [protocol] between the framing and the packet codec of [channel]; [client] answers an old server's key exchange. */
    fun inject(channel: Channel, protocol: Int, client: NettyClient?): UserConnection {
        load()
        val user = TranslatedConnection(channel)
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
