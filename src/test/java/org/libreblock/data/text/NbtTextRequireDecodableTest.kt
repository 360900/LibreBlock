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
package org.libreblock.data.text

import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.enchantment.EnchantmentValues
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.jukebox.JukeboxSong
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.assertThrows
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals

/** Spec `data/nbt-text-components` on text read outside packet text fields: dialogs, synced registry entries and block entity names. */
class NbtTextRequireDecodableTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }
    }

    private val language = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf())
    private val fallsThrough = mapOf("selector" to "@p extra", "nbt" to "a.b", "storage" to "t:s")
    private val explicit = fallsThrough + ("type" to "selector")

    private fun name(tag: Any) = NbtComponents.of(tag, language, null, registryAccess = true).message
    private fun dialogTitle(tag: Any) = DialogCodec.decode(mapOf("type" to "minecraft:notice", "title" to tag), null, language, registryAccess = false).title.message
    private fun trim(tag: Any) = ChatComponent.ofTree(trimDescription(tag), language, null, false).message
    private fun trimDescription(tag: Any) = (SyncedSchemas.decode(minecraft("trim_material"), mapOf("palette_id" to "x", "description" to tag)) as Map<*, *>)["description"]

    @Test
    fun `the candidate that decodes is the one shown`() {
        for (read in listOf(::name, ::dialogTitle, ::trim)) {
            assertEquals("", read(fallsThrough))
            assertEquals("x", read(mapOf("text" to 1, "translate" to "x")))
            assertEquals("@p!", read(mapOf("selector" to "@p", "extra" to listOf("!"))))
        }
    }

    @Test
    fun `a failing earlier candidate or source falls through to a later one`() {
        for (read in listOf(::name, ::dialogTitle, ::trim)) {
            assertEquals("!", read(mapOf("selector" to "@p", "separator" to 1, "nbt" to "a.b", "storage" to "t:s", "extra" to listOf("!"))))
            assertEquals("!", read(mapOf("nbt" to "a.b", "entity" to 1, "storage" to "t:s", "extra" to listOf("!"))))
            assertEquals("!", read(mapOf("nbt" to "a.b", "storage" to "t:s", "interpret" to "bad", "plain" to 1.toByte(), "separator" to 1, "extra" to listOf("!"))))
        }
    }

    @Test
    fun `command syntax errors fail with an explicit discriminator or without a later candidate`() {
        for (read in listOf(::name, ::dialogTitle, ::trim)) {
            assertThrows<IllegalArgumentException> { read(explicit) }
            assertThrows<IllegalArgumentException> { read(mapOf("selector" to "@p extra")) }
            assertThrows<IllegalArgumentException> { read(mapOf("nbt" to "a.b", "storage" to "t:s", "interpret" to 1.toByte(), "plain" to 1.toByte())) }
        }
    }

    private fun nested(depth: Int, leaf: String): Map<String, Any> {
        val target: Any = if (depth == 0) leaf else nested(depth - 1, leaf)
        return mapOf("type" to "minecraft:notice", "title" to mapOf("text" to "t", "click_event" to mapOf("action" to "show_dialog", "dialog" to target)))
    }

    @Test
    fun `each nested inline dialog is decoded once`() {
        var lookups = 0
        val lookup = DialogCodec.DialogLookup { lookups++; true }
        DialogCodec.decode(nested(12, "minecraft:leaf"), null, language, lookup, registryAccess = true)
        assertEquals(1, lookups)

        val references = mutableListOf<Pair<String, String>>()
        NbtComponents.of(nested(12, "minecraft:leaf")["title"], language, null, reference = { registry, id -> references += registry to id })
        assertEquals(listOf("dialog" to "minecraft:leaf"), references)
    }

    @Test
    @Timeout(30, unit = TimeUnit.SECONDS)
    fun `deeply nested inline dialogs in a registry entry decode in linear time`() {
        val description = trimDescription(nested(40, "minecraft:leaf")["title"]!!) as Map<*, *>
        assertEquals("t", description["text"])
    }

    @Test
    fun `decoded descriptions with entity and player uuids decode again`() {
        val uuid = UUID(0x0000000100000002L, 0x0000000300000004L)
        val raw = mapOf(
            "text" to "song",
            "hover_event" to mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to intArrayOf(1, 2, 3, 4)),
            "extra" to listOf(mapOf("player" to mapOf("id" to intArrayOf(1, 2, 3, 4)))),
        )
        val song = SyncedSchemas.decode(minecraft("jukebox_song"), mapOf("sound_event" to "minecraft:music_disc.cat", "description" to raw, "length_in_seconds" to 1.0f, "comparator_output" to 1)) as Map<*, *>
        @Suppress("UNCHECKED_CAST")
        val description = JukeboxSong.deserialize(null, ResourceLocation.of("x:song"), song as Map<String, Any>).description
        assertEquals(uuid, (description.leaves().firstNotNullOf { (it as? TextComponent)?.hoverEvent } as EntityHoverEvent).uuid)
        assertEquals(uuid, ((description.leaves().filterIsInstance<ObjectComponent>().single()).sprite as ObjectComponent.PlayerSprite).id)

        val enchantment = EnchantmentValues.name(song["description"], 1, 1, false, language)
        assertEquals(uuid, (enchantment.leaves().firstNotNullOf { (it as? TextComponent)?.hoverEvent } as EntityHoverEvent).uuid)
    }

    private fun ChatComponent.leaves(): List<ChatComponent> = if (this is BaseComponent) flatMap { it.leaves() } else listOf(this)
}
