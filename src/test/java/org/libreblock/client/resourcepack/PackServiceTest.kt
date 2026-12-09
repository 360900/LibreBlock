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

package org.libreblock.client.resourcepack

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePack
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePackType
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div

class PackServiceTest {
    private lateinit var previousFolder: Path
    private lateinit var folder: Path
    private lateinit var profile: ResourcesProfile

    @BeforeEach
    fun setup() {
        previousFolder = PackService.folder
        folder = Files.createTempDirectory("libreblock-packs")
        PackService.folder = folder
        profile = ResourcesProfile()
    }

    @AfterEach
    fun teardown() {
        PackService.folder = previousFolder
        folder.toFile().deleteRecursively()
    }

    @Test
    fun `lists the default pack last`() {
        val packs = PackService.selected(profile)

        assertEquals(1, packs.size)
        assertTrue(packs.last().builtIn)
    }

    @Test
    fun `lists selected packs by priority`() {
        profile.assets.resourcePacks += ResourcePack(ResourcePackType.DIRECTORY, "/packs/low")
        profile.assets.resourcePacks += ResourcePack(ResourcePackType.DIRECTORY, "/packs/high")

        assertEquals(listOf("high", "low", ""), PackService.selected(profile).map { it.name })
    }

    @Test
    fun `lists available packs from the folder`() {
        Files.writeString(folder / "First.zip", "")
        Files.createDirectories(folder / "Second")
        Files.writeString(folder / "Second" / "pack.mcmeta", "{}")
        Files.createDirectories(folder / "not a pack")
        Files.writeString(folder / "notes.txt", "")

        assertEquals(listOf("First", "Second"), PackService.available(profile).map { it.name })
    }

    @Test
    fun `selects and unselects packs`() {
        val pack = PackService.Pack(ResourcePack(ResourcePackType.DIRECTORY, (folder / "Test").toString()), "Test")

        PackService.select(profile, pack)
        assertEquals(pack.name, PackService.selected(profile).first().name)

        PackService.unselect(profile, pack)
        assertTrue(PackService.selected(profile).none { it.name == pack.name })
    }

    @Test
    fun `selects and unselects the default pack`() {
        val default = PackService.selected(profile).last()

        PackService.unselect(profile, default)
        assertFalse(profile.assets.defaultResourcePack)
        assertTrue(PackService.available(profile).any { it.builtIn })

        PackService.select(profile, PackService.available(profile).first { it.builtIn })
        assertTrue(profile.assets.defaultResourcePack)
        assertTrue(PackService.selected(profile).last().builtIn)
    }

    @Test
    fun `reorders selected packs`() {
        val first = PackService.Pack(ResourcePack(ResourcePackType.DIRECTORY, "/packs/first"), "first")
        val second = PackService.Pack(ResourcePack(ResourcePackType.DIRECTORY, "/packs/second"), "second")
        PackService.select(profile, first)
        PackService.select(profile, second)

        PackService.move(profile, second, up = false)
        assertEquals(listOf("first", "second", ""), PackService.selected(profile).map { it.name })

        PackService.move(profile, second, up = true)
        assertEquals(listOf("second", "first", ""), PackService.selected(profile).map { it.name })
        PackService.move(profile, first, up = true)
        assertEquals(listOf("first", "second", ""), PackService.selected(profile).map { it.name })
    }
}
