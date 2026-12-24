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

package org.libreblock.assets.pack

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import java.nio.file.Path

/** Which definitions leave the default pack once a selected pack replaces something they use. */
class DefinitionAssetsTest {
    @TempDir
    lateinit var folder: Path

    private val plain = mapOf(
        "blockstates/stone.json" to """{"variants":{"":[{"model":"block/stone"},{"model":"minecraft:block/stone_mirrored","y":180}]}}""",
        "blockstates/fence.json" to """{"multipart":[{"apply":{"model":"block/post"}}]}""",
        "blockstates/wide.json" to """{"variants":{"":{"model":"wide/top"}}}""",
        "models/wide/top.json" to """{"textures":{"all":"wide/top"}}""",
        "models/block/cube.json" to """{"textures":{"particle":"#all"}}""",
        "models/block/stone.json" to """{"parent":"block/cube","textures":{"all":"block/stone"}}""",
        "models/block/stone_mirrored.json" to """{"parent":"block/stone"}""",
        "models/block/post.json" to """{"parent":"minecraft:block/cube","textures":{"all":{"sprite":"block/planks"}}}""",
        "items/stone.json" to """{"model":{"type":"minecraft:condition","property":"minecraft:damaged","on_true":{"type":"minecraft:model","model":"block/stone"},"on_false":{"type":"minecraft:empty"}}}""",
        "items/shield.json" to """{"model":{"type":"minecraft:special","base":"block/post","model":{"type":"minecraft:shield"}}}""",
    )

    private fun <T> load(files: Collection<String>, own: Map<String, String> = emptyMap(), replacements: Map<String, String> = emptyMap(), filter: String? = null, test: (DefinitionAssets) -> T): T {
        fun directory(name: String, files: Map<String, String>) = TestPacks.directory(folder.resolve("${files.hashCode()}-$name"), files.mapKeys { "assets/minecraft/${it.key}" } + ("pack.mcmeta" to TestPacks.META))
        val base = DirectoryAssetsManager(directory("plain", plain + mapOf("textures/block/stone.png" to "x", "textures/block/stone.png.mcmeta" to "{}"))).apply { load() }
        val default = DirectoryAssetsManager(directory("default", own)).apply { load() }
        val top = directory("top", files.associateWith { replacements[it] ?: plain[it] ?: "x" })
        val packs = listOf(PackSources.vanilla { throw IllegalStateException() }, Pack("top", "top", PackSource.SERVER, true, PackPosition.TOP, false, null, PackMetadata("top", FormatRange(PackFormat.GAME, PackFormat.GAME), filter = filter?.let { ResourceFilter(listOf(Pair(Regex("minecraft"), Regex(it)))) })) { DirectoryPackResources(top) })
        val manager = PackStackAssetsManager(PriorityAssetsManager(default, base), if (files.isEmpty() && filter == null) packs.take(1) else packs, base)
        val session = SessionAssetsManager(AssetsManagerProperties(PackProperties(104))).apply { this.packs = manager; add(manager) }
        manager.load()
        return test(DefinitionAssets(session)).also { manager.unload() }
    }

    private fun replaced(vararg files: String, filter: String? = null): Set<String> = load(files.toList(), filter = filter) { definitions -> plain.keys.filterTo(HashSet()) { definitions.isReplaced(minecraft(it)) } }

    @Test
    fun `without a selected pack nothing changes`() {
        assertEquals(emptySet<String>(), replaced())
        load(emptyList()) { assertNull(it.plain) }
    }

    @Test
    fun `unrelated files change nothing`() = assertEquals(emptySet<String>(), replaced("textures/block/dirt.png", "font/default.json"))

    @Test
    fun `a pack without definitions and textures is not looked at`() {
        load(listOf("font/default.json", "lang/en_us.json", "sounds/a.ogg")) { assertNull(it.plain) }
        for (file in listOf("textures/block/dirt.png", "models/a.json", "items/a.json", "blockstates/a.json")) load(listOf(file)) { assertNotNull(it.plain, file) }
    }

