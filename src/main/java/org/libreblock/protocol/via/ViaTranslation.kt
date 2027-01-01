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

import com.viaversion.nbt.stringified.SNBT
import com.viaversion.nbt.tag.CompoundTag
import com.viaversion.nbt.tag.StringTag
import com.viaversion.viaversion.ViaManagerImpl
import com.viaversion.viaversion.api.Via
import com.viaversion.viaversion.api.connection.StorableObject
import com.viaversion.viaversion.api.connection.UserConnection
import com.viaversion.viaversion.api.data.entity.EntityTracker
import com.viaversion.viaversion.api.minecraft.item.StructuredItem
import com.viaversion.viaversion.api.protocol.Protocol
import com.viaversion.viaversion.api.protocol.ProtocolManager
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.protocol.version.VersionType
import com.viaversion.viaversion.api.type.Types
import com.viaversion.viaversion.api.type.types.chunk.ChunkType1_18
import com.viaversion.viaversion.commands.ViaCommandHandler
import com.viaversion.viaversion.connection.UserConnectionImpl
import com.viaversion.viaversion.libs.gson.JsonArray
import com.viaversion.viaversion.libs.gson.JsonElement
import com.viaversion.viaversion.libs.gson.JsonObject
import com.viaversion.viaversion.libs.gson.JsonPrimitive
import com.viaversion.viaversion.protocol.ProtocolManagerImpl
import com.viaversion.viaversion.protocol.ProtocolPipelineImpl
import com.viaversion.viaversion.protocols.v1_10to1_11.data.EntityMappings1_11
import com.viaversion.viaversion.protocols.v1_11_1to1_12.Protocol1_11_1To1_12
import com.viaversion.viaversion.protocols.v1_11_1to1_12.packet.ClientboundPackets1_12
import com.viaversion.viaversion.protocols.v1_14_4to1_15.packet.ClientboundPackets1_15
import com.viaversion.viaversion.protocols.v1_15_2to1_16.Protocol1_15_2To1_16
import com.viaversion.viaversion.protocols.v1_16_1to1_16_2.packet.ClientboundPackets1_16_2
import com.viaversion.viaversion.protocols.v1_16_4to1_17.Protocol1_16_4To1_17
import com.viaversion.viaversion.protocols.v1_16_4to1_17.packet.ClientboundPackets1_17
import com.viaversion.viaversion.protocols.v1_16_4to1_17.packet.ServerboundPackets1_17
import com.viaversion.viaversion.protocols.v1_17_1to1_18.Protocol1_17_1To1_18
import com.viaversion.viaversion.protocols.v1_17_1to1_18.packet.ClientboundPackets1_18
import com.viaversion.viaversion.protocols.v1_18_2to1_19.Protocol1_18_2To1_19
import com.viaversion.viaversion.protocols.v1_18_2to1_19.packet.ClientboundPackets1_19
import com.viaversion.viaversion.protocols.v1_19_3to1_19_4.packet.ClientboundPackets1_19_4
import com.viaversion.viaversion.protocols.v1_19_4to1_20.Protocol1_19_4To1_20
import com.viaversion.viaversion.protocols.v1_20to1_20_2.Protocol1_20To1_20_2
import com.viaversion.viaversion.protocols.v1_8to1_9.Protocol1_8To1_9
import com.viaversion.viaversion.protocols.v1_8to1_9.packet.ClientboundPackets1_8
import com.viaversion.viaversion.protocols.v1_9_1to1_9_3.packet.ClientboundPackets1_9_3
import com.viaversion.viaversion.util.MathUtil
import io.netty.channel.Channel
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.ServerConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.packet.receiver.QueuedS2CP
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketDecoder
import org.libreblock.protocol.network.network.client.netty.pipeline.encoding.PacketEncoder
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.common.FeaturesS2CP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.VersionTypes
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.BitSet
import java.util.concurrent.ConcurrentHashMap
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

/** The embedded ViaVersion, which lets this client (protocol 778 only) join servers of older releases by translating every packet between the two protocols. */
object ViaTranslation {
    val CLIENT: ProtocolVersion get() = ProtocolVersion.getProtocol(ProtocolDefinition.PROTOCOL_VERSION)

    @Volatile
    private var loaded = false

    private val INTRODUCED = mapOf(minecraft("zombie_nautilus_variant") to ProtocolVersion.v1_21_11)

