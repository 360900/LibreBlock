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

package org.libreblock.assets.sounds

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.pack.TestPacks
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.builtin.SoundSubtitles
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.sound.SoundManager
import org.libreblock.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div

class DefaultSoundsTest {
    private val root: Path = Files.createTempDirectory("libreblock-sounds")

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    @Test
    fun `sounds json keeps the built-in subtitles, sounds are read from the file`() {
        val sounds = """{"block.stone.break": {"sounds": ["block/stone1"]}, "custom.x": {"sounds": ["x"], "subtitle": "own"}}"""
        val zip = TestPacks.zip(root / "sounds.zip", mapOf("assets/minecraft/sounds.json" to sounds, "assets/minecraft/sounds/block/stone1.ogg" to "ogg")).toFile()
        val pack = DefaultSounds.Pack(zip).apply { load() }
        val expected = SoundSubtitles.fill(Jackson.MAPPER.readValue(sounds, Map::class.java).let { @Suppress("UNCHECKED_CAST") (it as Map<String, Any?>) })
        assertEquals(expected, pack[minecraft("sounds.json")].readJsonObject())
        assertEquals("ogg", pack[minecraft("sounds/block/stone1.ogg")].readBytes().decodeToString())
    }

    @Test
    fun `full path names become the names of their files`() {
        val sounds = """{"custom.x": {"sounds": ["sounds/a.ogg", "libreblock:sounds/b/c.ogg", {"name": "sounds/d.ogg", "volume": 0.5}, {"name": "sounds/e.ogg", "type": "event"}, "f"]}}"""
        val zip = TestPacks.zip(root / "sounds.zip", mapOf("assets/minecraft/sounds.json" to sounds)).toFile()
        val pack = DefaultSounds.Pack(zip).apply { load() }
        val expected = listOf("a", "libreblock:b/c", mapOf("name" to "d", "volume" to 0.5), mapOf("name" to "sounds/e.ogg", "type" to "event"), "f")
        assertEquals(expected, (pack[minecraft("sounds.json")].readJsonObject()["custom.x"] as Map<*, *>)["sounds"])
    }

    @Test
    fun `rewritten names resolve to the files the pack ships`() {
        val sounds = """{"custom.x": {"sounds": ["sounds/a/b.ogg", {"name": "libreblock:sounds/c.ogg", "volume": 0.5}]}}"""
        val files = mapOf("assets/minecraft/sounds.json" to sounds, "assets/minecraft/sounds/a/b.ogg" to "first", "assets/libreblock/sounds/c.ogg" to "second")
        val pack = DefaultSounds.Pack(TestPacks.zip(root / "sounds.zip", files).toFile()).apply { load() }
        val manager = SoundManager().apply { load(pack) }
        val resolved = manager[minecraft("custom.x")]!!.sounds.map { it.path }
        assertEquals(listOf(minecraft("sounds/a/b.ogg"), ResourceLocation("libreblock", "sounds/c.ogg")), resolved)
        assertEquals(listOf("first", "second"), resolved.map { pack[it].readBytes().decodeToString() })
    }

    @Test
    fun `the loaded pack tells which events it lacks`() {
        val zip = TestPacks.zip(root / "sounds.zip", mapOf("assets/minecraft/sounds.json" to """{"block.stone.break": {"sounds": ["a"]}}""")).toFile()
        DefaultSounds.Pack(zip).load()
        assertEquals(false, DefaultSounds.lacks(minecraft("block.stone.break")))
        assertEquals(true, DefaultSounds.lacks(minecraft("block.stone.hit")))
        assertEquals(false, DefaultSounds.lacks(ResourceLocation("custom", "block.stone.hit")))
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }
    }
}
