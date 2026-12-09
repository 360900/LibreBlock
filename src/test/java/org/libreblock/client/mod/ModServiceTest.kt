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

package org.libreblock.client.mod

import de.bixilon.kutil.latch.SimpleLatch
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.modding.loader.ModList
import org.libreblock.modding.loader.mod.LibreBlockMod
import org.libreblock.modding.loader.mod.manifest.ModManifest
import org.libreblock.modding.loader.mod.manifest.load.LoadM
import org.libreblock.modding.loader.mod.manifest.packages.PackagesM
import org.libreblock.modding.loader.mod.source.DirectorySource
import org.libreblock.modding.loader.phase.DefaultModPhases
import java.nio.file.Files

class ModServiceTest {
    private val folder = Files.createTempDirectory("libreblock-mods").toFile()

    @AfterEach
    fun teardown() {
        folder.deleteRecursively()
    }

    private fun mod(name: String, version: String): LibreBlockMod {
        val mod = LibreBlockMod(DirectorySource(folder), DefaultModPhases.BOOT, SimpleLatch(0))
        mod.manifest = ModManifest(name = name, version = version, main = "org.libreblock.test.Main")
        return mod
    }

    @Test
    fun `lists installed mods by name`() {
        val mods = ModList()
        mods += mod("Zeta", "1.0.0")
        mods += mod("Alpha", "2.0.0")

        assertEquals(listOf("Alpha", "Zeta"), ModService.installed(mods).map { it.manifest!!.name })
    }

    @Test
    fun `reads manifest information`() {
        val mod = mod("Dummy", "1.2.3")
        mod.manifest = ModManifest(
            name = "Dummy",
            description = "A test mod",
            authors = listOf("First", "Second"),
            version = "1.2.3",
            main = "org.libreblock.test.Main",
            packages = PackagesM(depends = setOf("other")),
            load = LoadM(phases = setOf(DefaultModPhases)),
        )

        val info = ModService.info(mod).toMap()

        assertEquals("Dummy", info[libreblock("mod.name")])
        assertEquals("1.2.3", info[libreblock("mod.version")])
        assertEquals("First, Second", info[libreblock("mod.authors")])
        assertEquals("A test mod", info[libreblock("mod.description")])
        assertEquals("org.libreblock.test.Main", info[libreblock("mod.main")])
        assertEquals(setOf("other"), info[libreblock("mod.load.depends")])
        assertEquals(setOf(DefaultModPhases), info[libreblock("mod.load.phases")])
    }
}