    private val INSTRUMENT = minecraft("instrument")

    private val ATTACK_RANGE = minecraft("attack_range")
    private val TOOLTIP_DISPLAY = minecraft("tooltip_display")
    private val CUSTOM_DATA = minecraft("custom_data")
    private val ENTITY_DATA = minecraft("entity_data")
    private val SUSPICIOUS_STEW = minecraft("suspicious_stew")
    private val STEW_EFFECTS = minecraft("suspicious_stew_effects")
    private val PAINTING = minecraft("painting")
    private val PAINTING_VARIANT = minecraft("painting/variant")
    private val PAINTING_VARIANT_REGISTRY = minecraft("painting_variant")
    private const val OLD_PAINTING_ID = "minecraft:painting"

    /** Prefix of the keys ViaVersion keeps its notes under in the custom data. */
    internal const val NOTE = "VV|"

    private const val SYSTEM_MESSAGE: Byte = 1

    private val NESTED_TEXTS = arrayOf("extra", "with")

    /** Entity types renamed in 1.13 and 1.16. */
    private val ENTITY_TYPES = mapOf(
        "commandblock_minecart" to "command_block_minecart",
        "ender_crystal" to "end_crystal",
        "evocation_fangs" to "evoker_fangs",
        "evocation_illager" to "evoker",
        "eye_of_ender_signal" to "eye_of_ender",
        "fireworks_rocket" to "firework_rocket",
        "illusion_illager" to "illusioner",
        "snowman" to "snow_golem",
        "villager_golem" to "iron_golem",
        "vindication_illager" to "vindicator",
        "xp_bottle" to "experience_bottle",
        "xp_orb" to "experience_orb",
        "zombie_pigman" to "zombified_piglin",
    )

    /** Servers before 1.13 check an upright player of 1.8 blocks, those from 1.9 to 1.13 a sneaking one of 1.65, and allow 1/16 less. */
    const val OLD_HEADROOM = 0.0625
    private const val OLD_HEIGHT = 1.7375f
    private const val OLD_SNEAKING_HEIGHT = 1.5875f

    private val SIGN_SIDES = arrayOf("front_text", "back_text")
    private val SIGN_LINES = arrayOf("messages", "filtered_messages")
    private const val EMPTY_LINE = "{\"text\":\"\"}"

    /** Whether a server announcing [protocol] can be joined through the translation: an older release that ViaVersion has a path to (1.8 and later, except 1.9.1). */
    fun supports(protocol: Int): Boolean {
        if (protocol == ProtocolDefinition.PROTOCOL_VERSION || !ProtocolVersion.isRegistered(VersionType.RELEASE, protocol)) return false
        val version = ProtocolVersion.getProtocol(VersionType.RELEASE, protocol)
        if (version.olderThan(ProtocolVersion.v1_8) || !version.olderThan(CLIENT)) return false
        load()
        return Via.getManager().protocolManager.getProtocolPath(CLIENT, version) != null
    }

    /** Whether the server behind [connection] is joined through the translation and older than [release]. */
    fun older(connection: ServerConnection, release: ProtocolVersion) = connection.release?.olderThan(release) == true

    internal fun older(protocol: Int, release: ProtocolVersion) = release(protocol)?.olderThan(release) == true

    /** The older release of a server announcing [protocol], null if it is not joined through the translation. Takes a lock, unlike [ServerConnection.release]. */
    fun release(protocol: Int): ProtocolVersion? = if (supports(protocol)) ProtocolVersion.getProtocol(VersionType.RELEASE, protocol) else null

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
     * Horns before 1.21.2 are the right ones in the order the translation counts them, but come without names: each entry is replaced by the core pack's.
     * Paintings before 1.21.2 lack title and author.
     */
    fun registryEntries(protocol: Int, registry: ResourceLocation, entries: List<Pair<ResourceLocation, Any?>>): List<Pair<ResourceLocation, Any?>> {
        if (registry == INSTRUMENT || registry == PAINTING_VARIANT_REGISTRY) {
            if (!older(protocol, ProtocolVersion.v1_21_2)) return entries
            return entries.map { (name, data) -> name to if (registry == INSTRUMENT) CorePackTable[registry, name] ?: data else withPaintingText(name, data) }
        }
        val since = INTRODUCED[registry] ?: return entries
        if (!older(protocol, since)) return entries
        return CorePackTable.entries(registry.path).map { (name, data) -> minecraft(name) to data }
    }

