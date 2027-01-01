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

package org.libreblock.data.registries.registries.synced

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.client.DisconnectReport
import org.libreblock.client.resourcepack.PackService
import org.libreblock.data.builtin.BlockStateTable
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogSet
import org.libreblock.data.dialog.DialogType
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.GrassColorModifiers
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.registries.enchantment.EnchantmentValues
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.instrument.InstrumentUse
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.item.behavior.BlockTransformerBehavior
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.sound.BlockSoundSet
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.World
import org.libreblock.data.world.environment.AmbientParticleEntry
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.ConfiguredParticle
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.SkyBox
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.network.client.ClientNetwork
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.common.ResourcepackC2SP
import org.libreblock.protocol.packets.c2s.configuration.KnownPacksC2SP
import org.libreblock.protocol.packets.c2s.configuration.ReadyC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.registry.PacketType
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP.KnownPack
import org.libreblock.protocol.packets.s2c.configuration.ReadyS2CP
import org.libreblock.protocol.packets.s2c.configuration.RegistriesS2CP
import org.libreblock.protocol.packets.s2c.play.InitializeS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.TagManager
import org.libreblock.test.LogCapture
import org.libreblock.util.nbt.ItemNbt
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.reflect.Proxy
import java.util.Random
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Entries a server lists without data resolve from the tables of specs `data/core-pack-world`, `data/core-pack-items`, `data/core-pack-variants` and `data/core-pack-blocks`. */
@Test(groups = ["registries"])
class CorePackTest {
    private val core = pack("core")
    private val enchantable = listOf(
        "armor", "bow", "chest_armor", "crossbow", "durability", "equippable", "fire_aspect", "fishing", "foot_armor", "head_armor", "leg_armor",
        "lunge", "mace", "melee_weapon", "mining", "mining_loot", "sharp_weapon", "sweeping", "trident", "vanishing", "weapon",
    )

    /** The tags the entries of the built-in pack reference (data/core-pack-items 9.3, data/core-pack-world, data/core-pack-variants 6, data/core-pack-blocks 30). */
    private val tags: Map<String, List<String>> by lazy {
        CreativeTestUtil.VERSION
        mapOf(
            "block" to listOf("infiniburn_overworld", "infiniburn_nether", "infiniburn_end", "blocks_wind_charge_explosions", "lightning_rods", "soul_speed_blocks"),
            "timeline" to listOf("in_overworld", "in_nether", "in_end"),
            "item" to enchantable.map { "enchantable/$it" } + CorePackTable.entries("sulfur_cube_archetype").keys.map { "sulfur_cube_archetype/$it" },
            "entity_type" to listOf("arrows", "sensitive_to_bane_of_arthropods", "sensitive_to_impaling", "sensitive_to_smite"),
            "enchantment" to listOf("armor", "boots", "bow", "crossbow", "damage", "mining", "riptide").map { "exclusive_set/$it" },
            "damage_type" to listOf("burn_from_stepping", "bypasses_invulnerability", "is_explosion", "is_fall", "is_fire", "is_projectile"),
            "dialog" to listOf("pause_screen_additions", "quick_actions"),
        )
    }

    private fun pack(id: String, version: String = "26.4") = KnownPack("minecraft", id, version)
    private fun rl(path: String) = minecraft(path)
    private fun registries() = Registries(version = CreativeTestUtil.VERSION).apply { parent = CreativeTestUtil.vanilla }
    private fun Any?.map() = this as Map<*, *>
    private fun Any?.list() = this as List<*>
    private fun Registries.data(registry: String, entry: String) = syncedData[rl(registry)]!![rl(entry)]

    /** A server that lists entries without data: every entry of the pack, or those [listed] names for a registry; and sends [tags] with no members. */
    private fun server(packs: List<KnownPack> = listOf(core), tags: Map<String, List<String>> = this.tags, listed: Map<String, List<String>> = emptyMap()) = SyncedRegistryCollector().apply {
        this.packs = KnownPackRepository.BUILT_IN.select(packs)
        for (id in SyncedRegistries.IDS) addEntries(id, (listed[id.path] ?: CorePackTable.entries(id.path).keys).map { rl(it) to null })
        addTags(tags.entries.associate { (registry, names) -> rl(registry) to names.associate { rl(it) to IntArray(0) } })
    }

    private fun SyncedRegistryCollector.finish(registries: Registries = registries()): Registries {
        finish(registries, TagManager(), KnownPackRepository.BUILT_IN, BuiltinRegistries.identifiers)
        return registries
    }

    private fun without(registry: String, name: String) = tags + (registry to tags[registry]!! - name)
    private fun unlisted(registry: String, vararg names: String) = mapOf(registry to CorePackTable.entries(registry).keys - names.toSet()).mapValues { it.value.toList() }

    private val resolved by lazy { server().finish() }

    /** Finish configuration fails, naming [what]. */
    private fun fails(what: String, collector: SyncedRegistryCollector) {
        val error = runCatching { collector.finish() }.exceptionOrNull() ?: throw AssertionError("Finish configuration accepted the entries: $what")
        val text = error.message.orEmpty() + (error as? RegistryLoadException)?.sections?.firstOrNull { it.title == "Loading info" }?.get("Errors").orEmpty()
        assertTrue(what in text, "$what: $text")
    }

    private fun warnings(run: () -> Unit) = LogCapture.warnings("in a synchronized registry", run).map { it.removeSuffix(" in a synchronized registry") }

    /** Finish configuration logs only [warning], and every entry keeps the data it has when all references are bound. */
    private fun kept(warning: String, collector: SyncedRegistryCollector) {
        val registries = registries()
        assertEquals(warnings { collector.finish(registries) }, listOf(warning))
        for (id in SyncedRegistries.IDS) for ((name, data) in registries.syncedData[id]!!) assertEquals(data, resolved.syncedData[id]!![name], "$id $name: $warning")
    }

    fun `every entry of the pack resolves and passes the network schema`() {
        val registries = resolved
        for (id in SyncedRegistries.IDS) {
            val registry = registries.syncedRegistry(id)!!
            assertEquals(registry.size, CorePackTable.entries(id.path).size, id.toString())
            assertEquals(registries.syncedData[id]!!.keys.map { it.path }, CorePackTable.entries(id.path).keys.toList(), id.toString())
        }
        for ((registry, entries) in SyncedRegistries.REQUIRED_ENTRIES) for (entry in entries) assertTrue(with(SyncedRegistryCollector) { registries.syncedRegistry(registry)!!.has(entry) }, "$registry $entry")
        SyncedRegistryCollector.checkLogin(registries)
        registries.jukeboxSong.validate(registries)
    }

    fun `the client replies with the offered packs it trusts`() {
        val session = createSession()
        session::version.forceSet(CreativeTestUtil.VERSION)
        fun reply(vararg offered: KnownPack): List<KnownPack> {
            val buffer = PlayOutByteBuffer(session)
            KnownPacksC2SP(offered.toList()).write(buffer)
            KnownPacksS2CP(PlayInByteBuffer(buffer.toArray(), session)).handle(session)
            assertEquals(session.configuration.packs, KnownPackRepository.BUILT_IN.select(offered.toList()))
            return ((session.connection as TestNetwork).take() as KnownPacksC2SP).packs.toList()
        }
        assertEquals(reply(core, pack("trade_rebalance")), listOf(core, pack("trade_rebalance")))
        assertEquals(reply(pack("redstone_experiments")), listOf(pack("redstone_experiments")))
        assertEquals(reply(pack("bundle")), emptyList<KnownPack>())
        assertEquals(reply(pack("core", "26.3"), pack("minecart_improvements"), core), listOf(pack("minecart_improvements"), core))
    }

