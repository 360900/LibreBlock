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
import org.junit.jupiter.api.Test
import org.libreblock.assets.pack.TestPacks
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.builtin.SoundSubtitles
import org.libreblock.data.registries.identified.Namespaces.minecraft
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
}