    private fun withPaintingText(name: ResourceLocation, data: Any?): Any? {
        val core = CorePackTable[PAINTING_VARIANT_REGISTRY, name] as? Map<*, *> ?: return data
        return core.filterKeys { it == "title" || it == "author" } + (data as? Map<*, *> ?: return data)
    }

    /** Whether a server speaking [protocol] has the smithing table with two inputs (1.16 to 1.19.4), a menu this client lacks: the translation opens it as an anvil. */
    fun opensSmithingAsAnvil(protocol: Int) = older(protocol, ProtocolVersion.v1_20) && !older(protocol, ProtocolVersion.v1_16)

    /** Whether a server speaking [protocol] leaves picking an item to the client: the pick requests are newer (1.21.4), the translation drops them. */
    fun picksOnClient(protocol: Int) = older(protocol, ProtocolVersion.v1_21_4)

    /** Whether the server behind [connection] moves ridden boats and mounts itself, from the player's input: the packets that move them are newer (1.9). */
    fun movesVehicles(connection: ServerConnection) = older(connection, ProtocolVersion.v1_9)

    /** Whether the server behind [connection] sends the place of a rider who gets off before it names the passengers without them. Measured on 1.9.4 to 1.16.5 each time, on 1.19.4 and 1.21.1 after a command. */
    fun placesRiders(connection: ServerConnection) = older(connection, ProtocolVersion.v1_21_2)

    /** Whether the server behind [connection] may stand a sleeper up by a place alone: it loses track of players after far teleports and then no longer tells them that they wake. Measured on 1.9.4 to 1.11.2; 1.12.2 and 1.13.2 stand them up in the same way. */
    fun wakesByPlace(connection: ServerConnection) = older(connection, ProtocolVersion.v1_14)

    /** Whether the clients of the server behind [connection] are slowed by the sneak key itself, from the tick it goes down, which also ends a sprint; newer ones by the pose, a tick later. 1.11.2 refuses a first step that is too fast. */
    fun slowsBySneakKey(connection: ServerConnection) = older(connection, ProtocolVersion.v1_14)

    /** Whether the sneak key also slows a flying player on the server behind [connection]. */
    fun slowsFlying(connection: ServerConnection) = older(connection, ProtocolVersion.v1_9)

    /** Whether the server behind [connection] is told of a sprint before the sneak key. */
    fun sprintsBeforeSneaking(connection: ServerConnection) = older(connection, ProtocolVersion.v1_21_2)

    /** Whether the server behind [connection] swaps a stack with an occupied slot by a number key under rules of its own, which are not followed here yet. */
    fun swapsByRoom(connection: ServerConnection) = older(connection, ProtocolVersion.v1_9)

    /** Whether the server behind [connection] sets armor stands only where both of their blocks can be replaced. Measured on 1.9.4 to 1.15.2; 1.16.1 no longer does. */
    fun clearsArmorStands(connection: ServerConnection) = older(connection, ProtocolVersion.v1_16)

    /** Whether the server behind [connection] puts a stack above the limit of its item down whole. Measured on 1.9.4 to 1.16.5; 1.17 no longer does. */
    fun putsWholeStacks(connection: ServerConnection) = older(connection, ProtocolVersion.v1_17)

    /** Whether the server behind [connection] rounds the places its relative moves are made of down, not to the nearest 1/4096. Measured on 1.16.1 to 1.18.2; 1.19.4 no longer does. */
    fun floorsMoves(connection: ServerConnection) = older(connection, ProtocolVersion.v1_19)

    /** Whether the translation adds a movement to the answer to a teleport for the server behind [connection]: since 26.3 the answer holds the place itself. */
    fun movesToAnswer(connection: ServerConnection) = older(connection, ProtocolVersion.v26_3)

    /** The height of a [sneaking], else of an upright or swimming player that passes below the same ceilings as on the server behind [connection]; null for the one of today. Measured on 1.8.9 and 1.12.2, in steps of 1/512 block. */
    fun playerHeight(connection: ServerConnection, sneaking: Boolean): Float? = when {
        older(connection, ProtocolVersion.v1_9) -> OLD_HEIGHT
        sneaking && older(connection, ProtocolVersion.v1_14) -> OLD_SNEAKING_HEIGHT
        !sneaking && older(connection, ProtocolVersion.v1_13) -> OLD_HEIGHT // swims upright
        else -> null
    }

