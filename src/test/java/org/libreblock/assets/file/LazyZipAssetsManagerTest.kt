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

package org.libreblock.assets.file

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.pack.TestPacks
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div

class LazyZipAssetsManagerTest {
    private val root: Path = Files.createTempDirectory("libreblock-lazy-zip")
    private val files = linkedMapOf(
        "pack.mcmeta" to TestPacks.META,
        "pack.png" to "png",
        "assets/minecraft/sounds.json" to "{}",
        "assets/minecraft/sounds/a/b.ogg" to "b",
        "assets/minecraft/sounds/a/c.ogg" to "c",
        "assets/other/sounds/d.ogg" to "d",
        "assets/minecraft/Bad Name.ogg" to "x",
        "data/minecraft/x.json" to "data",
    )
    private val zip = TestPacks.zip(root / "pack.zip", files).toFile()

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun InputStream?.text() = this?.use { it.readBytes().decodeToString() }

    @Test
    fun `same assets as the eager zip manager`() {
        val eager = ZipAssetsManager(zip).apply { load() }
        val lazy = LazyZipAssetsManager(zip).apply { load() }
        assertEquals(eager.properties, lazy.properties)
        assertArrayEquals(eager.image, lazy.image)
        assertEquals(eager.namespaces, lazy.namespaces)
        assertEquals(eager.list("sounds"), lazy.list("sounds"))
        assertEquals(eager.listAssets("sounds/", ".ogg"), lazy.listAssets("sounds/", ".ogg"))
        for (path in listOf("sounds.json", "sounds/a/b.ogg", "sounds/a/c.ogg", "Bad Name.ogg", "missing.ogg").map { ResourceLocation("minecraft", it) } + ResourceLocation("other", "sounds/d.ogg")) {
            assertEquals(eager.getOrNull(path).text(), lazy.getOrNull(path).text(), path.toString())
            assertEquals(eager.getAssetsManager(path) != null, lazy.getAssetsManager(path) != null, path.toString())
        }
        assertSame(lazy, lazy.getAssetsManager(ResourceLocation("minecraft", "sounds/a/b.ogg")))
        assertEquals("b", lazy[ResourceLocation("minecraft", "sounds/a/b.ogg")].text())
        assertThrows<FileNotFoundException> { lazy[ResourceLocation("minecraft", "missing.ogg")] }
    }

    @Test
    fun `replaced entries are read once at load`() {
        var reads = 0
        val lazy = object : LazyZipAssetsManager(zip) {
            override fun replace(name: String, stream: () -> InputStream): ByteArray? {
                if (name != "assets/minecraft/sounds.json") return null
                reads++
                return stream().use { it.readBytes().decodeToString() + "!" }.toByteArray()
            }
        }.apply { load() }
        assertEquals("{}!", lazy[ResourceLocation("minecraft", "sounds.json")].text())
        assertEquals("{}!", lazy[ResourceLocation("minecraft", "sounds.json")].text())
        assertEquals("b", lazy[ResourceLocation("minecraft", "sounds/a/b.ogg")].text())
        assertEquals(1, reads)
    }

    @Test
    fun `unload forgets every asset`() {
        val lazy = LazyZipAssetsManager(zip).apply { load() }
        lazy.unload()
        assertFalse(lazy.loaded)
        assertNull(lazy.getOrNull(ResourceLocation("minecraft", "sounds/a/b.ogg")))
        assertEquals(emptyList<ResourceLocation>(), lazy.list("sounds"))
    }
}