    private fun session(serverProtocol: Int = CreativeTestUtil.VERSION.protocolId) = createSession().also { session ->
        session::version.forceSet(CreativeTestUtil.VERSION)
        session::registries.forceSet(registries())
        session::connection.forceSet(NetworkConnection(ServerAddress("h"), false, serverProtocol = serverProtocol))
        session::sessionId.forceSet(UUID.randomUUID())
        session::world.forceSet(World(session))
        session::util.forceSet(SessionUtil(session))
        session::error.forceSet(DataObserver(null))
    }

    private val allTags by lazy {
        val required = SyncedRegistries.REQUIRED_TAGS.entries.associate { (registry, names) -> registry.path to names.map { it.path } }
        (tags.keys + required.keys).associateWith { tags[it].orEmpty() + required[it].orEmpty() }
    }

    fun `finish configuration empties the lists of the last play phase`() {
        val session = session()
        session.record()
        session.configuration = server(tags = allTags)
        val entry = PlayerAdditional("Old")
        session.tabList.uuid[UUID(0L, 1L)] = entry
        session.tabList.name["Old"] = entry
        session.tabList.seen["Old"] = UUID(0L, 1L)
        session.scoreboard.teams["old"] = Team("old")
        session.scoreboard.objectives["old"] = ScoreboardObjective("old")
        ReadyS2CP(PlayInByteBuffer(ByteArray(0), session)).handle(session)
        assertEquals(session.tabList.uuid.size, 0)
        assertEquals(session.tabList.name.size, 0)
        assertEquals(session.tabList.seen["Old"], UUID(0L, 1L))
        assertEquals(session.scoreboard.teams.size, 0)
        assertEquals(session.scoreboard.objectives.size, 0)
    }

    fun `an unreadable entry in any synchronized registry disconnects at finish configuration`() {
        val session = session()
        val connection = session.connection as NetworkConnection
        val client = NettyClient(connection, session)
        val sent = session.record()
        session.configuration = server(tags = allTags).apply {
            for (id in SyncedRegistries.IDS) {
                addEntries(id, listOf(ResourceLocation.of("lb:unreadable") to "Not a registry entry"))
            }
        }
        val type = PacketType("finish_configuration", null, null, barrier = true)
        client.receiver.onReceive(type, ReadyS2CP(PlayInByteBuffer(ByteArray(0), session)))
        assertFalse(connection.active)
        assertTrue(sent.isEmpty())
        assertEquals(connection.lastState, ProtocolStates.CONFIGURATION)
        val error = connection.failure as PacketHandleException
        assertEquals(error.packet, "finish_configuration" to ProtocolStates.CONFIGURATION)
        val report = DisconnectReport.build(session, error).text()
        for (id in SyncedRegistries.IDS) {
            assertTrue("$id/lb:unreadable: Failed to parse value" in report, id.toString())
        }
    }

    fun `native configuration reports missing references in their target registry`() {
        val session = session()
        val sent = session.record()
        val target = rl("world_clock")
        session.configuration = server(tags = allTags, listed = unlisted("world_clock", "the_end"))
        val failure = runCatching { ReadyS2CP(PlayInByteBuffer(ByteArray(0), session)).handle(session) }.exceptionOrNull() as RegistryLoadException
        val report = failure.sections.first { it.title == "Loading info" }["Errors"]
        assertTrue("minecraft:root/$target: Unbound values" in report.orEmpty(), report)
        assertTrue("[minecraft:the_end]" in report.orEmpty(), report)
        assertTrue(sent.isEmpty())
    }

    fun `native configuration accepts mixed NBT lists in enchantments`() {
        val session = session()
        val sent = session.record()
        session.configuration = server(tags = allTags)
        val sounds = listOf("minecraft:item.trident.riptide_1", mapOf("sound_id" to "lb:custom"), "minecraft:item.trident.riptide_3")
        val terms = listOf("lb:named", mapOf("type" to "minecraft:killed_by_player"))
        val effects = mapOf(
            "minecraft:trident_sound" to sounds,
            "minecraft:tick" to listOf(mapOf(
                "effect" to mapOf("type" to "minecraft:play_sound", "sound" to sounds, "pitch" to 1.0f, "volume" to 1.0f),
                "requirements" to mapOf("type" to "minecraft:all_of", "terms" to terms),
            )),
        )
        val entry = resolved.data("enchantment", "riptide").map() + ("effects" to effects)
        val bytes = PlayOutByteBuffer(session).apply {
            writeString("minecraft:enchantment")
            writeVarInt(1)
            writeString("minecraft:custom")
            writeBoolean(true)
            ItemNbt.write(this, entry)
        }.toArray()
        RegistriesS2CP(PlayInByteBuffer(bytes, session)).handle(session)
        ReadyS2CP(PlayInByteBuffer(ByteArray(0), session)).handle(session)
        assertEquals(session.registries.data("enchantment", "custom").map()["effects"], effects)
        assertTrue(sent.single().first is ReadyC2SP)
        assertEquals((session.connection as NetworkConnection).state, ProtocolStates.PLAY)
    }

    fun `a translated login with unknown and unreadable values in every registry joins`() {
        val session = session(ProtocolVersion.v26_3.version)
        fun broken(value: Any?): Any? = when (value) {
            is Map<*, *> -> value.mapValues { broken(it.value) } + ("type" to "lb:unknown")
            is List<*> -> value.map { broken(it) }
            else -> "Not Known"
        }
        session.configuration = server(tags = allTags).apply {
            for (id in SyncedRegistries.IDS) {
                val data = resolved.syncedData[id]!!.values.first()
                val fields = (data as? Map<*, *>)?.keys.orEmpty().map { data.map() + (it to "Not Known") }
                addEntries(id, (fields + listOf(broken(data), "Not Known", emptyMap<String, Any>(), listOf(5), data)).mapIndexed { index, value -> ResourceLocation.of("lb:x$index") to value })
            }
        }
        val sent = session.record()
        ReadyS2CP(PlayInByteBuffer(ByteArray(0), session)).handle(session)
        for (id in SyncedRegistries.IDS) {
            val entries = session.registries.synced[id]!!
            assertEquals(entries.size, session.registries.syncedRegistry(id)!!.size, id.toString())
            val (name, _) = entries.last()
            assertEquals(session.registries.syncedData[id]!![name], resolved.syncedData[id]!!.values.first(), id.toString())
            assertEquals(session.registries.syncedRegistry(id)!!.getOrNull(entries.size - 1).let { (it as? RegistryItem)?.identifier ?: it }, name)
        }
        assertTrue(sent.single().first is ReadyC2SP)
        val login = PlayOutByteBuffer(session).apply {
            writeInt(1); writeBoolean(false); writeVarInt(1); writeString("minecraft:overworld")
            repeat(3) { writeVarInt(8) }
            repeat(3) { writeBoolean(false) }
            writeVarInt(session.registries.dimension.getId(session.registries.dimension[ResourceLocation.of("lb:x0")]!!)); writeString("minecraft:overworld")
            writeVarInt(0); writeVarInt(0); writeBoolean(false); writeBoolean(false); writeVarInt(0); writeVarInt(63)
            writeBoolean(false); writeBoolean(false)
        }
        InitializeS2CP(PlayInByteBuffer(login.toArray(), session)).handle(session)
        assertNull(session.error)
        assertEquals(session.state, PlaySessionStates.SPAWNING)
    }