    /** Whether a server speaking [protocol] only notes the chosen trade: moving the payment by itself is newer (1.14), before that the client clicks it in. */
    internal fun fillsTradesOnClient(protocol: Int) = older(protocol, ProtocolVersion.v1_14)

    /** Whether the server behind [connection] is told the clicked item instead of the one at the cursor (before 1.17). */
    internal fun namesClickedItem(connection: ServerConnection) = older(connection, ProtocolVersion.v1_17)

    /** Servers before 1.9 have stacks with no or less than no items in them. */
    fun countsNothing(connection: ServerConnection) = older(connection, ProtocolVersion.v1_9)

    /** Whether the server behind [connection] is told the stack of every shift-click (before 1.12), not only of one that left some of the item in the slot. */
    internal fun namesMovedItem(connection: ServerConnection) = older(connection, ProtocolVersion.v1_12)

    /** Whether the item models of a pack for a server speaking [protocol] hold `overrides`: item definitions are newer (1.21.4). */
    internal fun hasModelOverrides(protocol: Int) = older(protocol, ProtocolVersion.v1_21_4)

    /** Whether a stack of a server speaking [protocol] can name its item model (1.21.2). */
    internal fun namesItemModels(protocol: Int) = !older(protocol, ProtocolVersion.v1_21_2)

    /** Adds the components of the old item forms that older servers keep in their item tag and the translation leaves in custom data and entity data. */
    fun itemComponents(connection: ServerConnection, components: ItemComponents, item: Item, registries: Registries): ItemComponents {
        if (components.added.isEmpty()) return components
        val stew = item.identifier == SUSPICIOUS_STEW && STEW_EFFECTS !in components.added && STEW_EFFECTS !in components.removed && older(connection, ProtocolVersion.v1_20_5)
        val painting = item.identifier == PAINTING && PAINTING_VARIANT !in components.added && PAINTING_VARIANT !in components.removed && older(connection, ProtocolVersion.v1_21_5)
        if (!stew && !painting) return components
        val added = LinkedHashMap(components.added)
        var changed = false
        if (stew) {
            val effects = stewEffects(added[CUSTOM_DATA], registries)
            if (effects != null) {
                added[STEW_EFFECTS] = effects
                changed = true
            }
        }
        if (painting) {
            val variant = paintingVariant(added[ENTITY_DATA], added[CUSTOM_DATA], registries)
            if (variant != null) {
                added[PAINTING_VARIANT] = variant
                changed = true
            }
        }
        return if (changed) components.copy(added = added) else components
    }

    /** Removes the components [itemComponents] added from old item forms before a stack goes back to such a server. */
    fun componentsToServer(connection: ServerConnection, components: ItemComponents, item: Item, registries: Registries): ItemComponents {
        if (components.added.isEmpty()) return components
        val stew = item.identifier == SUSPICIOUS_STEW && STEW_EFFECTS in components.added && older(connection, ProtocolVersion.v1_20_5) && oldStewForm(components[CUSTOM_DATA])
        val painting = item.identifier == PAINTING && PAINTING_VARIANT in components.added && older(connection, ProtocolVersion.v1_21_5) &&
            (entityVariant(components[ENTITY_DATA], registries) != null || paintingTagVariant(components[CUSTOM_DATA]) != null)
        if (!stew && !painting) return components
        val added = LinkedHashMap(components.added)
        if (stew) added -= STEW_EFFECTS
        if (painting) added -= PAINTING_VARIANT
        return components.copy(added = added)
    }

    /** [nbt] of an item without any note of a translation, for what outlives the connection: also those this client did not make itself, and those of items inside. */
    fun withoutNotes(nbt: Any?): Any? = when (nbt) {
        is Map<*, *> -> {
            val left = LinkedHashMap<Any?, Any?>()
            for ((key, value) in nbt) {
                if (key is String && key.startsWith(NOTE)) continue
                val own = withoutNotes(value)
                if (own is Map<*, *> && own.isEmpty() && own != value) continue // there was nothing else
                left[key] = own
            }
            left
        }

        is List<*> -> nbt.map(::withoutNotes)
        else -> nbt
    }

    private fun oldStewForm(customData: Any?): Boolean {
        val root = customData as? Map<*, *> ?: return false
        return root["Effects"] is List<*> || root["effects"] is List<*>
    }

