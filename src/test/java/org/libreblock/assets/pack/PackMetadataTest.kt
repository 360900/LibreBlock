/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path

class PackMetadataTest {
    private val open = PackFormat.OPEN

    private fun read(pack: String, extra: String = "") = PackMetadata.read("""{"pack": {"description": "d"${if (pack.isEmpty()) "" else ", $pack"}}$extra}""".toByteArray())

    private fun assertRange(pack: String, min: PackFormat, max: PackFormat, compatibility: PackCompatibility) {
        val metadata = read(pack)
        assertNotNull(metadata, pack)
        metadata!!
        assertEquals(FormatRange(min, max), metadata.range, pack)
        assertEquals(compatibility, metadata.compatibility, pack)
    }

    private fun assertUnknown(pack: String) {
        val metadata = read(pack)
        assertNotNull(metadata, pack)
        assertEquals(FormatRange.UNKNOWN, metadata!!.range, pack)
        assertEquals(PackCompatibility.UNKNOWN, metadata.compatibility, pack)
        assertEquals("d", metadata.description)
    }

    @Test
    fun `the default pack is taken as a user pack of the game version`() {
        val warnings = ArrayList<String>()
        val metadata = PackMetadata.read(Files.readAllBytes(Path.of("pack/pack.mcmeta")), warn = { warnings += it })!!
        assertEquals(emptyList<String>(), warnings)
        assertEquals(FormatRange(PackFormat(PackFormat.GAME.major, 0), PackFormat(PackFormat.GAME.major, open)), metadata.range)
        assertEquals(PackCompatibility.COMPATIBLE, metadata.compatibility)
        assertEquals("LibreBlock default pack", metadata.description)
    }

    @Test
    fun `pack_format above 64 alone is an error`() = assertUnknown(""""pack_format": 104""")

    @Test
    fun `invalid pack fallback range is open major with minor zero`() {
        val metadata = read(""""pack_format": 104""")!!
        assertEquals(FormatRange(PackFormat(open, 0), PackFormat(open, 0)), metadata.range)
        assertEquals("2147483647.0 to 2147483647.0", metadata.range.toString())
        assertEquals(PackCompatibility.UNKNOWN, metadata.compatibility)
        assertTrue(PackFormat(open, 0) in metadata.range)
    }

    @Test
    fun `min and max format`() {
        assertRange(""""min_format": 104, "max_format": 104""", PackFormat(104, 0), PackFormat(104, open), PackCompatibility.COMPATIBLE)
        assertRange(""""min_format": [104, 1], "max_format": 105""", PackFormat(104, 1), PackFormat(105, open), PackCompatibility.TOO_NEW)
        assertRange(""""min_format": 100, "max_format": [103, 9]""", PackFormat(100, 0), PackFormat(103, 9), PackCompatibility.TOO_OLD)
        assertRange(""""min_format": [104, 0, 7], "max_format": 104""", PackFormat(104, 0), PackFormat(104, open), PackCompatibility.COMPATIBLE)
    }

    @Test
    fun `legacy formats`() {
        assertRange(""""pack_format": 46""", PackFormat(46, 0), PackFormat(46, 0), PackCompatibility.TOO_OLD)
        assertRange(""""pack_format": -5""", PackFormat(-5, 0), PackFormat(-5, 0), PackCompatibility.TOO_OLD)
        assertRange(""""pack_format": 46, "supported_formats": [46, 64]""", PackFormat(46, 0), PackFormat(64, 0), PackCompatibility.TOO_OLD)
        assertUnknown(""""pack_format": 46, "supported_formats": {"min_inclusive": 46, "max_inclusive": 104}""")
    }

    @Test
    fun `multi version packs`() {
        assertRange(""""min_format": 46, "max_format": 104, "supported_formats": [46, 64], "pack_format": 46""", PackFormat(46, 0), PackFormat(104, open), PackCompatibility.COMPATIBLE)
        assertUnknown(""""min_format": 46, "max_format": 104, "supported_formats": [46, 64]""")
        assertUnknown(""""min_format": 12, "max_format": 104, "supported_formats": [12, 64], "pack_format": 12""")
        assertUnknown(""""min_format": 65, "max_format": 104, "supported_formats": [65, 104]""")
        assertRange(""""min_format": 65, "max_format": 104, "pack_format": 70""", PackFormat(65, 0), PackFormat(104, open), PackCompatibility.COMPATIBLE)
        assertUnknown(""""min_format": 65, "max_format": 104, "pack_format": 200""")
        assertUnknown(""""min_format": 64, "max_format": 104""")
    }