    @Test
    fun `the metadata of a texture counts as the texture`() =
        assertEquals(replaced("textures/block/stone.png"), replaced("textures/block/stone.png.mcmeta"))

    @Test
    fun `a file the filter of a pack hides counts as replaced`() {
        for (path in listOf("textures/block/stone.png", "models/block/post.json", "blockstates/stone.json", "models/block/cube.json")) assertEquals(replaced(path), replaced(filter = "^$path$"), path)
        assertEquals(replaced("textures/block/stone.png"), replaced(filter = "stone.png.mcmeta"))
        assertEquals(plain.keys - "models/wide/top.json", replaced(filter = "block"))
    }

    @Test
    fun `a filter that hides no definition or texture changes nothing`() {
        load(emptyList(), filter = "^(font|lang)/") { assertNull(it.plain) }
        load(emptyList(), filter = "textures/item/") { assertNull(it.plain) }
    }

    @Test
    fun `models outside of the block folder count`() = assertEquals(setOf("blockstates/wide.json", "models/wide/top.json"), replaced("textures/wide/top.png"))

    @Test
    fun `invalid names and unreadable files in a pack do not stop the check`() {
        val replacements = mapOf("models/block/cube.json" to """{"parent":"Not Valid:block","textures":{"particle":"Not Valid:texture"}}""")
        load(replacements.keys, replacements = replacements) { assertFalse(it.isReplaced(minecraft("models/block/stone.json"))) }
        load(replacements.keys) { assertFalse(it.isReplaced(minecraft("blockstates/fence.json"))) }
        load(replacements.keys, replacements = replacements.mapValues { "{" }) { assertFalse(it.isReplaced(minecraft("items/stone.json"))) }
    }

    @Test
    fun `files are parsed once and shared where the default pack has none of its own`() {
        val stone = minecraft("models/block/stone.json")
        val cube = minecraft("models/block/cube.json")
        val state = minecraft("blockstates/stone.json")
        val own = """{"parent":"block/cube","textures":{"all":"block/own"}}"""
        load(listOf("textures/block/stone.png"), mapOf("models/block/stone.json" to own)) { definitions ->
            val plain = definitions.plain!!
            assertSame(plain, definitions[stone])
            assertSame(definitions.own, definitions[cube])
            assertEquals("block/stone", (plain.json(stone)!!["textures"] as Map<*, *>)["all"])
            assertEquals("block/own", (definitions.own.json(stone)!!["textures"] as Map<*, *>)["all"])
            assertSame(plain.json(stone), plain.json(stone))
            assertSame(plain.json(cube), definitions.own.json(cube))
            assertSame(plain.copies(state), definitions.own.copies(state))
            assertNull(plain.json(minecraft("models/block/none.json")))
        }
    }

    @Test
    fun `a replaced texture reaches every user, through parents too`() =
        assertEquals(setOf("blockstates/stone.json", "models/block/stone.json", "models/block/stone_mirrored.json", "items/stone.json"), replaced("textures/block/stone.png"))

    @Test
    fun `sprite objects, multipart states and special item bases count`() =
        assertEquals(setOf("blockstates/fence.json", "models/block/post.json", "items/shield.json"), replaced("textures/block/planks.png"))

    @Test
    fun `a replaced shared parent alone does not count`() = assertEquals(setOf("models/block/cube.json"), replaced("models/block/cube.json"))

    @Test
    fun `a replaced parent the default pack's model does without counts`() {
        val own = mapOf("models/block/post.json" to """{"textures":{"all":"block/planks"},"elements":[]}""")
        load(listOf("models/block/cube.json"), own) {
            assertTrue(it.isReplaced(minecraft("models/block/post.json")))
            assertTrue(it.isReplaced(minecraft("blockstates/fence.json")))
            assertFalse(it.isReplaced(minecraft("models/block/stone.json")))
        }
    }

    @Test
    fun `a replaced model or state counts`() {
        assertEquals(setOf("blockstates/fence.json", "models/block/post.json", "items/shield.json"), replaced("models/block/post.json"))
        assertEquals(setOf("blockstates/stone.json"), replaced("blockstates/stone.json"))
    }
}