    private fun stewEffects(customData: Any?, registries: Registries): List<Map<String, Any?>>? {
        val root = customData as? Map<*, *> ?: return null
        val old = root["Effects"] as? List<*>
        if (old != null) return stewEffectList(old, "EffectId", "EffectDuration", true, registries)
        val newer = root["effects"] as? List<*> ?: return null
        return stewEffectList(newer, "id", "duration", false, registries)
    }

    private fun stewEffectList(entries: List<*>, idKey: String, durationKey: String, oldId: Boolean, registries: Registries): List<Map<String, Any?>>? {
        val effects = entries.mapNotNull { raw ->
            val entry = raw as? Map<*, *> ?: return@mapNotNull null
            val effect = when (val id = entry[idKey]) {
                is Number -> if (oldId) BuiltinRegistries["mob_effect"].get(id.toInt() - 1)?.let { registries.statusEffect[it] } else null
                is String -> runCatching { ResourceLocation.of(id) }.getOrNull()?.let { registries.statusEffect[it] }
                else -> null
            } ?: return@mapNotNull null
            val duration = (entry[durationKey] as? Number)?.toInt() ?: 160
            mapOf<String, Any?>("type_id" to registries.statusEffect.getId(effect), "duration" to duration)
        }
        return effects.takeIf { it.isNotEmpty() }
    }

    private fun paintingVariant(entityData: Any?, customData: Any?, registries: Registries): Codecs.IdOr<Any?>? {
        val name = entityVariant(entityData, registries) ?: paintingTagVariant(customData) ?: return null
        val location = runCatching { ResourceLocation.of(name) }.getOrNull() ?: return null
        val id = registries.synced[PAINTING_VARIANT_REGISTRY]?.indexOfFirst { it.first == location }?.takeIf { it >= 0 }
            ?: runCatching { registries.motif[location]?.let { registries.motif.getId(it) } }.getOrNull()?.takeIf { it >= 0 }
            ?: return null
        return Codecs.IdOr(id, null)
    }

    private fun entityVariant(entityData: Any?, registries: Registries): String? {
        val entity = entityData as? Map<*, *> ?: return null
        val variant = (entity["data"] as? Map<*, *>)?.get("variant") as? String ?: return null
        val type = (entity["entity_type"] as? Number)?.toInt() ?: return null
        val painting = registries.entityType[PAINTING] ?: return null
        if (registries.entityType.getId(painting) != type) return null
        return variant
    }

    private fun paintingTagVariant(customData: Any?): String? {
        val root = customData as? Map<*, *> ?: return null
        val tag = root["EntityTag"] as? Map<*, *> ?: return null
        if (tag["id"]?.toString() != OLD_PAINTING_ID) return null
        return tag["variant"] as? String
    }

    /** Items by id each older protocol lacks. */
    private val lacking = ConcurrentHashMap<Int, BitSet>()

    /** Whether the release behind [protocol] has the item with this client's id [item]; the translation would hand the server another one. */
    fun hasItem(protocol: Int, item: Int): Boolean {
        if (!supports(protocol)) return true
        return !lacking.computeIfAbsent(protocol, ::lacking)[item]
    }

    /** Numeric ids the translation hands to servers that do not know them yet: the structure block and the end crystal. */
    private fun unknown(protocol: Int, id: Int) = id == 255 && older(protocol, ProtocolVersion.v1_10) || id == 426 && older(protocol, ProtocolVersion.v1_9)