    @Test
    fun `invalid formats`() {
        assertUnknown(""""min_format": 104""")
        assertUnknown(""""min_format": 105, "max_format": 104""")
        assertUnknown(""""min_format": [], "max_format": 104""")
        assertUnknown(""""min_format": -1, "max_format": 104""")
    }

    @Test
    fun `missing description drops the pack`() {
        assertNull(PackMetadata.read("""{"pack": {"min_format": 104, "max_format": 104}}""".toByteArray()))
        assertNull(PackMetadata.read("""{"other": {}}""".toByteArray()))
        assertNull(PackMetadata.read("""[1]""".toByteArray()))
        assertNull(PackMetadata.read("""{"pack": """.toByteArray()))
        assertNull(PackMetadata.read(null))
    }

    @Test
    fun `a description that is no text component drops the pack`() {
        fun description(json: String) = PackMetadata.read("""{"pack": {"description": $json, "min_format": 104, "max_format": 104}}""".toByteArray())
        assertNull(description("""{"color": "red"}"""))
        assertNull(description("[]"))
        assertNull(description("""[["A"], []]"""))
        assertNull(description("""{"text": "A", "color": "nope"}"""))
        assertNull(description("42"))
        assertEquals("[\"Amber\"]", description(""""[\"Amber\"]"""")!!.description)
        assertEquals(listOf(listOf("Deep", "er"), " Moss"), description("""[["Deep", "er"], " Moss"]""")!!.description)
        assertEquals(mapOf("translate" to "pack.source.builtin"), description("""{"translate": "pack.source.builtin"}""")!!.description)
    }

    @Test
    fun `trailing content is ignored`() {
        assertNotNull(PackMetadata.read("""{"pack": {"description": "d", "min_format": 104, "max_format": 104}} garbage""".toByteArray()))
    }

    @Test
    fun `unescaped control characters and invalid utf8 are rejected`() {
        assertNull(PackMetadata.read(("""{"pack": {"description": "a""" + "\u0001" + """b", "min_format": 104, "max_format": 104}}""").toByteArray()))
        assertNull(PackMetadata.read(byteArrayOf(0x7B, 0x22, 0xC3.toByte(), 0x28, 0x22, 0x3A, 0x31, 0x7D)))
        assertNull(PackMetadata.read("""{"pack":{"description":"d","min_format":104,"max_format":104}}""".toByteArray(Charsets.UTF_16)))
        assertNull(PackMetadata.read(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + """{"pack":{"description":"d","min_format":104,"max_format":104}}""".toByteArray()))
    }

    @Test
    fun `format numbers keep the low 32 bits of their whole part`() {
        val exact = PackFormat(104, 0)
        assertRange(""""pack_format": 1.5""", PackFormat(1, 0), PackFormat(1, 0), PackCompatibility.TOO_OLD)
        assertRange(""""pack_format": 4294967296""", PackFormat(0, 0), PackFormat(0, 0), PackCompatibility.TOO_OLD)
        assertRange(""""pack_format": 46, "supported_formats": [46.5, 64]""", PackFormat(46, 0), PackFormat(64, 0), PackCompatibility.TOO_OLD)
        for (value in listOf("104.0", "104.5", "104.9", "1.04e2", "104e0", "4294967400", "4294967400.5", "18446744073709551720", "18446744073709551720.0", "-4294967192")) {
            assertRange(""""min_format": $value, "max_format": $value""", exact, PackFormat(104, open), PackCompatibility.COMPATIBLE)
        }
        for (value in listOf("-0", "-0.5", "0.5", "1e64", "1e9999", "1e-9999")) assertRange(""""min_format": [104, $value], "max_format": 104""", exact, PackFormat(104, open), PackCompatibility.COMPATIBLE)
        assertRange(""""min_format": [104, 1.5], "max_format": 104""", PackFormat(104, 1), PackFormat(104, open), PackCompatibility.TOO_NEW)
        assertRange(""""min_format": [104, 1e30], "max_format": 104""", PackFormat(104, 1073741824), PackFormat(104, open), PackCompatibility.TOO_NEW)
        assertUnknown(""""min_format": 104, "max_format": 4294967296""")
        assertEquals(FormatRange.ofMajors(18, 64), overlays("""{"directory": "x", "formats": [18.5, 64.9]}""")!!.overlays.single().range)
    }

    @Test
    fun `strings, booleans and huge exponents are no format numbers`() {
        for (value in listOf("\"104\"", "true", "1e10000", "1e-10000", "{}")) {
            assertUnknown(""""min_format": $value, "max_format": $value""")
            assertUnknown(""""min_format": [104, $value], "max_format": 104""")
            assertNull(overlays("""{"directory": "x", "min_format": $value, "max_format": 104}"""))
        }
    }

    @Test
    fun `pack_format alone stays unknown in every form of the game version`() {
        for (value in listOf("104", "104.0", "104.5", "1.04e2", "\"104\"")) assertUnknown(""""pack_format": $value""")
        val data = PackMetadata.read("""{"pack": {"description": "d", "pack_format": 129.0}}""".toByteArray(), type = PackType.DATA)
        assertEquals(PackCompatibility.UNKNOWN, data!!.compatibility)
    }

    @Test
    fun `negative format numbers`() {
        assertRange(""""pack_format": 15, "supported_formats": [-3, 64]""", PackFormat(-3, 0), PackFormat(64, 0), PackCompatibility.TOO_OLD)
        assertUnknown(""""pack_format": -3, "supported_formats": [-3, 64]""")
        assertUnknown(""""min_format": [104, 0, -1], "max_format": 104""")
        assertUnknown(""""min_format": 104, "max_format": [104, 0, -1]""")
        assertNull(overlays("""{"directory": "x", "min_format": -1, "max_format": 104}"""))
        assertNotNull(overlays("""{"directory": "x", "formats": [-3, 64]}"""))
    }

    @Test
    fun `a number that is not valid json drops the pack`() {
        for (value in listOf("0104", "+104", ".5", "0x68", "NaN")) {
            assertNull(read(""""pack_format": $value"""), value)
            assertNull(read(""""min_format": 104, "max_format": 104""", """, "other": $value"""), value)
        }
    }

    @Test
    fun `the largest major is unknown without an error`() {
        val warnings = ArrayList<String>()
        val metadata = PackMetadata.read("""{"pack": {"description": "d", "min_format": 2147483647, "max_format": 2147483647}}""".toByteArray(), warn = { warnings += it })!!
        assertEquals(emptyList<String>(), warnings)
        assertEquals(PackCompatibility.UNKNOWN, metadata.compatibility)
    }

    @Test
    fun `fractions in a description stay doubles`() {
        val description = mapOf("text" to "A", "shadow_color" to listOf(0.5, 0.25, 0.0, 1.0))
        assertEquals(description, PackMetadata.read("""{"pack": {"description": {"text": "A", "shadow_color": [0.5, 0.25, 0.0, 1.0]}, "min_format": 104, "max_format": 104}}""".toByteArray())!!.description)
    }

    @Test
    fun `explicit null format keys count as absent`() {
        assertUnknown(""""pack_format": null""")
        assertRange(""""min_format": 104, "max_format": 104, "pack_format": null, "supported_formats": null""", PackFormat(104, 0), PackFormat(104, open), PackCompatibility.COMPATIBLE)
        assertRange(""""pack_format": 46, "min_format": null, "max_format": null""", PackFormat(46, 0), PackFormat(46, 0), PackCompatibility.TOO_OLD)
        assertUnknown(""""min_format": null, "max_format": 104""")
        assertUnknown(""""min_format": [104, null], "max_format": 104""")
        assertNotNull(overlays("""{"directory": "x", "min_format": 104, "max_format": 104, "formats": null}"""))
        assertEquals(emptyList<OverlayEntry>(), overlays("""{"directory": "x", "min_format": null, "max_format": null}""")!!.overlays)
        assertNull(overlays("""{"directory": "x", "min_format": null, "max_format": 104}"""))
        assertNull(overlays("""{"directory": "x", "formats": [18, null]}"""))
    }

    @Test
    fun `explicit null features and overlays drop the pack`() {
        assertNull(read(""""min_format": 104, "max_format": 104""", """, "features": null"""))
        assertNull(read(""""min_format": 104, "max_format": 104""", """, "overlays": null"""))
    }

    private fun overlays(entries: String) = read(""""min_format": 104, "max_format": 104""", """, "overlays": {"entries": [$entries]}""")

    @Test
    fun `overlay without formats while old formats exist`() {
        assertNull(overlays("""{"directory": "old", "formats": [18, 64]}, {"directory": "new", "min_format": 104, "max_format": 104}"""))
    }

    @Test
    fun `overlay ranges and active overlays`() {
        val metadata = overlays("""{"directory": "old", "formats": [18, 64]}, {"directory": "new", "min_format": 104, "max_format": 104, "formats": [104, 104]}""")!!
        assertEquals(listOf(OverlayEntry("old", FormatRange.ofMajors(18, 64)), OverlayEntry("new", FormatRange(PackFormat(104, 0), PackFormat(104, open)))), metadata.overlays)
        assertEquals(listOf("new"), metadata.activeOverlays())
    }

    @Test
    fun `overlay formats above 64`() = assertNull(overlays("""{"directory": "x", "formats": [18, 70]}"""))

    @Test
    fun `overlay without any range is skipped`() {
        val metadata = overlays("""{"directory": "only"}, {"directory": "second", "formats": [18, 64]}""")!!
        assertEquals(listOf("second"), metadata.overlays.map { it.directory })
    }

    @Test
    fun `invalid overlay directory`() = assertNull(overlays("""{"directory": "my overlay", "min_format": 104, "max_format": 104}"""))

    @Test
    fun `features`() {
        assertEquals(setOf("minecraft:vanilla", "minecraft:trade_rebalance"), read(""""min_format": 104, "max_format": 104""", """, "features": {"enabled": ["vanilla", "minecraft:trade_rebalance"]}""")!!.features)
        assertNull(read(""""min_format": 104, "max_format": 104""", """, "features": {"enabled": ["minecraft:unknown"]}"""))
    }

    @Test
    fun `filter halves combine across entries`() {
        val filter = read(""""min_format": 104, "max_format": 104""", """, "filter": {"block": [{"namespace": "foo"}, {"path": "zzz"}]}""")!!.filter!!
        assertTrue(filter.coversNamespace("minecraft"))
        assertTrue(filter.coversPath("textures/a.png"))
        val search = PackMetadata.readFilter(mapOf("block" to listOf(mapOf("path" to "block"))))
        assertTrue(search.coversPath("blockstates/stone.json"))
        assertTrue(search.coversNamespace("anything"))
        assertFalse(PackMetadata.readFilter(mapOf("block" to listOf(mapOf("namespace" to "^other$")))).coversNamespace("minecraft"))
    }

    @Test
    fun `invalid filter keeps the pack`() {
        val metadata = read(""""min_format": 104, "max_format": 104""", """, "filter": {"block": [{"path": "("}]}""")
        assertNotNull(metadata)
        assertNull(metadata!!.filter)
    }

    @Test
    fun `language section`() {
        val metadata = read(""""min_format": 104, "max_format": 104""", """, "language": {"ab_cd": {"region": "R", "name": "N", "bidirectional": true}, "en_us": {"region": "US", "name": "English"}}""")!!
        assertEquals(mapOf("ab_cd" to LanguageInfo("R", "N", true), "en_us" to LanguageInfo("US", "English", false)), metadata.languages)
        assertEquals(emptyMap<String, LanguageInfo>(), read(""""min_format": 104, "max_format": 104""", """, "language": {"ab_cd": {"region": "", "name": "N"}}""")!!.languages)
        assertEquals(emptyMap<String, LanguageInfo>(), read(""""min_format": 104, "max_format": 104""", """, "language": {"abcdefghijklmnopq": {"region": "R", "name": "N"}}""")!!.languages)
    }

    @Test
    fun `vanilla sections fall back to the built-in pack section`() {
        val builtIn = PackSources.VANILLA_METADATA
        fun vanilla(json: String?) = PackMetadata.vanilla(json?.toByteArray(), builtIn)
        assertEquals(builtIn, vanilla(null))
        assertEquals(builtIn, vanilla("[]"))

        val languages = vanilla("""{"language": {"ab_cd": {"region": "R", "name": "N"}}, "filter": {"block": [{"path": "^x/"}]}, "overlays": {"entries": [{"directory": "o", "min_format": 104, "max_format": 104}]}}""")
        assertEquals(builtIn.description, languages.description)
        assertEquals(builtIn.range, languages.range)
        assertEquals(mapOf("ab_cd" to LanguageInfo("R", "N")), languages.languages)
        assertTrue(languages.filter!!.coversPath("x/a.png"))
        assertEquals(listOf("o"), languages.activeOverlays())

        val pack = vanilla("""{"pack": {"description": "own", "min_format": 100, "max_format": 101}}""")
        assertEquals(builtIn.description, pack.description)
        assertEquals(FormatRange(PackFormat(100, 0), PackFormat(101, open)), pack.range)

        val broken = vanilla("""{"pack": {"description": "own", "pack_format": 104}, "filter": {"block": [{"path": "("}]}}""")
        assertEquals(builtIn.description, broken.description)
        assertEquals(builtIn.range, broken.range)
        assertNull(broken.filter)
    }
}
