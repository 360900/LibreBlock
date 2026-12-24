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

package org.libreblock.data.builtin

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.sound.SoundEvents
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.gui.rendering.sound.FakeSoundBackend
import org.libreblock.gui.rendering.sound.SoundEngine
import org.libreblock.gui.rendering.sound.SoundManager
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue
import java.util.concurrent.atomic.AtomicBoolean

/** Table and test vectors of spec `data/sound-events`. */
class SoundEventsTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }

        private const val COUNT = 2049
        private val ACTIONS = listOf("break", "step", "place", "hit", "fall")
        private const val PING = "00 15 6D 69 6E 65 63 72 61 66 74 3A 63 75 73 74 6F 6D 2E 70 69 6E 67"
    }

    private val table get() = BuiltinRegistries["sound_event"]

    private fun paths(ids: IntRange) = ids.map { table[it]!!.path }

    private fun id(path: String) = table.id(minecraft(path))

    private fun bytes(hex: String): ByteArray = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    private fun varint(value: Int): ByteArray = OutByteBuffer().apply { writeVarInt(value) }.toArray()

    private fun read(bytes: ByteArray) = ItemComponentCodecs.SOUND.read(InByteBuffer(bytes))

    private fun read(value: Int) = read(varint(value))

    private fun write(sound: Codecs.IdOr<Map<String, Any?>>): ByteArray = OutByteBuffer().also { ItemComponentCodecs.SOUND.write(it, sound) }.toArray()

    private fun reference(id: Int) = Codecs.IdOr<Map<String, Any?>>(id, null)

    private fun inline(name: String, range: Float? = null) = Codecs.IdOr(-1, mapOf("sound_name" to name, "fixed_range" to range))

    /** Wire values of built-in entries: registry references to these paths. */
    private fun assertReferences(vararg expected: Pair<Int, String>) {
        for ((value, path) in expected) {
            assertEquals(reference(value - 1), read(value), "$value")
            assertEquals(path, table[value - 1]!!.path, "$value")
        }
    }

    private fun data(value: Any?) = SoundEvents.of(value, table.registry!!)

    @Test
    fun `table and counts`() {
        assertEquals(COUNT, table.size)
        assertEquals(COUNT, table.entries.toSet().size)
        assertNull(table.default)
        assertEquals(minecraft("sound_event"), table.name)
        for ((id, entry) in table.entries.withIndex()) {
            assertEquals(Namespaces.MINECRAFT, entry.namespace)
            assertTrue(Regex("[a-z0-9_]+(\\.[a-z0-9_]+)+").matches(entry.path), entry.path)
            assertEquals(id, table.id(entry))
            assertEquals(entry, table.registry!![id])
        }
        assertNull(table[COUNT])
        assertNull(table[-1])
    }

    @Test
    fun `reference wire values`() {
        assertEquals(reference(0), read(1))
        assertEquals(reference(COUNT - 1), read(COUNT))
        for (id in 0 until COUNT) assertEquals(reference(id), read(write(reference(id))))
    }

    @Test
    fun `cat, chicken and cow sound variants`() {
        val cat = listOf("ambient", "stray_ambient", "hiss", "hurt", "death", "eat", "beg_for_food", "purr", "purreow")
        for ((start, variant) in listOf(208 to "baby_cat", 217 to "cat", 226 to "cat_royal")) assertEquals(cat.map { "entity.$variant.$it" }, paths(start until start + 9))
        val bird = listOf("ambient", "hurt", "death", "step")
        for ((start, variant) in listOf(250 to "baby_chicken", 254 to "chicken", 258 to "chicken_picky")) assertEquals(bird.map { "entity.$variant.$it" }, paths(start until start + 4))
        for ((start, variant) in listOf(315 to "cow", 319 to "cow_moody")) assertEquals(bird.map { "entity.$variant.$it" }, paths(start until start + 4))
    }

    @Test
    fun `goat horns`() = assertEquals((0..7).map { "item.goat_horn.sound.$it" }, paths(589..596))

    @Test
    fun `pig sound variants`() {
        assertEquals(listOf("entity.pig.saddle", "entity.pig.step"), paths(886..887))
        assertEquals(listOf("ambient", "hurt", "death", "step", "eat").map { "entity.baby_pig.$it" }, paths(888..892))
        for ((start, variant) in listOf(893 to "pig", 897 to "pig_mini", 901 to "pig_big")) {
            assertEquals(listOf("ambient", "hurt", "death", "eat").map { "entity.$variant.$it" }, paths(start until start + 4))
        }
        for (variant in listOf("pig_mini", "pig_big")) assertEquals(-1, id("entity.$variant.step"))
    }

    @Test
    fun `wolf sound variants`() {
        val actions = listOf("ambient", "death", "growl", "hurt", "pant", "whine")
        assertEquals("entity.wolf.step", table[1251]!!.path)
        assertEquals((actions + "step").map { "entity.baby_wolf.$it" }, paths(1252..1258))
        val variants = listOf("wolf", "wolf_puglin", "wolf_sad", "wolf_angry", "wolf_grumpy", "wolf_big", "wolf_cute")
        for ((index, variant) in variants.withIndex()) {
            assertEquals(actions.map { "entity.$variant.$it" }, paths(1259 + index * 6 until 1265 + index * 6))
            if (variant != "wolf") assertEquals(-1, id("entity.$variant.step"))
        }
        assertEquals("entity.wolf_cute.whine", table[1300]!!.path)
    }

    @Test
    fun `block sound collections`() {
        val full = paths(1417..2021).chunked(5)
        val sets = full.map { it.first().removePrefix("block.").removeSuffix(".break") }
        assertEquals(121, sets.toSet().size)
        for ((set, entries) in sets.zip(full)) assertEquals(ACTIONS.map { "block.$set.$it" }, entries)
        assertEquals(listOf("wood", "gravel", "grass", "stone"), sets.take(4))
        assertEquals("chiseled_soulshale", sets.last())

        val masked = linkedMapOf(
            "lily_pad" to "place", "bamboo_sapling" to "break place hit", "sweet_berry_bush" to "break place", "small_amethyst_bud" to "break place",
            "medium_amethyst_bud" to "break place", "large_amethyst_bud" to "break place", "resin" to "break step place fall", "dried_ghast" to "break step fall",
            "shelf_mushroom" to "break step place fall", "red_shrub" to "break place", "cactus_flower" to "break place",
        )
        assertEquals(11, masked.size)
        assertEquals(masked.flatMap { (set, actions) -> actions.split(" ").map { "block.$set.$it" } }, paths(2022..2048))
        for (actions in masked.values) assertEquals(actions.split(" ").sortedBy(ACTIONS::indexOf), actions.split(" "))

        val collections = paths(1417..2048)
        for (derived in listOf("glow_lichen", "crop", "hard_crop", "nether_wart", "decorated_pot_cracked", "fire")) assertTrue(collections.none { it.startsWith("block.$derived.") }, derived)
        for (unregistered in listOf("glow_lichen", "hard_crop", "decorated_pot_cracked")) assertTrue(table.entries.none { it.path.startsWith("block.$unregistered.") }, unregistered)
    }

    @Test
    fun `irregular spellings`() {
        val spellings = mapOf(
            305 to "entity.copper_golem.no_item_get", 306 to "entity.copper_golem.no_item_no_get", 309 to "entity.copper_golem_become_statue", 356 to "block.deadbush.idle",
            136 to "block.blastfurnace.fire_crackle", 458 to "item.firecharge.use", 474 to "item.flintandsteel.use", 1357 to "item.nautilus_saddle_underwater_equip",
            1358 to "item.nautilus_saddle_equip",
        )
        for ((id, path) in spellings) assertEquals(path, table[id]!!.path)
    }

    @Test
    fun `split block sound ids`() {
        assertEquals(382, id("block.dried_ghast.place"))
        assertEquals(listOf("block.dried_ghast.break", "block.dried_ghast.step", "block.dried_ghast.fall"), paths(2038..2040))
        assertEquals(-1, id("block.dried_ghast.hit"))
        assertEquals(887, id("entity.pig.step"))
        assertEquals(1251, id("entity.wolf.step"))
    }

    @Test
    fun `icicle precedes ice crystal`() {
        assertEquals(ACTIONS.map { "block.icicle.$it" }, paths(2007..2011))
        assertEquals(ACTIONS.map { "block.ice_crystal.$it" }, paths(2012..2016))
        assertEquals(listOf("block.ice_crystal.ambient", "block.icicle.land"), paths(1409..1410))
    }

    @Test
    fun `references encode as the id plus one`() {
        assertEquals("entity.allay.ambient_with_item", table[0]!!.path)
        assertContentEquals(bytes("01"), write(reference(0)))
        assertEquals("block.cactus_flower.place", table[2048]!!.path)
        assertContentEquals(bytes("81 10"), write(reference(2048)))
    }

    @Test
    fun `references decode`() {
        assertEquals(reference(208), read(bytes("D1 01")))
        assertEquals(reference(226), read(bytes("E3 01")))
        assertEquals(reference(589), read(bytes("CE 04")))
        assertEquals(reference(654), read(bytes("8F 05")))
        assertEquals(reference(1145), read(bytes("FA 08")))
        assertReferences(
            209 to "entity.baby_cat.ambient", 227 to "entity.cat_royal.ambient", 590 to "item.goat_horn.sound.0", 655 to "entity.item.pickup",
            888 to "entity.pig.step", 894 to "entity.pig.ambient", 898 to "entity.pig_mini.ambient", 902 to "entity.pig_big.ambient",
            1146 to "ui.button.click",
            1252 to "entity.wolf.step", 1260 to "entity.wolf.ambient", 1296 to "entity.wolf_cute.ambient",
            1418 to "block.wood.break", 1419 to "block.wood.step", 1420 to "block.wood.place", 1421 to "block.wood.hit", 1422 to "block.wood.fall",
            2008 to "block.icicle.break", 2013 to "block.ice_crystal.break",
            383 to "block.dried_ghast.place", 2039 to "block.dried_ghast.break", 2040 to "block.dried_ghast.step", 2041 to "block.dried_ghast.fall",
        )
    }

    @Test
    fun `inline sound events`() {
        val plain = bytes("$PING 00")
        assertEquals(inline("minecraft:custom.ping"), read(plain))
        assertContentEquals(plain, write(read(plain)))

        val ranged = bytes("$PING 01 42 00 00 00")
        assertEquals(inline("minecraft:custom.ping", 32.0f), read(ranged))
        assertContentEquals(ranged, write(read(ranged)))

        val short = OutByteBuffer().apply { writeVarInt(0); writeString("custom.ping"); writeBoolean(false) }.toArray()
        assertEquals(inline("minecraft:custom.ping"), read(short))
    }

    @Test
    fun `inline ranges are not validated`() {
        for (range in listOf(-1.0f, 0.0f, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN)) {
            val sound = read(OutByteBuffer().apply { writeVarInt(0); writeString("minecraft:custom.ping"); writeBoolean(true); writeFloat(range) }.toArray())
            assertEquals(range, sound.value!!["fixed_range"])
        }
    }

    @Test
    fun `a truncated inline range fails`() {
        assertFails { read(bytes("$PING 01 42 00")) }
    }

    @Test
    fun `item data rejects unknown sound events`() {
        fun patch(type: String, value: Any) = ComponentDataFormReader.patch(mapOf(type to value), null).added[ResourceLocation.of(type)]
        assertEquals(reference(1145), patch("minecraft:break_sound", "minecraft:ui.button.click"))
        assertFails { patch("minecraft:break_sound", "minecraft:nonexistent") }
        assertFails { patch("minecraft:equippable", mapOf("slot" to "head", "equip_sound" to "minecraft:nonexistent")) }
        fun instrument(sound: Any) = mapOf("sound_event" to sound, "use_duration" to 1.0f, "range" to 16.0f, "description" to "horn")
        assertFails { patch("minecraft:instrument", instrument("minecraft:nonexistent")) }
        val bad = patch("minecraft:instrument", instrument(mapOf("sound_id" to "minecraft:custom.bell", "range" to "bad"))) as Codecs.IdOr<*>
        assertEquals(inline("minecraft:custom.bell"), (bad.value as Map<*, *>)["sound_event"])
        val zero = patch("minecraft:instrument", instrument(mapOf("sound_id" to "minecraft:custom.bell", "range" to -0.0f))) as Codecs.IdOr<*>
        assertEquals(0.0f.toBits(), ((((zero.value as Map<*, *>)["sound_event"] as Codecs.IdOr<*>).value as Map<*, *>)["fixed_range"] as Float).toBits())
    }

    @Test
    fun `an inline event named like an entry stays inline`() {
        val bytes = OutByteBuffer().apply { writeVarInt(0); writeString("minecraft:ui.button.click"); writeBoolean(false) }.toArray()
        assertEquals(inline("minecraft:ui.button.click"), read(bytes))
        assertContentEquals(bytes, write(read(bytes)))
    }

    @Test
    fun `ids out of range fail`() {
        assertFails { read(bytes("82 10")) }
        assertFails { read(bytes("FF FF FF FF 0F")) }
        assertFails { read(COUNT + 1) }
        assertFails { read(Int.MAX_VALUE) }
        assertFails { read(Int.MIN_VALUE) }
    }

    @Test
    fun `data form of a reference`() {
        assertEquals(reference(1145), data("minecraft:ui.button.click"))
        assertEquals(reference(1145), data("ui.button.click"))
        assertFails { data("minecraft:nonexistent") }
        assertFails { data("custom:ui.button.click") }
        assertFails { data(1145) }
        assertFails { data(null) }
    }

    @Test
    fun `data form of an inline event`() {
        assertEquals(inline("minecraft:custom.bell"), data(mapOf("sound_id" to "minecraft:custom.bell", "range" to "bad")))
        assertEquals(inline("minecraft:custom.bell"), data(mapOf("sound_id" to "custom.bell")))
        assertEquals(inline("minecraft:ui.button.click"), data(mapOf("sound_id" to "minecraft:ui.button.click")))

        val zero = data(mapOf("sound_id" to "minecraft:custom.bell", "range" to -0.0f)).value!!["fixed_range"] as Float
        assertEquals(0, zero.toRawBits())
        assertEquals(inline("minecraft:custom.bell", 32.0f), data(mapOf("sound_id" to "minecraft:custom.bell", "range" to 32)))
        assertEquals(inline("minecraft:custom.bell", 0.5f), data(mapOf("sound_id" to "minecraft:custom.bell", "range" to 0.5)))
        assertEquals(inline("minecraft:custom.bell", Float.NEGATIVE_INFINITY), data(mapOf("sound_id" to "minecraft:custom.bell", "range" to Float.NEGATIVE_INFINITY)))

        assertFails { data(mapOf("range" to 16.0f)) }
        assertFails { data(mapOf("sound_id" to 5)) }
    }

    @Test
    fun `an engine reload writes one line with the number of events without a definition and marks them warned until the next reload`() {
        val definitions = SoundManager().apply { add("minecraft", mapOf("ui.button.click" to mapOf("sounds" to listOf("click")))) { true } }
        val warnings = mutableListOf<String>()
        val details = mutableListOf<String>()
        val engine = SoundEngine(definitions, FakeSoundBackend(), { 1.0f }, events = { table.entries }, warn = { warnings += it }, detail = { details += it })
        val expected = listOf("Missing sounds for ${COUNT - 1} events")

        engine.reload()
        assertEquals(expected, warnings)
        assertEquals(listOf("Events without a sound: ${table.entries.filter { it.path != "ui.button.click" }.joinToString()}"), details)
        assertEquals(SoundEngine.StartResult.NOT_STARTED, engine.play(SoundInstance.ui(minecraft("entity.pig.step"))))
        assertEquals(SoundEngine.StartResult.STARTED, engine.play(SoundInstance.ui(SoundInstance.CLICK)))
        assertEquals(expected, warnings)
        repeat(2) { engine.play(SoundInstance.ui(minecraft("custom.ping"))) }
        assertEquals(expected + "Unable to play sound minecraft:custom.ping", warnings)

        warnings.clear()
        engine.restart()
        assertEquals(expected, warnings)
        repeat(2) { engine.play(SoundInstance.ui(minecraft("custom.ping"))) }
        assertEquals(SoundEngine.StartResult.NOT_STARTED, engine.play(SoundInstance.ui(minecraft("entity.pig.step"))))
        assertEquals(expected + "Unable to play sound minecraft:custom.ping", warnings)
    }

    @Test
    fun `an event listed twice counts once per reload`() {
        val warnings = mutableListOf<String>()
        val details = mutableListOf<String>()
        val pig = minecraft("entity.pig.step")
        val engine = SoundEngine(SoundManager(), FakeSoundBackend(), { 1.0f }, events = { listOf(pig, SoundInstance.CLICK, pig) }, warn = { warnings += it }, detail = { details += it })
        engine.reload()
        assertEquals(listOf("Missing sounds for 2 events"), warnings)
        assertEquals(listOf("Events without a sound: $pig, ${SoundInstance.CLICK}"), details)
        engine.reload()
        assertEquals(List(2) { "Missing sounds for 2 events" }, warnings)
    }

    @Test
    fun `events the default sounds lack are noted once per start without a warning`() {
        val warnings = mutableListOf<String>()
        val details = mutableListOf<String>()
        val pig = minecraft("entity.pig.step")
        var known = setOf(pig, SoundInstance.CLICK)
        val noted = AtomicBoolean()
        fun engine() = SoundEngine(SoundManager(), FakeSoundBackend(), { 1.0f }, events = { listOf(pig, SoundInstance.CLICK) }, known = { it in known }, noted = noted, warn = { warnings += it }, detail = { details += it })
        val engine = engine()
        engine.reload()
        engine.reload()
        engine().reload()
        assertEquals(emptyList<String>(), warnings)
        assertEquals(listOf("The default sounds have none for 2 events: $pig, ${SoundInstance.CLICK}"), details)
        assertEquals(SoundEngine.StartResult.NOT_STARTED, engine.play(SoundInstance.ui(pig)))
        assertEquals(emptyList<String>(), warnings)

        known = setOf(pig)
        engine.reload()
        assertEquals(listOf("Missing sounds for 1 events"), warnings)
        assertEquals("Events without a sound: ${SoundInstance.CLICK}", details.last())
    }

    @Test
    fun `a reload without any definition counts every missing event and later reloads what is still missing`() {
        val definitions = SoundManager()
        val warnings = mutableListOf<String>()
        val details = mutableListOf<String>()
        val engine = SoundEngine(definitions, FakeSoundBackend(), { 1.0f }, events = { table.entries }, warn = { warnings += it }, detail = { details += it })
        val expected = listOf("Missing sounds for $COUNT events")

        engine.reload()
        assertEquals(expected, warnings)
        assertEquals(SoundEngine.StartResult.NOT_STARTED, engine.play(SoundInstance.ui(SoundInstance.CLICK)))
        assertEquals(expected, warnings)

        warnings.clear()
        engine.restart { definitions.add("minecraft", table.entries.filter { it.path != "entity.pig.step" }.associate { it.path to mapOf("sounds" to listOf("a")) }) { true } }
        assertEquals(listOf("Missing sounds for 1 events"), warnings)
        assertEquals("Events without a sound: minecraft:entity.pig.step", details.last())
    }

    @Test
    fun `shared sound identifiers reject house ids and normalize inline ranges`() {
        assertEquals("minecraft:ui.button.click", SoundEvents.identifier("ui.button.click"))
        assertFails { SoundEvents.identifier(5) }
        assertFails { SoundEvents.identifier("minecraft:Bad Name") }
        assertFails { SoundEvents.identifier("") }
        val zero = SoundEvents.range(-0.0f)!!
        assertEquals(0, zero.toRawBits())
        assertNull(SoundEvents.range("bad"))
        assertNull(SoundEvents.range(null))
        assertFails { SoundEvents.of(5, table.registry!!) }
        assertFails { SoundEvents.of(mapOf("sound_id" to 5), table.registry!!) }
        assertFails { SoundEvents.of(mapOf("range" to 1.0f), table.registry!!) }
        assertFails { SoundEvents.of("minecraft:nonexistent", table.registry!!) }
        assertEquals(-1, SoundEvents.of(mapOf("sound_id" to "minecraft:nonexistent"), table.registry!!).id)
    }
}