    /** Records each packet with the protocol state it leaves in. */
    private fun PlaySession.record(): List<Pair<C2SPacket, ProtocolStates?>> {
        val connection = connection as NetworkConnection
        connection.state = ProtocolStates.CONFIGURATION
        val sent = ArrayList<Pair<C2SPacket, ProtocolStates?>>()
        connection::client.forceSet(Proxy.newProxyInstance(ClientNetwork::class.java.classLoader, arrayOf(ClientNetwork::class.java)) { _, method, arguments ->
            if (method.name == "send") sent += (arguments[0] as C2SPacket) to connection.state
            null
        } as ClientNetwork)
        return sent
    }

    fun `finish configuration is answered while a pack reload runs`() {
        val session = session()
        val sent = session.record()
        session.configuration = server(tags = allTags)
        val running = CountDownLatch(1)
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        PackService.run {
            running.countDown()
            release.await(30, TimeUnit.SECONDS)
            session.connection.send(ResourcepackC2SP(UUID(0L, 1L), ResourcepackC2SP.ResourcePackStates.SUCCESSFULLY))
            done.countDown()
        }
        try {
            assertTrue(running.await(30, TimeUnit.SECONDS))
            ReadyS2CP(PlayInByteBuffer(ByteArray(0), session)).handle(session)
            assertTrue(sent.single().first is ReadyC2SP)
            assertEquals(sent.single().second, ProtocolStates.CONFIGURATION)
            assertEquals((session.connection as NetworkConnection).state, ProtocolStates.PLAY)
        } finally {
            release.countDown()
        }
        assertTrue(done.await(30, TimeUnit.SECONDS))
        assertTrue(sent.last().first is ResourcepackC2SP)
        assertEquals(sent.last().second, ProtocolStates.PLAY)
        assertNotNull(DefaultPackets.C2S[ProtocolStates.PLAY]!![ResourcepackC2SP::class])
    }

    fun `failed registries are not answered`() {
        val session = session()
        val sent = session.record()
        session.configuration = server(tags = allTags, listed = mapOf("frog_variant" to listOf("tropical")))
        val error = runCatching { ReadyS2CP(PlayInByteBuffer(ByteArray(0), session)).handle(session) }.exceptionOrNull()!!
        assertEquals(sent, emptyList<Any>())
        assertEquals((session.connection as NetworkConnection).state, ProtocolStates.CONFIGURATION)

        val report = DisconnectReport.build(session, PacketHandleException(error).apply { packet = "finish_configuration" to ProtocolStates.CONFIGURATION }).text()
        val lines = report.lines()
        assertEquals(lines[0], "---- LibreBlock Network Protocol Error Report ----")
        assertEquals(lines.filter { it.startsWith("-- ") }, listOf("-- Loading info --", "-- Received Elements and Tags --", "-- Incoming Packet --", "-- Connection --", "-- System Details --"))
        assertTrue("Description: Registry Loading\n\n" in report, report)
        assertTrue("RegistryLoadException: Failed to load registries due to errors" in report, report)
        assertTrue("\n\tErrors: \n\t\tminecraft:frog_variant/minecraft:tropical: Failed to find resource minecraft:frog_variant/tropical.json for element minecraft:tropical\n\n" in report, report)
        assertTrue("\n\tDynamic Registries: \n\t\t" in report, report)
        assertTrue("\n\t\tminecraft:frog_variant: elements=1 tags=0\n" in report, report)
        assertTrue("\n\tStatic Registries: \n\t\t" in report, report)
        assertTrue("\n\tType: clientbound/minecraft:finish_configuration\n\tIs Terminal: true\n\tIs Skippable: false\n" in report, report)
        assertTrue("\n\tProtocol: configuration\n\tFlow: CLIENTBOUND\n\tIs Local: " in report, report)
    }

    /** Failures outside the entries have neither the loading info nor the received elements. */
    fun `disconnect report of a missing required entry`() {
        val error = runCatching { SyncedRegistryCollector.checkRequired(registries(), TagManager()) }.exceptionOrNull()!!
        val report = DisconnectReport.build(session(), PacketHandleException(error).apply { packet = "finish_configuration" to ProtocolStates.CONFIGURATION }).text()
        assertTrue("Description: Packet handling error\n" in report, report)
        assertFalse("Loading info" in report)
        assertFalse("Received Elements" in report)
    }

    fun `finish configuration rejects malformed effects and keeps readable effects`() {
        fun finish(vararg effects: Map<String, Any>): PlaySession {
            val session = session()
            val requirements = mapOf("type" to "minecraft:all_of", "terms" to listOf(
                mapOf("type" to "minecraft:killed_by_player"),
                mapOf("type" to "minecraft:random_chance", "chance" to 0.5f),
            ))
            val component = mapOf("minecraft:tick" to effects.map { mapOf("effect" to it, "requirements" to requirements) })
            session.configuration = server(tags = allTags).apply { addEntries(rl("enchantment"), listOf(rl("custom") to resolved.data("enchantment", "sharpness").map() + ("effects" to component))) }
            ReadyS2CP(PlayInByteBuffer(ByteArray(0), session)).handle(session)
            assertEquals(session.registries.data("enchantment", "custom").map()["effects"], component)
            return session
        }
        val function = mapOf("type" to "minecraft:run_function", "function" to "lb:tick")
        val levels = listOf("min_duration", "max_duration", "min_amplifier", "max_amplifier").associateWith { 1.0f }
        val session = finish(
            function, mapOf("type" to "minecraft:all_of", "effects" to listOf(function)),
            mapOf("type" to "minecraft:summon_entity", "entity" to listOf("minecraft:pig", "minecraft:cow")),
            mapOf("type" to "minecraft:apply_mob_effect", "to_apply" to listOf("minecraft:slowness")) + levels,
        )
        assertNull(session.error)
        assertEquals((session.connection as NetworkConnection).state, ProtocolStates.PLAY)
        assertThrows(RegistryLoadException::class.java) { finish(mapOf("type" to "minecraft:ignite")) }
        assertThrows(RegistryLoadException::class.java) { finish(mapOf("type" to "lb:own")) }
        assertThrows(RegistryLoadException::class.java) { finish(mapOf("type" to "minecraft:summon_entity", "entity" to "minecraft:missing")) }
    }

    fun `translated configuration recovers from unknown enchantment effects and conditions`() {
        val session = session(ProtocolVersion.v26_3.version)
        val requirements = mapOf("type" to "minecraft:all_of", "terms" to listOf(
            mapOf("type" to "minecraft:killed_by_player"), mapOf("type" to "lb:own"),
            mapOf("type" to "minecraft:random_chance", "chance" to mapOf("type" to "lb:own")),
        ))
        val effects = listOf(
            mapOf("type" to "minecraft:run_function", "function" to "lb:tick"),
            mapOf("type" to "lb:own"),
            mapOf("type" to "minecraft:summon_entity", "entity" to "minecraft:missing"),
            mapOf("type" to "minecraft:ignite"),
        ).map { mapOf("effect" to it, "requirements" to requirements) }
        session.configuration = server(tags = allTags).apply {
            addEntries(rl("enchantment"), listOf(rl("custom") to resolved.data("enchantment", "sharpness").map() + ("effects" to mapOf("minecraft:tick" to effects))))
        }
        ReadyS2CP(PlayInByteBuffer(ByteArray(0), session)).handle(session)
        assertEquals(session.registries.data("enchantment", "custom").map()["effects"], mapOf("minecraft:tick" to effects.take(3)))
        assertEquals((session.connection as NetworkConnection).state, ProtocolStates.PLAY)
    }