    /** The items that do not come back as themselves from [protocol]: the id mappings alone miss what the releases before 1.12 lack, such as the coloured beds. */
    private fun lacking(protocol: Int): BitSet {
        loadMappings(protocol)
        val items = BitSet()
        val path = Via.getManager().protocolManager.getProtocolPath(CLIENT, ProtocolVersion.getProtocol(VersionType.RELEASE, protocol)) ?: return items
        val user = UserConnectionImpl(null, true)
        val protocols = path.map { it.protocol() }
        for (step in protocols.asReversed()) step.init(user)
        for (id in 1 until protocols.first().mappingData!!.itemMappings!!.mappedSize()) {
            try {
                var item: ViaItem? = StructuredItem(id, 1)
                for (step in protocols) item = (step.itemRewriter ?: continue).handleItemToServer(user, item)
                if (unknown(protocol, item!!.identifier())) items.set(id)
                for (step in protocols.asReversed()) item = (step.itemRewriter ?: continue).handleItemToClient(user, item)
                if (item?.identifier() != id) items.set(id)
            } catch (error: Exception) {
                items.set(id)
                Log.log(LogMessageType.NETWORK, LogLevels.VERBOSE) { "Can not translate item $id to protocol $protocol: $error" }
            }
        }
        return items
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

    /** Starts ViaVersion once and waits until everything for [protocol] is loaded, so that joining does not stall the network thread. */
    fun prepare(protocol: Int) {
        loadMappings(protocol)
        lacking.computeIfAbsent(protocol, ::lacking)
        OldRecipes.prepare(protocol)
    }

    private fun loadMappings(protocol: Int) {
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
        keepSignLines(manager.protocolManager, manager.protocolManager.getProtocol(Protocol1_19_4To1_20::class.java) ?: throw IllegalStateException("No translation from 1.19.4 to 1.20"))
        keepClickedItem(manager.protocolManager, manager.protocolManager.getProtocol(Protocol1_16_4To1_17::class.java) ?: throw IllegalStateException("No translation from 1.16.4 to 1.17"))
        keepClickNumber(manager.protocolManager, manager.protocolManager.getProtocol(Protocol1_17_1To1_18::class.java) ?: throw IllegalStateException("No translation from 1.17.1 to 1.18"))
        keepClickAnswers(manager.protocolManager, manager.protocolManager.getProtocol(Protocol1_16_4To1_17::class.java)!!)
        sendRecipes(manager.protocolManager, manager.protocolManager.getProtocol(Protocol1_11_1To1_12::class.java) ?: throw IllegalStateException("No translation from 1.11.1 to 1.12"))
        tellChangedRules(manager.protocolManager, manager.protocolManager.getProtocol(Protocol1_8To1_9::class.java) ?: throw IllegalStateException("No translation from 1.8 to 1.9"))
        nameHoveredEntities(manager.protocolManager, manager.protocolManager.getProtocol(Protocol1_15_2To1_16::class.java) ?: throw IllegalStateException("No translation from 1.15.2 to 1.16"))
        keepFeatures(manager.protocolManager, manager.protocolManager.getProtocol(Protocol1_20To1_20_2::class.java) ?: throw IllegalStateException("No translation from 1.20 to 1.20.2"))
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

    /** The translation leaves out the item of every shift-click, which servers before 1.12 then refuse: the client's own choice is kept. */
    private fun keepClickedItem(manager: ProtocolManager, protocol: Protocol1_16_4To1_17) {
        manager.completeMappingDataLoading(protocol.javaClass)
        protocol.replaceServerbound(ServerboundPackets1_17.CONTAINER_CLICK) { packet ->
            packet.passthrough(Types.BYTE) // container
            packet.passthrough(Types.SHORT) // slot
            packet.passthrough(Types.BYTE) // button
            packet.write(Types.SHORT, packet.user().get(ClickNumber::class.java)?.number ?: 0) // action id
            packet.passthrough(Types.VAR_INT) // mode
            repeat(packet.read(Types.VAR_INT)) {
                packet.read(Types.SHORT)
                packet.read(Types.ITEM1_13_2)
            }
            packet.write(Types.ITEM1_13_2, protocol.itemRewriter!!.handleItemToServer(packet.user(), packet.read(Types.ITEM1_13_2)))
        }
    }

    /** The revision of a click is its number for servers before 1.17; the translation drops it one step later. */
    private fun keepClickNumber(manager: ProtocolManager, protocol: Protocol1_17_1To1_18) {
        manager.completeMappingDataLoading(protocol.javaClass)
        protocol.appendServerbound(ServerboundPackets1_17.CONTAINER_CLICK) { packet ->
            packet.user().put(ClickNumber(packet.get(Types.VAR_INT, 0).toShort()))
        }
    }

    /** The answer of servers before 1.17 to a click: a refusal becomes a ping, as the translation does it, so that the client acknowledges it. The translation drops the others, which [ClickAnswer] brings. */
    private fun keepClickAnswers(manager: ProtocolManager, protocol: Protocol1_16_4To1_17) {
        manager.completeMappingDataLoading(protocol.javaClass)
        protocol.registerClientbound(ClientboundPackets1_16_2.CONTAINER_ACK, null, { packet ->
            val container = packet.read(Types.UNSIGNED_BYTE).toInt()
            val action = packet.read(Types.SHORT).toInt()
            val accepted = packet.read(Types.BOOLEAN)
            packet.cancel()
            if (accepted) {
                val type = DefaultPackets.S2C[ProtocolStates.PLAY]!!["container_set_slot"]!!
                packet.user().channel!!.pipeline().context(ViaDecoder.NAME)?.fireChannelRead(QueuedS2CP(type, ClickAnswer(container, action)))
            } else {
                val ping = packet.create(ClientboundPackets1_17.PING)
                ping.write(Types.INT, ClickAnswer.refusal(container, action))
                ping.send(protocol.javaClass)
            }
        }, true)
    }

    /** For servers before 1.12 the translation empties the recipes, which also tell what a furnace takes: an empty recipe book as a 1.12 server sends it brings them. */
    private fun sendRecipes(manager: ProtocolManager, protocol: Protocol1_11_1To1_12) {
        manager.completeMappingDataLoading(protocol.javaClass)
        protocol.appendClientbound(ClientboundPackets1_9_3.LOGIN) { packet ->
            val book = packet.create(ClientboundPackets1_12.RECIPE)
            book.write(Types.VAR_INT, 0) // init
            book.write(Types.BOOLEAN, false) // open
            book.write(Types.BOOLEAN, false) // filtering
            repeat(2) { book.write(Types.VAR_INT_ARRAY_PRIMITIVE, IntArray(0)) } // shown, unlocked
            book.scheduleSend(protocol.javaClass)
        }
    }

    /**
     * Servers before 1.20.2 announce their experiments after the join, when this client no longer takes them as a packet: the translation would drop them.
     * They go the way of what the translation makes up itself, already decoded, so they are handled in order with the packets around them.
     */
    private fun keepFeatures(manager: ProtocolManager, protocol: Protocol1_20To1_20_2) {
        manager.completeMappingDataLoading(protocol.javaClass)
        protocol.registerClientbound(ClientboundPackets1_19_4.UPDATE_ENABLED_FEATURES, null, { packet ->
            val names = packet.read(Types.STRING_ARRAY)
            packet.cancel()
            val type = DefaultPackets.S2C[ProtocolStates.CONFIGURATION]!!["update_enabled_features"]!!
            packet.user().channel!!.pipeline().context(ViaDecoder.NAME)?.fireChannelRead(QueuedS2CP(type, FeaturesS2CP(names.mapTo(LinkedHashSet(), ResourceLocation::of))))
        }, true)
    }

    /** Servers before 1.9 do not say which rule changed to what, so the text of the later ones has gaps. It comes as a system message, alone or as what an operator did. */
    private fun tellChangedRules(manager: ProtocolManager, protocol: Protocol1_8To1_9) {
        manager.completeMappingDataLoading(protocol.javaClass)
        protocol.appendClientbound(ClientboundPackets1_8.CHAT) { packet ->
            packet.resetReader()
            val message = packet.passthrough(Types.COMPONENT) as? JsonObject ?: return@appendClientbound
            if (packet.passthrough(Types.BYTE) != SYSTEM_MESSAGE) return@appendClientbound
            val told = if (message.key == "chat.type.admin") (message.get("with") as? JsonArray)?.takeIf { it.size() > 1 }?.get(1) else message // who did it, and what
            tellChangedRule(told as? JsonObject ?: return@appendClientbound)
        }
    }

    private fun tellChangedRule(text: JsonObject) {
        if (text.key != "commands.gamerule.success" || text.has("with")) return
        text.addProperty("translate", "commands.gamerule.legacy.success")
    }

    private val JsonObject.key get() = (get("translate") as? JsonPrimitive)?.asString

    /** Hovers of servers before 1.16 name entity types as the server does, and none for players: the translation drops those before 1.11 and takes others it does not know for pigs. */
    private fun nameHoveredEntities(manager: ProtocolManager, protocol: Protocol1_15_2To1_16) {
        manager.completeMappingDataLoading(protocol.javaClass)
        protocol.appendClientbound(ClientboundPackets1_15.CHAT) { packet ->
            packet.resetReader()
            nameHoveredEntities(packet.passthrough(Types.COMPONENT))
        }
    }

    private fun nameHoveredEntities(text: JsonElement?) {
        if (text is JsonArray) return text.forEach(::nameHoveredEntities)
        if (text !is JsonObject) return
        for (key in NESTED_TEXTS) nameHoveredEntities(text.get(key))
        val hover = text.get("hoverEvent") as? JsonObject ?: return
        if ((hover.get("action") as? JsonPrimitive)?.asString != "show_entity") return
        val value = hover.get("value")
        val data = ((value as? JsonObject)?.get("text") ?: value) as? JsonPrimitive ?: return
        val entity = try {
            SNBT.deserializeCompoundTag(data.asString)
        } catch (_: Exception) {
            return
        }
        entity.putString("type", entityType(entity.getString("type")))
        val named = SNBT.serialize(entity)
        if (value is JsonObject) value.addProperty("text", named) else hover.addProperty("value", named)
    }

    /** Today's name of an entity type of a server before 1.16. */
    private fun entityType(type: String?): String {
        if (type == null) return "minecraft:player"
        val tag = CompoundTag().apply { putString("id", type) }
        EntityMappings1_11.toClient(tag)
        val name = tag.getString("id")!!
        return ENTITY_TYPES[name.removePrefix("minecraft:")]?.let { "minecraft:$it" } ?: name
    }

    /** Servers before 1.20 store a sign line they never got as `null`, which a later step of the translation leaves out: the lines behind it would move up. */
    private fun keepSignLines(manager: ProtocolManager, protocol: Protocol1_19_4To1_20) {
        manager.completeMappingDataLoading(protocol.javaClass)
        protocol.appendClientbound(ClientboundPackets1_19_4.BLOCK_ENTITY_DATA) { packet ->
            packet.resetReader()
            packet.passthrough(Types.BLOCK_POSITION1_14)
            packet.passthrough(Types.VAR_INT) // type
            fillSignLines(packet.passthrough(Types.NAMED_COMPOUND_TAG))
        }
        protocol.appendClientbound(ClientboundPackets1_19_4.LEVEL_CHUNK_WITH_LIGHT) { packet ->
            packet.resetReader()
            val tracker = packet.user().getEntityTracker<EntityTracker>(protocol.javaClass)!!
            val states = MathUtil.ceilLog2(protocol.mappingData!!.blockStateMappings!!.mappedSize())
            val chunk = packet.passthrough(ChunkType1_18(tracker.currentWorldSectionHeight(), states, MathUtil.ceilLog2(tracker.biomesSent())))
            for (entity in chunk.blockEntities()) fillSignLines(entity.tag())
        }
    }

    private fun fillSignLines(entity: CompoundTag?) {
        for (side in SIGN_SIDES) {
            val text = entity?.getCompoundTag(side) ?: continue
            for (key in SIGN_LINES) for (line in text.getListTag(key, StringTag::class.java) ?: continue) if (line.value == "null") line.value = EMPTY_LINE
        }
    }

    /** Puts the translation to a server speaking [protocol] between the framing and the packet codec of [channel]; [client] answers an old server's key exchange. */
    fun inject(channel: Channel, protocol: Int, client: NettyClient?): UserConnection {
        load()
        val user = TranslatedConnection(channel)
        val version = ProtocolVersion.getProtocol(VersionType.RELEASE, protocol)
        KeepingPipeline(user, version)
        user.put(Target(version, client))
        val pipeline = channel.pipeline()
        pipeline.addBefore(PacketDecoder.NAME, ViaDecoder.NAME, ViaDecoder(user))
        pipeline.addBefore(PacketDecoder.NAME, ViaInboundArrays.NAME, ViaInboundArrays())
        pipeline.addBefore(PacketEncoder.NAME, ViaOutboundArrays.NAME, ViaOutboundArrays())
        pipeline.addBefore(PacketEncoder.NAME, ViaEncoder.NAME, ViaEncoder(user))
        return user
    }

    /** The steps to servers before 1.17 end with [KeptItems]. */
    private class KeepingPipeline(private val connection: UserConnection, private val version: ProtocolVersion) : ProtocolPipelineImpl(connection) {

        override fun add(protocols: Collection<Protocol<*, *, *, *>>) {
            super.add(protocols)
            if (protocols.isEmpty() || !version.olderThan(ProtocolVersion.v1_17)) return
            connection.put(KeptItems.Connection(version, connection))
            add(keeping.computeIfAbsent(version) { KeptItems(it, protocols) })
        }
    }

    private val keeping = ConcurrentHashMap<ProtocolVersion, KeptItems>()

    private class ClickNumber(val number: Short) : StorableObject

    class Target(val version: ProtocolVersion, val client: NettyClient?) : StorableObject
}
