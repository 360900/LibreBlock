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

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.stack.ItemDefaults
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.sound.SoundEvents
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.packets.s2c.common.TagsS2CP
import org.libreblock.protocol.packets.s2c.configuration.RegistriesS2CP
import org.libreblock.protocol.packets.s2c.play.sound.EntitySoundS2CP
import org.libreblock.protocol.packets.s2c.play.sound.PlayedSound
import org.libreblock.protocol.packets.s2c.play.sound.SoundEventS2CP
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.HashNode
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

/** Spec `data/sound-events`: the loaded 26.4 registry and sound event holders in packets and item components. */
@Test(groups = ["registries"])
class SoundEventLookupsTest {
    private val registries get() = CreativeTestUtil.vanilla
    private val table get() = BuiltinRegistries["sound_event"]

    private fun session() = SessionTestUtil.createSession().also { it.registries.parent = registries }

    private val session: PlaySession by lazy { session() }

    private fun buffer(session: PlaySession = this.session, write: OutByteBuffer.() -> Unit) = PlayInByteBuffer(OutByteBuffer().apply(write).toArray(), session)

    private fun bytes(hex: String) = PlayInByteBuffer(hex.split(" ").map { it.toInt(16).toByte() }.toByteArray(), session)

    private fun fails(block: () -> Unit) = assertThrows(Throwable::class.java) { block() }

    private fun sound(value: Int) = buffer { writeVarInt(value) }.readSound()

    fun `registry follows the table`() {
        val sounds = registries.soundEvent
        assertEquals(sounds.size, 2049)
        for ((id, entry) in table.entries.withIndex()) {
            assertEquals(sounds.getOrNull(id), entry, "$id")
            assertEquals(sounds.getId(entry), id)
        }
        assertFalse(sounds.contains(2049))
        assertFalse(sounds.contains(-1))
    }

    fun `references in sound packets`() {
        val vectors = mapOf(
            1 to "entity.allay.ambient_with_item", 209 to "entity.baby_cat.ambient", 227 to "entity.cat_royal.ambient", 590 to "item.goat_horn.sound.0", 655 to "entity.item.pickup",
            888 to "entity.pig.step", 894 to "entity.pig.ambient", 898 to "entity.pig_mini.ambient", 902 to "entity.pig_big.ambient", 1146 to "ui.button.click",
            1252 to "entity.wolf.step", 1260 to "entity.wolf.ambient", 1296 to "entity.wolf_cute.ambient", 1418 to "block.wood.break", 1422 to "block.wood.fall",
            2008 to "block.icicle.break", 2013 to "block.ice_crystal.break", 383 to "block.dried_ghast.place", 2039 to "block.dried_ghast.break", 2041 to "block.dried_ghast.fall",
            2049 to "block.cactus_flower.place",
        )
        for ((value, path) in vectors) assertEquals(sound(value), PlayedSound(minecraft(path)), "$value")
        assertEquals(bytes("FA 08").readSound(), PlayedSound(minecraft("ui.button.click")))
    }

    fun `inline events in sound packets`() {
        val ping = "00 15 6D 69 6E 65 63 72 61 66 74 3A 63 75 73 74 6F 6D 2E 70 69 6E 67"
        assertEquals(bytes("$ping 00").readSound(), PlayedSound(minecraft("custom.ping")))
        assertEquals(bytes("$ping 01 42 00 00 00").readSound(), PlayedSound(minecraft("custom.ping"), 32.0f))
        assertEquals(buffer { writeVarInt(0); writeString("minecraft:ui.button.click"); writeBoolean(false) }.readSound(), PlayedSound(minecraft("ui.button.click")))
    }

    fun `ids out of range fail in sound packets`() {
        fails { bytes("82 10").readSound() }
        fails { bytes("FF FF FF FF 0F").readSound() }
        fails { sound(Int.MIN_VALUE) }
        fails { SoundEventS2CP(buffer { writeVarInt(2050); writeVarInt(0); repeat(3) { writeInt(0) }; writeFloat(1.0f); writeFloat(1.0f); writeLong(0L) }) }
        fails { EntitySoundS2CP(buffer { writeVarInt(-1); writeVarInt(0); writeVarInt(1); writeFloat(1.0f); writeFloat(1.0f); writeLong(0L) }) }
    }

    fun `sound packet`() {
        val packet = SoundEventS2CP(buffer { writeVarInt(1146); writeVarInt(0); repeat(3) { writeInt(0) }; writeFloat(1.0f); writeFloat(1.0f); writeLong(7L) })
        assertEquals(packet.soundEvent, PlayedSound(minecraft("ui.button.click")))
        assertEquals(packet.seed, 7L)
    }

    fun `registry data never replaces the registry`() {
        val session = session()
        RegistriesS2CP(buffer(session) { writeString("minecraft:sound_event"); writeVarInt(1); writeString("minecraft:custom.ping"); writeBoolean(false) }).handle(session)
        val sounds = session.registries.soundEvent
        assertEquals(sounds.size, 2049)
        assertEquals(sounds[0], minecraft("entity.allay.ambient_with_item"))
        assertEquals(sounds.getId(minecraft("custom.ping")), -1)
        assertNull(session.registries.synced[minecraft("sound_event")])
        assertEquals(buffer(session) { writeVarInt(1) }.readSound(), PlayedSound(minecraft("entity.allay.ambient_with_item")))
    }

    fun `tag ids out of range are dropped`() {
        val tags = TagsS2CP(buffer {
            writeVarInt(1); writeString("minecraft:sound_event"); writeVarInt(1); writeString("minecraft:custom")
            writeVarInt(5); for (id in intArrayOf(-1, 2048, 2049, 0, 2048)) writeVarInt(id)
        }).tags
        assertEquals(tags.ids[minecraft("sound_event")]!![minecraft("custom")]!!.toList(), listOf(2048, 0, 2048))
    }

    fun `hashed data form keeps the holder kind`() {
        val type = minecraft("break_sound")
        fun form(data: Any) = ComponentDataForm.of(type, SoundEvents.of(data, registries.soundEvent), registries)

        assertEquals(form("minecraft:ui.button.click"), HashNode.StringNode("minecraft:ui.button.click"))
        assertEquals(ComponentDataForm.of(type, Codecs.IdOr<Any>(2048, null), registries), HashNode.StringNode("minecraft:block.cactus_flower.place"))
        for (inline in listOf(mapOf("sound_id" to "minecraft:custom.bell"), mapOf("sound_id" to "minecraft:custom.bell", "range" to 32.0f), mapOf("sound_id" to "minecraft:ui.button.click"))) {
            assertEquals(form(inline), HashNode.of(inline))
        }
        assertEquals(form(mapOf("sound_id" to "minecraft:custom.bell", "range" to "bad")), HashNode.of(mapOf("sound_id" to "minecraft:custom.bell")))
        assertEquals(form(mapOf("sound_id" to "minecraft:custom.bell", "range" to -0.0f)), HashNode.of(mapOf("sound_id" to "minecraft:custom.bell", "range" to 0.0f)))
    }

    fun `default break sound`() {
        assertEquals(ItemDefaults.common(registries)[minecraft("break_sound")], Codecs.IdOr<Any>(653, null))
        assertEquals(table[653], minecraft("entity.item.break"))
    }
}