    fun `a feature pack alone holds no entry`() {
        fails("minecraft:worldgen/biome/minecraft:plains: Failed to find resource minecraft:worldgen/biome/plains.json for element minecraft:plains", server(packs = listOf(pack("redstone_experiments")), listed = mapOf("worldgen/biome" to listOf("plains"))))
        fails("Failed to find resource ", server(packs = emptyList()))
        fails("Failed to find resource ", server(packs = listOf(pack("core", "26.3"))))
    }

    fun `feature packs change no entry`() {
        val both = server(packs = listOf(core, pack("trade_rebalance"))).finish()
        val arrow = both.damageType[rl("arrow")]!!
        assertEquals(listOf(arrow.messageId, arrow.exhaustion.toFloat()), listOf("arrow", 0.1f))
        for (id in SyncedRegistries.IDS) assertEquals(both.syncedData[id], resolved.syncedData[id], id.toString())
        assertEquals(server(packs = listOf(pack("trade_rebalance"), core, pack("redstone_experiments"), pack("minecart_improvements"))).finish().syncedData[rl("damage_type")], resolved.syncedData[rl("damage_type")])
    }

    fun `entries with data replace the pack entry`() {
        val registries = registries()
        server(listed = mapOf("trim_pattern" to emptyList())).apply {
            addEntries(rl("trim_pattern"), listOf(rl("coast") to mapOf("asset_id" to "minecraft:other", "description" to "Other"), rl("bolt") to null))
        }.finish(registries)
        assertEquals(registries.data("trim_pattern", "coast"), mapOf("asset_id" to "minecraft:other", "description" to "Other", "decal" to false))
        assertEquals(registries.data("trim_pattern", "bolt").map()["asset_id"], "minecraft:bolt")
        assertEquals(registries.syncedRegistry(rl("trim_pattern"))!!.size, 2)
    }

    fun `ids follow the order the server lists`() {
        val registries = server(listed = mapOf("wolf_variant" to listOf("woods", "pale"))).finish()
        assertEquals((0..2).map { registries.wolfVariants.getOrNull(it)?.identifier }, listOf(rl("woods"), rl("pale"), null))
        assertNull(registries.wolfVariants[rl("ashen")])
        assertEquals((0..3).map { resolved.wolfVariants.getOrNull(it)?.identifier?.path }, listOf("ashen", "black", "chestnut", "pale"))
        assertEquals(resolved.biome.getId(resolved.biome[rl("plains")]!!), 42)
        assertEquals(listOf("the_end", "the_nether").map { resolved.dimension.getId(resolved.dimension[rl(it)]!!) }, listOf(2, 3))
        assertEquals(listOf("in_fire", "in_wall", "indirect_magic", "mob_attack", "mob_attack_no_aggro").map { resolved.damageType.getId(resolved.damageType[rl(it)]!!) }, listOf(21, 22, 23, 28, 29))
    }

    fun `entries missing from the pack fail`() {
        fails("Failed to find resource minecraft:painting_variant/not_in_pack.json for element minecraft:not_in_pack", server(listed = mapOf("painting_variant" to listOf("not_in_pack"))))
        fails("Failed to find resource minecraft:frog_variant/tropical.json for element minecraft:tropical", server(listed = mapOf("frog_variant" to listOf("tropical"))))
        fails("Failed to find resource minecraft:block_sound_set/not_a_set.json for element minecraft:not_a_set", server(listed = mapOf("block_sound_set" to listOf("not_a_set"))))
        fails("Adding duplicate key 'ResourceKey[minecraft:trim_pattern / minecraft:bolt]' to registry", server(listed = mapOf("trim_pattern" to listOf("bolt", "bolt"))))
    }

    fun `unbound references only warn`() {
        kept("Unbound tag reference #minecraft:infiniburn_nether in minecraft:block", server(tags = without("block", "infiniburn_nether"), listed = mapOf("dimension_type" to listOf("the_nether"))))
        kept("Unbound tag reference #minecraft:enchantable/sharp_weapon in minecraft:item", server(tags = without("item", "enchantable/sharp_weapon"), listed = mapOf("enchantment" to listOf("sharpness"))))
        kept("Unbound tag reference #minecraft:exclusive_set/riptide in minecraft:enchantment", server(tags = without("enchantment", "exclusive_set/riptide")))
        kept("Unbound reference minecraft:thorns in minecraft:damage_type", server(listed = unlisted("damage_type", "thorns") + mapOf("enchantment" to listOf("thorns"))))
        kept("Unbound reference minecraft:sulfur_cube_hot in minecraft:damage_type", server(listed = unlisted("damage_type", "sulfur_cube_hot") + mapOf("sulfur_cube_archetype" to listOf("hot"))))
        kept("Unbound tag reference #minecraft:sulfur_cube_archetype/regular in minecraft:item", server(tags = without("item", "sulfur_cube_archetype/regular"), listed = mapOf("sulfur_cube_archetype" to listOf("regular"))))
        kept("Unbound reference minecraft:default in minecraft:test_environment", server(listed = mapOf("test_environment" to emptyList())))
        kept("Unbound reference minecraft:honeycomb in minecraft:block_transformer", server(listed = unlisted("block_transformer", "honeycomb")))
        kept("Unbound tag reference #minecraft:quick_actions in minecraft:dialog", server(tags = without("dialog", "quick_actions")))
        kept("Unbound tag reference #minecraft:pause_screen_additions in minecraft:dialog", server(tags = without("dialog", "pause_screen_additions")))
        kept("Unbound reference minecraft:the_end in minecraft:world_clock", server(listed = unlisted("world_clock", "the_end")))
        for ((registry, names) in tags) for (name in names) kept("Unbound tag reference #minecraft:$name in minecraft:$registry", server(tags = without(registry, name)))

        server(listed = mapOf("dialog" to listOf("server_links"), "timeline" to emptyList(), "dimension_type" to listOf("overworld")), tags = without("dialog", "quick_actions") - "timeline" + ("timeline" to listOf("in_overworld"))).finish()
        server(listed = unlisted("damage_type", "thorns") + unlisted("enchantment", "thorns")).finish()
        server(listed = unlisted("dispense_behavior", "honeycomb") + unlisted("block_transformer", "honeycomb")).finish()
        val accepted = server(listed = mapOf("test_instance" to listOf("always_pass"), "test_environment" to listOf("default"))).finish().data("test_instance", "always_pass").map()
        assertEquals(listOf("max_ticks", "setup_ticks", "required", "padding", "rotation").map { accepted[it] }, listOf(1, 1, false, 0, "none"))
    }

