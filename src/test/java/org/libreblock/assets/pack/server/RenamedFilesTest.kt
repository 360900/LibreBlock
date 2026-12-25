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
package org.libreblock.assets.pack.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.util.json.Jackson
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path

/** Every new name must be one the client has: in its block and item registries, or among the textures of 26.4 that the default pack is matched to. */
class RenamedFilesTest {
    private val blocks = json("data/block_states")["blocks"].map { it[0].asText() }.toSet()
    private val items = json("data/item_defaults")["items"].map { it[0].asText() }.toSet()
    private val textures = Files.newInputStream(Path.of("util/pack/colors.json")).use { Jackson.MAPPER.readTree(it) }.fieldNames().asSequence().toSet()

    private fun json(name: String) = resource(name).use { Jackson.MAPPER.readTree(it) }
    private fun resource(name: String): InputStream = RenamedFiles::class.java.getResourceAsStream("/assets/libreblock/$name.json")!!

    /** The parts of a block that have models of their own. */
    private val part = Regex("(_(inner|outer|double|wall|down|pressed|inventory|on|off|corner|subtract|locked|side|side_alt|post|noside|noside_alt|head|short|ew|ns|\\d+tick|stage\\d+|slice\\d+|raised_(ne|sw)|(top|bottom)(_hinge)?|attached|snow))*(_open)?")
    private val shared = Regex("slab(_top)?|redstone_dust_(dot|up|side(_alt)?[01]?)|mushroom_block_inside")

    private fun isPart(name: String, id: String) = name.startsWith(id) && part.matches(name.substring(id.length))

    /** The id and what is left of it without its first words: `jungle_fence_gate`, `fence_gate`, `gate`. */
    private fun groups(id: String) = generateSequence(id) { it.substringAfter('_', "").ifEmpty { null } }

    private fun isBlockModel(name: String) = name in blocks || shared.matches(name) || blocks.any { isPart(name, it) } || (name.startsWith("template_") && name.removePrefix("template_").let { group -> blocks.any { id -> groups(id).any { isPart(group, it) } } })

    private fun isItemModel(name: String) = name in items || "item/$name" in textures || (name.startsWith("template_") && name.removePrefix("template_").let { group -> items.any { id -> group in groups(id) } })

    private fun exists(directory: String, name: String) = when (directory) {
        "blockstates" -> name in blocks
        "items" -> name in items
        "models/block" -> isBlockModel(name)
        "models/item" -> isItemModel(name)
        else -> "${directory.removePrefix("textures/")}/$name" in textures
    }

    @Test
    fun `every new name exists`() {
        val tables = listOf(340 to json("mapping/flattened_files")) + json("mapping/renamed_files").fields().asSequence().map { (release, table) -> BEFORE.getValue(release) to table }
        var count = 0
        for ((protocol, table) in tables) {
            val files = RenamedFiles.since(protocol)
            for ((directory, names) in table.fields()) for ((old, _) in names.fields()) {
                val from = if (protocol == 340 && directory.startsWith("textures/")) "${directory}s" else directory
                val new = files.current("$from/$old").removePrefix("$directory/")
                assertFalse(new == old, "$protocol $directory $old")
                assertTrue(exists(directory, new), "$protocol $directory $old -> $new")
                count++
            }
        }
        assertTrue(count > 900, "$count")
    }

    @Test
    fun `misspelled and forgotten names are found`() {
        for (name in listOf("acacia_fence_gate_open_wall", "light_weigted_pressure_plate", "grass")) assertFalse(exists("models/block", name), name)
        for (name in listOf("terraoctta", "mossy_stone_brick", "rose_red", "grass")) assertFalse(exists("models/item", name), name)
        assertFalse(exists("textures/block", "quartz_pillar"))
    }

    /** The gates between walls hang lower, for every wood. */
    @Test
    fun `gates between walls keep models of their own`() {
        val files = RenamedFiles.since(340)
        for (wood in listOf("oak", "spruce", "birch", "jungle", "acacia", "dark_oak")) for ((old, new) in mapOf("closed" to "", "open" to "_open")) {
            assertEquals("models/block/${wood}_fence_gate_wall$new.json", files.current("models/block/${wood}_wall_gate_$old.json"))
            assertEquals(listOf("models/block/${wood}_wall_gate_$old.json"), files.old("models/block/${wood}_fence_gate_wall$new.json").take(1))
        }
    }

    private companion object {
        /** The last release with the old names. */
        val BEFORE = mapOf("1.14" to "1.13.2", "1.16" to "1.15.2", "1.17" to "1.16.5", "1.20" to "1.19.4", "1.20.3" to "1.20.2", "1.20.5" to "1.20.4", "1.21.4" to "1.21.3", "1.21.9" to "1.21.8", "26.2" to "26.1", "26.3" to "26.2")
            .mapValues { ViaTranslation.protocol(it.value)!! }
    }
}
