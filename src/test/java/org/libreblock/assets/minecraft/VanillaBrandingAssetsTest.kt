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

package org.libreblock.assets.minecraft

import org.junit.jupiter.api.Test
import org.kamranzafar.jtar.TarEntry
import org.kamranzafar.jtar.TarHeader
import org.kamranzafar.jtar.TarOutputStream
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.error.AssetNotFoundError
import org.libreblock.assets.minecraft.index.IndexAssetsManager
import org.libreblock.assets.minecraft.index.IndexAssetsType
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.FileAssetsUtil
import org.libreblock.assets.util.HashTypes
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionTypes
import org.libreblock.util.json.Jackson
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VanillaBrandingAssetsTest {
    private val brandingPaths = listOf(
        "textures/gui/title/minecraft.png",
        "textures/gui/title/minecraft.png.mcmeta",
        "textures/gui/title/minceraft.png",
        "textures/gui/title/minceraft.png.mcmeta",
        "textures/gui/title/edition.png",
        "textures/gui/title/edition.png.mcmeta",
        "textures/gui/title/mojangstudios.png",
        "textures/gui/title/mojangstudios.png.mcmeta",
        "textures/gui/title/mojang.png",
        "textures/gui/title/mojang.png.mcmeta",
        "textures/gui/title/realms.png",
        "textures/gui/title/realms.png.mcmeta",
        "textures/gui/title/background/panorama_0.png",
        "textures/gui/title/background/panorama_1.png",
        "textures/gui/title/background/panorama_2.png",
        "textures/gui/title/background/panorama_3.png",
        "textures/gui/title/background/panorama_4.png",
        "textures/gui/title/background/panorama_5.png",
        "textures/gui/title/background/panorama_overlay.png",
        "texts/splashes.txt",
        "texts/credits.json",
        "texts/end.txt",
        "texts/postcredits.txt",
    )

    private fun buildJarManager(entries: Map<String, ByteArray>): JarAssetsManager {
        val output = ByteArrayOutputStream()
        TarOutputStream(output).use { tar ->
            for ((path, data) in entries) {
                val full = "assets/minecraft/$path"
                tar.putNextEntry(TarEntry(TarHeader.createHeader(full, data.size.toLong(), 0L, false, 777)))
                tar.write(data)
                tar.flush()
            }
        }
        val tarHash = FileAssetsUtil.save(ByteArrayInputStream(output.toByteArray()), FileAssetsTypes.GAME)
        val version = Version("26.4", 778, 778, VersionTypes.RELEASE, lazy { error("unused") })
        val manager = JarAssetsManager(tarHash, "unused", ResourcesProfile(), version)
        manager.load()
        return manager
    }

    private fun buildIndexManager(entries: Map<String, ByteArray>): IndexAssetsManager {
        val objects = LinkedHashMap<String, Map<String, Any>>()
        for ((path, data) in entries) {
            val hash = FileAssetsUtil.save(ByteArrayInputStream(data), FileAssetsTypes.GAME, hash = HashTypes.SHA1)
            objects["minecraft/$path"] = mapOf("hash" to hash, "size" to data.size)
        }
        val indexBytes = Jackson.MAPPER.writeValueAsBytes(mapOf("objects" to objects))
        val indexHash = FileAssetsUtil.save(ByteArrayInputStream(indexBytes), FileAssetsTypes.GAME, hash = HashTypes.SHA1)
        val manager = IndexAssetsManager(ResourcesProfile(), "test", indexHash, IndexAssetsType.VALUES.toSet(), MinecraftPackFormat.LATEST)
        manager.load()
        return manager
    }

    private fun assertRefused(manager: AssetsManager, expectedException: Class<out Throwable>) {
        val stone = minecraft("textures/block/stone.png")
        assertTrue(stone in manager)
        assertNotNull(manager.getAssetsManager(stone))
        assertContentEquals(byteArrayOf(1, 2, 3), manager.getOrNull(stone)!!.readBytes())
        assertContentEquals(byteArrayOf(1, 2, 3), manager[stone].readBytes())

        for (path in brandingPaths) {
            val location = minecraft(path)
            assertNull(manager.getOrNull(location), "Expected null for $path")
            assertNull(manager.getAssetsManager(location), "Expected no assets manager for $path")
            assertFalse(location in manager, "Expected contains=false for $path")
            val error = assertFailsWith<Throwable>("Expected failure for $path") { manager[location] }
            assertTrue(expectedException.isInstance(error), "Unexpected error type for $path: $error")
        }
    }

    @Test
    fun `jar assets fallback refuses every vanilla branding asset`() {
        val entries = LinkedHashMap<String, ByteArray>()
        entries["textures/block/stone.png"] = byteArrayOf(1, 2, 3)
        for (path in brandingPaths) entries[path] = "vanilla:$path".toByteArray()

        val manager = buildJarManager(entries)
        assertRefused(manager, FileNotFoundException::class.java)
    }

    @Test
    fun `index assets fallback refuses every vanilla branding asset`() {
        val entries = LinkedHashMap<String, ByteArray>()
        entries["textures/block/stone.png"] = byteArrayOf(1, 2, 3)
        for (path in brandingPaths) entries[path] = "vanilla:$path".toByteArray()

        val manager = buildIndexManager(entries)
        assertRefused(manager, AssetNotFoundError::class.java)
    }

    @Test
    fun `resource pack panorama still loads above vanilla fallback`() {
        val vanillaEntries = LinkedHashMap<String, ByteArray>()
        vanillaEntries["textures/block/stone.png"] = byteArrayOf(1, 2, 3)
        for (face in 0 until 6) vanillaEntries["textures/gui/title/background/panorama_$face.png"] = "vanilla$face".toByteArray()
        vanillaEntries["textures/gui/title/background/panorama_overlay.png"] = "vanilla-overlay".toByteArray()
        val jar = buildJarManager(vanillaEntries)

        val root = Files.createTempDirectory("libreblock-pack-panorama")
        try {
            val dir = root.resolve("assets/minecraft/textures/gui/title/background")
            dir.createDirectories()
            for (face in 0 until 6) dir.resolve("panorama_$face.png").writeBytes("pack$face".toByteArray())
            dir.resolve("panorama_overlay.png").writeBytes("pack-overlay".toByteArray())
            val pack = DirectoryAssetsManager(root)
            pack.load()

            val combined = PriorityAssetsManager(pack, jar)
            for (face in 0 until 6) {
                assertContentEquals("pack$face".toByteArray(), combined[minecraft("textures/gui/title/background/panorama_$face.png")].readBytes())
            }
            assertContentEquals("pack-overlay".toByteArray(), combined[minecraft("textures/gui/title/background/panorama_overlay.png")].readBytes())
            assertNull(combined.getOrNull(minecraft("textures/gui/title/minecraft.png")))
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