    fun `each problem is logged once and again only for new registry data`() {
        val registries = registries()
        fun changed(registry: String, entry: String, vararg changes: Pair<String, Any?>) = resolved.data(registry, entry).map() + changes
        val trident = resolved.data("enchantment", "riptide").map().let { it + ("effects" to it["effects"].map() + ("minecraft:trident_sound" to listOf("minecraft:item.trident.riptide_1", 5, "minecraft:item.trident.riptide_3"))) }
        fun broken() = server().apply {
            addEntries(rl("jukebox_song"), listOf("a", "b").map { rl(it) to changed("jukebox_song", "cat", "sound_event" to "minecraft:no_such_sound") })
            addEntries(rl("painting_variant"), listOf(rl("a") to changed("painting_variant", "kebab", "asset_id" to 5), rl("b") to changed("painting_variant", "kebab") - "width", rl("c") to 5))
            addEntries(rl("worldgen/biome"), listOf(rl("a") to changed("worldgen/biome", "plains", "attributes" to mapOf("minecraft:gameplay/bed_rule" to mapOf("can_sleep" to "never ever")))))
            addEntries(rl("enchantment"), listOf(rl("a") to trident))
            addEntries(rl("block_transformer"), listOf(rl("a") to listOf(mapOf("block_state_provider" to mapOf("type" to "minecraft:copy_properties", "source" to mapOf("type" to "minecraft:simple", "state" to 5))))))
            addEntries(rl("dialog"), listOf(rl("a") to mapOf("type" to "lb:unknown", "title" to "a")))
        }
        val expected = listOf(
            "Unreadable minecraft:painting_variant entry minecraft:a, without: asset_id,",
            "Unreadable minecraft:painting_variant entry minecraft:b, a field is missing,",
            "Unreadable minecraft:painting_variant entry minecraft:c, without all of it,",
            "Unreadable trident sound (Not a sound event: 5)",
            "Unreadable block state provider (Expected identifier for block state id: 5)",
            "Unreadable minecraft:dialog entry minecraft:a, without: type,",
            "Unbound reference minecraft:no_such_sound in minecraft:sound_event",
        )
        repeat(2) {
            val all = LogCapture.warnings {
                broken().finish(registries)
                registries.jukeboxSong.validate(registries)
            }
            assertEquals(all.size, all.toSet().size, "$all")
            val logged = all.filter { "in a synchronized registry" in it }.map { it.removeSuffix(" in a synchronized registry") }
            assertEquals(logged.sorted(), expected.sorted())
            assertEquals((all - logged.map { "$it in a synchronized registry" }.toSet()).map { it.substringBefore(":") }, listOf("Unreadable bed rule"))
        }
        assertEquals(registries.data("jukebox_song", "a").map()["sound_event"], "minecraft:no_such_sound")
        assertEquals(registries.data("enchantment", "a").map()["effects"].map()["minecraft:trident_sound"], trident["effects"].map()["minecraft:trident_sound"])
        assertEquals(warnings { registries.jukeboxSong.validate(registries) }, emptyList<String>())
    }

    fun `dimension types`() {
        val overworld = resolved.dimension[rl("overworld")]!!.properties
        assertEquals(listOf(overworld.minY, overworld.height, overworld.skyLight, overworld.ambientLight.base, overworld.defaultClock, overworld.environment.skybox), listOf(-64, 384, true, 0.0f, rl("overworld"), SkyBox.OVERWORLD))
        assertFalse(overworld.environment.hasCeiling)
        assertEquals(overworld.environment.attributes.size, 8)
        assertEquals(overworld.environment.attributes[EnvironmentAttributes.CLOUD_COLOR], AttributeModifier.Override(EnvColor.argb(0xccffffff.toInt())))
        assertTrue(resolved.dimension[rl("overworld_caves")]!!.properties.environment.hasCeiling)

        val nether = resolved.dimension[rl("the_nether")]!!.properties
        assertEquals(listOf(nether.minY, nether.height, nether.skyLight, nether.ambientLight.base, nether.defaultClock, nether.environment.skybox, nether.cardinalLight), listOf(0, 256, false, 0.1f, null, SkyBox.NONE, CardinalLight.NETHER))
        assertEquals(nether.environment.attributes[EnvironmentAttributes.SKY_LIGHT_LEVEL], AttributeModifier.Override(4.0f))
        assertEquals(listOf(nether.environment.attributes[EnvironmentAttributes.WATER_EVAPORATES], nether.environment.attributes[EnvironmentAttributes.DEFAULT_DRIPSTONE_PARTICLE]), listOf(AttributeModifier.Override(true), AttributeModifier.Override(ConfiguredParticle(rl("dripping_dripstone_lava")))))
        assertEquals(resolved.data("dimension_type", "the_nether").map()["attributes"].map().size, 10)

        val end = resolved.dimension[rl("the_end")]!!.properties
        assertEquals(listOf(end.skyLight, end.ambientLight.base, end.defaultClock, end.environment.skybox, end.environment.attributes.size), listOf(true, 0.25f, rl("the_end"), SkyBox.END, 7))
        assertEquals(resolved.data("dimension_type", "the_end").map()["has_ender_dragon_fight"], true)
        assertTrue(resolved.worldClock.getId(rl("the_end")) >= 0)
        assertEquals(resolved.data("world_clock", "the_end"), emptyMap<String, Any>())
    }

    fun `biomes`() {
        fun color(rgb: Int) = AttributeModifier.Override(EnvColor.rgb(rgb))
        val plains = resolved.biome[rl("plains")]!!
        assertEquals(listOf(plains.hasPrecipitation, plains.temperature, plains.downfall, plains.waterColor?.rgb), listOf(true, 0.8f, 0.4f, 0xFF3F76E4.toInt()))
        assertEquals(listOf(plains.foliageColor, plains.dryFoliageColor, plains.grassColor), listOf(null, null, null))
        assertEquals(listOf(plains.grassModifier, plains.frozen), listOf(GrassColorModifiers.NONE, false))
        assertEquals(plains.attributes, mapOf(EnvironmentAttributes.SKY_COLOR to color(0x78a7ff)))

        val swamp = resolved.biome[rl("swamp")]!!
        assertEquals(listOf(swamp.temperature, swamp.downfall, swamp.waterColor?.rgb, swamp.foliageColor?.rgb, swamp.dryFoliageColor?.rgb), listOf(0.8f, 0.9f, 0xFF617B64.toInt(), 0xFF6A7039.toInt(), 0xFF7B5334.toInt()))
        assertEquals(swamp.grassModifier, GrassColorModifiers.SWAMP)
        assertEquals(swamp.attributes.keys, setOf(EnvironmentAttributes.SKY_COLOR, EnvironmentAttributes.WATER_FOG_COLOR, EnvironmentAttributes.BACKGROUND_MUSIC, EnvironmentAttributes.WATER_FOG_END))
        assertEquals(swamp.attributes[EnvironmentAttributes.WATER_FOG_END], AttributeModifier.Multiply(0.85f))
        assertEquals((swamp.attributes[EnvironmentAttributes.BACKGROUND_MUSIC] as AttributeModifier.Override).value.toString().contains("minecraft:music.overworld.swamp"), true)

        val frozen = resolved.biome[rl("deep_frozen_ocean")]!!
        assertEquals(listOf(frozen.temperature, frozen.frozen, frozen.waterColor?.rgb), listOf(0.5f, true, 0xFF3938C9.toInt()))
        assertEquals(frozen.attributes, mapOf(EnvironmentAttributes.SKY_COLOR to color(0x7ba4ff)))

        val basalt = resolved.biome[rl("basalt_deltas")]!!
        assertEquals(listOf(basalt.hasPrecipitation, basalt.temperature, basalt.downfall, basalt.attributes.size), listOf(false, 2.0f, 0.0f, 4))
        assertEquals(basalt.attributes[EnvironmentAttributes.FOG_COLOR], color(0x685f70))
        assertEquals(basalt.attributes[EnvironmentAttributes.AMBIENT_PARTICLES], AttributeModifier.Append(listOf(AmbientParticleEntry(rl("white_ash"), 0.118093334f))))

        val pale = resolved.biome[rl("pale_garden")]!!
        assertEquals(pale.attributes.keys, setOf(EnvironmentAttributes.SKY_COLOR, EnvironmentAttributes.FOG_COLOR, EnvironmentAttributes.WATER_FOG_COLOR, EnvironmentAttributes.BACKGROUND_MUSIC, EnvironmentAttributes.MUSIC_VOLUME))
        assertEquals(listOf(pale.attributes[EnvironmentAttributes.SKY_COLOR], pale.attributes[EnvironmentAttributes.FOG_COLOR], pale.attributes[EnvironmentAttributes.WATER_FOG_COLOR]), listOf(color(0xb9b9b9), color(0x817770), color(0x556980)))
        assertEquals(pale.attributes[EnvironmentAttributes.MUSIC_VOLUME], AttributeModifier.Override(0.0f))

        assertEquals(Biome.parseColor("#3f76e4").rgb, -12618012)
        assertEquals(Biome.parseColor("#90814d").rgb, -7306931)
        assertEquals(resolved.biome[rl("badlands")]!!.grassColor?.rgb, -7306931)
        assertEquals(resolved.biome[rl("jungle")]!!.temperature.toDouble(), 0.949999988079071)
        assertEquals(resolved.biome[rl("dark_forest")]!!.grassModifier, GrassColorModifiers.DARK_FOREST)
    }

