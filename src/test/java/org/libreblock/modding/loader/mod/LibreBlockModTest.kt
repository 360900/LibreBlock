/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.modding.loader.mod

import de.bixilon.kutil.latch.SimpleLatch
import java.nio.file.Files
import org.libreblock.modding.loader.ModList
import org.libreblock.modding.loader.mod.manifest.ModManifest
import org.libreblock.modding.loader.mod.manifest.load.LoadM
import org.libreblock.modding.loader.mod.manifest.packages.PackagesM
import org.libreblock.modding.loader.mod.source.ArchiveSource
import org.libreblock.modding.loader.mod.source.DirectorySource
import org.libreblock.modding.loader.phase.DefaultModPhases
import org.libreblock.terminal.RunConfiguration
import java.io.FileOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

internal class LibreBlockModTest {

    private fun createMod(): LibreBlockMod {
        val zip = RunConfiguration.temp.resolve("test.zip").toFile()
        FileOutputStream(zip).close()
        return LibreBlockMod(ArchiveSource(zip), DefaultModPhases.PRE, SimpleLatch(0))
    }

    @Test
    fun testDependsOn1() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, b, c))
    }

    @Test
    fun testDependsOn2() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", packages = PackagesM(setOf("dependency", "ccc"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, b, c))
    }

    @Test
    fun testDependsOn3() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", packages = PackagesM(setOf("dependency", "bbb"))) }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, b, c))
    }

    @Test
    fun testDependsOn4() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", packages = PackagesM(setOf("bbb"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, b, c))
    }

    @Test
    fun `a chain loads from its end whatever stands between`() {
        fun mod(name: String, vararg depends: String) = createMod().apply { manifest = ModManifest(name, version = "0", main = "", packages = PackagesM(setOf(*depends))) }
        val a = mod("aaa", "bbb")
        val other = mod("other")
        val b = mod("bbb", "ccc")
        val another = mod("another")
        val c = mod("ccc")
        val list = ModList()
        for (mod in listOf(a, other, b, another, c)) list += mod
        assertEquals(listOf(c, b, a, other, another), list.sorted { throw AssertionError("no circle: $it") })
    }

    @Test
    fun `mods that need each other are still listed`() {
        fun mod(name: String, vararg depends: String) = createMod().apply { manifest = ModManifest(name, version = "0", main = "", packages = PackagesM(setOf(*depends))) }
        val a = mod("aaa", "bbb")
        val b = mod("bbb", "aaa")
        val list = ModList()
        list += a
        list += b
        list += mod("ccc", "aaa") // waits for them, but is not part of it
        val circles = mutableListOf<List<LibreBlockMod>>()
        assertEquals(setOf("aaa", "bbb", "ccc"), list.sorted { circles += it }.map { it.manifest!!.name }.toSet())
        assertEquals(listOf(listOf(a, b)), circles)
    }

    @Test
    fun testLoadingOrder1() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", load = LoadM(after = setOf("bbb"))) }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, b, c))
    }

    @Test
    fun testLoadingOrder2() {
        val dependency = createMod().apply { manifest = ModManifest("dependency", version = "0", main = "") }
        val c = createMod().apply { manifest = ModManifest("ccc", version = "0", main = "", load = LoadM(before = setOf("bbb"))) }
        val b = createMod().apply { manifest = ModManifest("bbb", version = "0", main = "", packages = PackagesM(setOf("dependency"))) }

        val list = ModList()
        list += dependency
        list += b
        list += c


        assertEquals(list.sorted(), mutableListOf(dependency, c, b))
    }

    @Test
    fun `a manifest may name its load phases`() {
        val folder = Files.createTempDirectory("libreblock-mod").toFile()
        try {
            folder.resolve("manifest.json").writeText("""{"name": "test", "version": "1", "main": "a.Main", "load": {"phases": ["pre", "custom"]}}""")
            val mod = LibreBlockMod(DirectorySource(folder), DefaultModPhases.PRE, SimpleLatch(0))
            mod.source.process(mod)
            assertEquals<Any?>(setOf("pre", "custom"), mod.manifest!!.load!!.phases)
        } finally {
            folder.deleteRecursively()
        }
    }
}