    fun `damage and chat types`() {
        val freeze = resolved.damageType[rl("freeze")]!!
        assertEquals(listOf(freeze.messageId, freeze.scaling, freeze.exhaustion, freeze.effects, freeze.hurtSound), listOf("freeze", "when_caused_by_living_non_player", 0.0, "freezing", rl("entity.player.hurt_freeze")))
        val explosion = resolved.damageType[rl("player_explosion")]!!
        assertEquals(listOf(explosion.messageId, explosion.scaling, explosion.exhaustion.toFloat(), explosion.effects, explosion.hurtSound), listOf("explosion.player", "always", 0.1f, "hurt", rl("entity.player.hurt")))
        assertEquals(resolved.damageType[rl("campfire")]!!.messageId, resolved.damageType[rl("in_fire")]!!.messageId)
        assertEquals(resolved.damageType[rl("mace_smash")]!!.messageId, "mace_smash")

        val translator = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) = if (key?.path == "commands.message.display.outgoing") PlaceholderUtil.format("to %s: %s", parent, restricted, *data) else null
        }
        val decorated = resolved.messageType[rl("msg_command_outgoing")]!!.chat.decorate(translator, TextComponent("Steve"), TextComponent("Alex"), TextComponent("hi"))
        assertEquals(decorated.message, "to Alex: hi")
        for (part in (decorated as BaseComponent).parts) {
            part as TextComponent
            assertEquals(part.color, ChatColors.GRAY)
            assertTrue(FormattingCodes.ITALIC in part.formatting)
        }
        assertEquals(resolved.messageType[rl("chat")]!!.chat.decorate(translator, TextComponent("Steve"), null, TextComponent("hi")).message, "chat.type.text")
    }

    fun `enchantment values`() {
        fun effects(path: String) = resolved.data("enchantment", path).map()["effects"].map()
        fun attribute(path: String) = effects(path)["minecraft:attributes"].list().single().map()
        fun amounts(path: String, vararg levels: Int) = levels.map { EnchantmentValues.level(attribute(path)["amount"], it) }
        assertEquals(amounts("efficiency", 1, 2, 3, 4, 5), listOf(2.0f, 5.0f, 10.0f, 17.0f, 26.0f))
        assertEquals(listOf("id", "attribute", "operation").map { attribute("efficiency")[it] }, listOf("minecraft:enchantment.efficiency", "minecraft:mining_efficiency", "add_value"))
        assertEquals(resolved.data("enchantment", "efficiency").map()["slots"].list().map { "${attribute("efficiency")["id"]}/$it" }, listOf("minecraft:enchantment.efficiency/mainhand"))
        assertEquals(amounts("sweeping_edge", 1, 2, 3), listOf(0.5f, 0.6666667f, 0.75f))
        assertEquals(amounts("swift_sneak", 3), listOf(0.45000002f))
        assertEquals(amounts("depth_strider", 3), listOf(1.0f))
        assertEquals(amounts("aqua_affinity", 1), listOf(4.0f))
        assertEquals(listOf("attribute", "operation").map { attribute("aqua_affinity")[it] }, listOf("minecraft:submerged_mining_speed", "add_multiplied_total"))

        val charge = effects("quick_charge")["minecraft:crossbow_charge_time"]
        val random = Random(0)
        assertEquals((0..3).map { level -> EnchantmentValues.crossbowChargeTicks(if (level == 0) emptyList() else listOf(charge to level), random) }, listOf(25, 20, 15, 10))
        assertEquals(listOf(5, 6).map { EnchantmentValues.crossbowChargeTicks(listOf(charge to it), random) }, listOf(0, 0))
        val spin = effects("riptide")["minecraft:trident_spin_attack_strength"]
        assertEquals((1..3).map { EnchantmentValues.apply(spin, it, 0.0f) }, listOf(1.5f, 2.25f, 3.0f))

        fun name(path: String, level: Int) = resolved.data("enchantment", path).map().let { EnchantmentValues.name(it["description"], level, (it["max_level"] as Number).toInt(), false).message }
        assertEquals(name("binding_curse", 1), "enchantment.minecraft.binding_curse")
        assertEquals(name("sharpness", 5), "enchantment.minecraft.sharpness enchantment.level.5")
        assertEquals(InstrumentUse.of(resolved.data("instrument", "ponder_goat_horn").map()), InstrumentUse(140, 140, 16.0f, 1.0f))
        assertEquals(resolved.jukeboxSong[rl("5")]!!.let { listOf(it.soundEvent, it.comparatorOutput, it.lengthSeconds) }, listOf(rl("music_disc.5"), 15, 178.0f))
        assertEquals(resolved.motif[rl("pond")]!!.let { listOf(it.width, it.height, it.asset) }, listOf(3, 4, rl("pond")))
    }

    fun `block sound sets`() {
        fun set(path: String) = BlockSoundSet.of(resolved, rl(path))
        fun sound(set: String, action: String) = rl("block.$set.$action")
        assertEquals(set("stone"), BlockSoundSet(1.0f, 1.0f, sound("stone", "break"), sound("stone", "step"), sound("stone", "place"), sound("stone", "hit"), sound("stone", "fall")))
        assertEquals(listOf(set("anvil").volume, set("anvil").pitch, set("anvil").destroy()), listOf(0.3f, 1.0f, BlockSoundSet.BlockSound(sound("anvil", "break"), 0.65f, 0.8f)))
        assertEquals(listOf(set("metal").volume, set("metal").pitch), listOf(1.0f, 1.5f))
        assertEquals(set("metal").place()!!.let { listOf(it.sound, it.volume) }, listOf(sound("metal", "place"), 1.0f))
        assertEquals(set("metal").place()!!.pitch, 1.2f, 1.0E-6f)
        assertEquals(listOf(set("fire").breakSound, set("fire").stepSound), listOf(sound("fire", "extinguish"), sound("wool", "step")))
        assertEquals(resolved.data("block_sound_set", "fire").map()["break_sound"], mapOf("sound_id" to "minecraft:block.fire.extinguish"))
        assertEquals(set("dried_ghast"), BlockSoundSet(breakSound = sound("dried_ghast", "break"), stepSound = sound("dried_ghast", "step"), fallSound = sound("dried_ghast", "fall")))
        assertEquals(set("lily_pad"), BlockSoundSet(1.0f, 1.0f, sound("big_dripleaf", "break"), sound("big_dripleaf", "step"), sound("lily_pad", "place"), sound("big_dripleaf", "hit"), sound("big_dripleaf", "fall")))
        assertEquals(set("nether_wart").let { listOf(it.breakSound, it.placeSound, it.stepSound) }, listOf(sound("nether_wart", "break"), rl("item.nether_wart.plant"), sound("stone", "step")))
        assertNull(set("resin").hit())
        for (id in resolved.syncedData[rl("block_sound_set")]!!.keys) for (sound in BlockSoundSet.of(resolved, id).let { listOf(it.breakSound, it.stepSound, it.placeSound, it.hitSound, it.fallSound) }) {
            if (sound != null) assertTrue(resolved.soundEvent.getId(sound) >= 0, "$id $sound")
        }
    }

    /** The record of [tool] that wins on a clicked [block] (item/use-gaps 8): its number, the rule that matched and what the client does. */
    private fun evaluate(tool: String, block: String, face: Directions = Directions.UP, tags: Set<String> = emptySet(), above: Set<String> = setOf("air")): Triple<Int, Map<*, *>, BlockTransformerBehavior.Transform>? {
        fun test(predicate: Map<*, *>): Boolean = when (BlockPredicates.type(predicate)) {
            "matching_blocks" -> predicate["blocks"] == "minecraft:$block" && predicate["offset"] == null
            "matching_block_tag" -> predicate["tag"].toString().removePrefix("minecraft:") in (if (predicate["offset"] == listOf(0, 1, 0)) above else tags.also { assertNull(predicate["offset"]) })
            "all_of" -> predicate["predicates"].list().all { test(it.map()) }
            else -> throw IllegalArgumentException("Unexpected predicate $predicate")
        }
        val records = resolved.data("block_transformer", tool).list().map { it.map() }
        val transform = BlockTransformerBehavior.match(records, face, resolved) { test(it) } ?: return null
        val record = records.indexOfFirst { BlockTransformerBehavior.match(listOf(it), face, resolved) { predicate -> test(predicate) } != null }
        val rule = records[record]["block_state_provider"].map()["rules"].list().map { it.map() }.first { test(it["if_true"].map()) }
        return Triple(record + 1, rule, transform)
    }

    private fun properties(block: String) = BlockStateTable.entries()["minecraft:$block"].map()["properties"]?.map()?.keys ?: emptySet<Any?>()

    fun `block transformer records`() {
        val strip = evaluate("axe", "oak_log")!!
        assertEquals(strip.first, 1)
        assertEquals(strip.second, resolved.data("block_transformer", "axe").list()[0].map()["block_state_provider"].map()["rules"].list()[1])
        assertEquals(strip.second["then"], mapOf("type" to "minecraft:copy_properties", "source" to mapOf("id" to "minecraft:stripped_oak_log", "properties" to mapOf("axis" to "y"))))
        assertEquals(strip.third, BlockTransformerBehavior.Transform("minecraft:item.axe.strip", null, false, true))
        assertEquals(properties("oak_log"), properties("stripped_oak_log"))

        val wax = evaluate("axe", "waxed_exposed_cut_copper_stairs")!!
        assertEquals(wax.first, 5)
        assertEquals(wax.second["then"].map()["source"].map()["id"], "minecraft:exposed_cut_copper_stairs")
        assertEquals(wax.third, BlockTransformerBehavior.Transform("minecraft:item.axe.wax_off", 3004, false, false))
        assertEquals(properties("exposed_cut_copper_stairs"), setOf("facing", "half", "shape", "waterlogged"))
        assertEquals(properties("waxed_exposed_cut_copper_stairs"), properties("exposed_cut_copper_stairs"))

        val chest = evaluate("axe", "oxidized_copper_chest")!!
        assertEquals(chest.first, 3)
        assertEquals(chest.second["then"].map()["source"].map()["id"], "minecraft:weathered_copper_chest")
        assertEquals(chest.third, BlockTransformerBehavior.Transform("minecraft:item.axe.scrape", 3005, true, false))
        assertNull(evaluate("axe", "copper_block"))
        assertNull(evaluate("honeycomb", "waxed_copper_block"))
        assertEquals(evaluate("honeycomb", "copper_door")!!.let { listOf(it.first, it.third) }, listOf(3, BlockTransformerBehavior.Transform("minecraft:item.honeycomb.wax_on", 3003, false, true)))

        val rooted = evaluate("hoe", "rooted_dirt", Directions.DOWN)!!
        assertEquals(listOf(rooted.first, rooted.second["then"], rooted.third.sound), listOf(2, mapOf("id" to "minecraft:dirt"), "minecraft:item.hoe.till"))
        val coarse = evaluate("hoe", "coarse_dirt")!!
        assertEquals(listOf(coarse.first, coarse.second["then"]), listOf(1, mapOf("id" to "minecraft:dirt")))
        assertEquals(coarse.second, resolved.data("block_transformer", "hoe").list()[0].map()["block_state_provider"].map()["rules"].list()[1])
        assertNull(evaluate("hoe", "coarse_dirt", above = emptySet()))
        assertEquals(evaluate("hoe", "coarse_dirt", tags = setOf("turns_into_farmland"))!!.second["then"], mapOf("id" to "minecraft:farmland", "properties" to mapOf("moisture" to "0")))
        assertNull(evaluate("hoe", "coarse_dirt", Directions.DOWN))
        assertNull(evaluate("shovel", "dirt", Directions.DOWN, tags = setOf("turns_into_dirt_path")))
        assertEquals(evaluate("shovel", "dirt", tags = setOf("turns_into_dirt_path"))!!.third, BlockTransformerBehavior.Transform("minecraft:item.shovel.flatten", null, false, true))
        assertNull(evaluate("shovel", "dirt", tags = setOf("turns_into_dirt_path"), above = emptySet()))
    }

    fun `block state keys`() {
        val references = SyncedReferences()
        fun provider(provider: Any?) = SyncedSchemas.decode(rl("worldgen/block_state_provider"), provider, references)
        fun unreadable(provider: Any?) = assertEquals(provider(provider), mapOf("type" to "libreblock:unreadable"))
        provider(mapOf("id" to "minecraft:dirt"))
        provider(mapOf("id" to "minecraft:farmland", "properties" to mapOf("moisture" to "0")))
        provider(mapOf("type" to "minecraft:simple", "state" to "minecraft:dirt"))
        unreadable(mapOf("Name" to "minecraft:dirt"))
        unreadable(mapOf("Name" to "minecraft:dirt", "Properties" to mapOf("moisture" to "0")))
        unreadable("minecraft:dirt")
        unreadable(mapOf("id" to "minecraft:dirt", "type" to "minecraft:simple", "state" to "minecraft:dirt"))
        assertEquals(provider(mapOf("type" to "minecraft:unknown", "a" to 1)), mapOf("type" to "minecraft:unknown", "a" to 1))
        unreadable(mapOf("type" to "minecraft:weighted", "entries" to emptyList<Any>()))
        assertEquals(provider(mapOf("type" to "minecraft:copy_properties", "source" to mapOf("Name" to "minecraft:dirt"))), mapOf("type" to "minecraft:copy_properties", "source" to mapOf("type" to "libreblock:unreadable")))
        provider(mapOf("type" to "minecraft:copy_properties", "source" to "minecraft:podzol_beneath_tree"))
        val noise = mapOf("type" to "minecraft:noise", "seed" to 1, "scale" to 1.0f, "states" to listOf("minecraft:dirt"))
        provider(noise + ("noise" to mapOf("base_octave" to 0, "octave_count" to 2, "amplitude_modifiers" to listOf(1.0, 1.0), "normalize" to "legacy")))
        unreadable(noise + ("noise" to mapOf("base_octave" to 33)))
        unreadable(noise + ("noise" to mapOf("base_octave" to 0, "amplitude_modifiers" to listOf(1.0, 1.0))))
        unreadable(noise + ("noise" to emptyMap<String, Any>()))
        val dual = noise + mapOf("type" to "minecraft:dual_noise", "noise" to mapOf("base_octave" to 0), "slow_noise" to mapOf("base_octave" to 0), "slow_scale" to 1.0f)
        for (variety in listOf<Any>(3, listOf(1, 64), mapOf("min_inclusive" to 1, "max_inclusive" to 3))) provider(dual + ("variety" to variety))
        for (variety in listOf<Any>(0, listOf(3, 1), listOf(1, 65), listOf(1))) unreadable(dual + ("variety" to variety))

        server().apply { addEntries(rl("worldgen/block_state_provider"), listOf(rl("a") to mapOf("id" to "minecraft:not_a_block"))) }.finish()
        val session = createSession()
        val level = session.camera.interactions.use.predictions.level
        with(BlockPredicates) {
            assertEquals(level.state(mapOf("id" to "minecraft:farmland", "properties" to mapOf("moisture" to "7")))?.let { it.value("moisture") }, "7")
            assertEquals(level.state(mapOf("id" to "minecraft:farmland", "properties" to mapOf("moisture" to 7)))?.let { it.value("moisture") }, "0") // only strings count
            assertNull(level.state(mapOf("Name" to "minecraft:farmland")))
        }
        assertEquals(BlockTransformerBehavior.match(listOf(mapOf("block_state_provider" to mapOf("id" to "minecraft:dirt"))), Directions.UP, session.registries) { true }?.consume, true)
        assertNull(BlockTransformerBehavior.match(listOf(mapOf("block_state_provider" to mapOf("Name" to "minecraft:dirt"))), Directions.UP, session.registries) { true })
    }

    fun `dispense behaviors and providers`() {
        assertEquals(resolved.data("dispense_behavior", "tnt").list().map { it.map()["type"] }, listOf("minecraft:equip_sulfur_cube", "minecraft:spawn_tnt"))
        val charge = resolved.data("dispense_behavior", "fire_charge").list().single().map()
        assertEquals(listOf(charge["type"], charge["offset"], charge["scale"], (charge["uncertainty"] as Number).toFloat(), charge["power"]), listOf("minecraft:shoot_projectile", listOf(0.0, 0.0, 0.0), 1.0, 6.6666665f, 1.0))
        assertEquals(charge["sound"], mapOf("sound" to "minecraft:entity.blaze.shoot", "volume" to 2.0, "pitch" to mapOf("type" to "minecraft:trapezoid", "min" to 0.8, "max" to 1.2, "plateau" to 0.0)))
        assertEquals(SyncedSchemas.decode(rl("dispense_behavior"), listOf(mapOf("offset" to listOf(0.0, 0.0, 0.0)))), emptyList<Any>())
        assertEquals(SyncedSchemas.decode(rl("dispense_behavior"), mapOf("type" to "minecraft:drop_item")), emptyList<Any>())

        val plain = resolved.data("worldgen/block_state_provider", "flower_plain").map()
        assertEquals(listOf(plain["type"], (plain["threshold"] as Number).toFloat(), (plain["high_chance"] as Number).toFloat(), plain["default_state"]), listOf("minecraft:noise_threshold", -0.8f, 0.33333334f, "minecraft:dandelion"))
        assertEquals(listOf(plain["low_states"].list().size, plain["high_states"].list().size), listOf(4, 4))
        val propagule = resolved.data("worldgen/block_state_provider", "mangrove_propagule").map()
        assertEquals(listOf(propagule["property"], propagule["values"].map()["min_inclusive"], propagule["values"].map()["max_inclusive"]), listOf("age", 0, 4))
        assertEquals(propagule["source"], mapOf("id" to "minecraft:mangrove_propagule", "properties" to mapOf("age" to "0", "hanging" to "true", "stage" to "0", "waterlogged" to "false")))
    }

    fun `dialogs`() {
        fun dialog(path: String) = DialogCodec.decode(resolved.data("dialog", path), resolved, null, { true })
        val quick = dialog("quick_actions")
        val list = quick.type as DialogType.DialogList
        assertEquals(listOf(list.dialogs, list.buttonWidth, list.columns, list.exit?.width, list.exit?.action), listOf(DialogSet.Tag(rl("quick_actions")), 310, 1, 200, null))
        assertEquals(listOf(list.exit?.label?.message, quick.title.message, quick.externalTitle?.message), listOf("gui.back", "menu.quick_actions.title", "menu.quick_actions"))
        assertEquals((dialog("custom_options").type as DialogType.DialogList).dialogs, DialogSet.Tag(rl("pause_screen_additions")))
        val links = dialog("server_links")
        val type = links.type as DialogType.ServerLinks
        assertEquals(listOf(type.buttonWidth, type.columns, type.exit?.width, links.title.message), listOf(310, 1, 200, "menu.server_links.title"))
        assertEquals(listOf(links.pause, links.canCloseWithEscape, links.body.size, links.inputs.size), listOf(true, true, 0, 0))
    }

    fun `animal and sound variants`() {
        val pale = resolved.wolfVariants[rl("pale")]!!
        assertEquals(listOf(pale.assets.wild, pale.assets.tame, pale.assets.angry), listOf("wolf", "wolf_tame", "wolf_angry").map { rl("entity/wolf/$it") })
        assertEquals(listOf(pale.babyAssets.wild, pale.babyAssets.tame, pale.babyAssets.angry), listOf("wolf_baby", "wolf_tame_baby", "wolf_angry_baby").map { rl("entity/wolf/$it") })
        assertEquals(resolved.wolfVariants[rl("woods")]!!.babyAssets.angry, rl("entity/wolf/wolf_woods_angry_baby"))
        assertEquals(resolved.wolfVariants.getId(pale), 3)
        assertEquals(resolved.catVariants.getId(resolved.catVariants[rl("jellie")]!!), 4)
        for ((registry, variants) in listOf("pig_variant" to resolved.pigVariants, "cow_variant" to resolved.cowVariants, "chicken_variant" to resolved.chickenVariants, "frog_variant" to resolved.frogVariants)) {
            assertEquals((0..2).map { (variants.getOrNull(it) as RegistryItem).identifier.path }, listOf("cold", "temperate", "warm"), registry)
        }
        fun sounds(registry: String, entry: String) = resolved.data(registry, entry).map().values.flatMap { if (it is Map<*, *>) it.values else listOf(it) }
        for (registry in listOf("wolf_sound_variant", "pig_sound_variant", "cat_sound_variant", "cow_sound_variant", "chicken_sound_variant")) for (entry in CorePackTable.entries(registry).keys) {
            for (sound in sounds(registry, entry)) assertTrue(resolved.soundEvent.getId(ResourceLocation.of(sound.toString())) >= 0, "$registry $entry $sound")
        }
        for (entry in CorePackTable.entries("sulfur_cube_archetype").keys) for (sound in listOf("hit_sound", "push_sound")) {
            assertTrue(resolved.soundEvent.getId(ResourceLocation.of(resolved.data("sulfur_cube_archetype", entry).map()["sound_settings"].map()[sound].toString())) >= 0, "$entry $sound")
        }
    }
}
