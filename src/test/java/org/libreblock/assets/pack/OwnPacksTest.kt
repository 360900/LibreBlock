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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.assets.minecraft.index.IndexPacks
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import java.nio.file.Path

class OwnPacksTest {

    @Test
    fun `the built-in high contrast pack is LibreBlock's own, available and compatible`() {
        val root = PackSources.ownRoot()!!
        val vanilla = PackSources.vanilla { throw UnsupportedOperationException() }
        val repository = PackRepository(listOf(PackSources.builtIn(vanilla, listOf(root), PackDetector(SymlinkAllowList.NONE)))).apply { refresh() }
        val pack = repository[PackSources.HIGH_CONTRAST]!!
        assertEquals(PackText("resourcePack.high_contrast.name"), pack.title)
        assertEquals(PackSource.BUILT_IN, pack.source)
        assertEquals(PackPosition.TOP, pack.position)
        assertEquals(KnownPack("minecraft", PackSources.HIGH_CONTRAST, PackSources.GAME_VERSION), pack.known)
        assertEquals(PackCompatibility.COMPATIBLE, pack.compatibility)
        pack.open().use {
            assertTrue(it.has("minecraft", "textures/gui/sprites/widget/button.png"))
            assertTrue(it.has("minecraft", "textures/gui/sprites/widget/button.png.mcmeta"))
        }
    }

    @Test
    fun `the asset store's packs are built-in and LibreBlock's own replace them`(@TempDir dir: Path) {
        val objects = mapOf(
            "minecraft/resourcepacks/programmer_art.zip" to mapOf("hash" to "aa", "size" to 1),
            "minecraft/resourcepacks/high_contrast.zip" to mapOf("hash" to "bb", "size" to 1),
            "minecraft/resourcepacks/nested/pack.mcmeta" to mapOf("hash" to "cc", "size" to 1),
            "minecraft/resourcepacks/readme.txt" to mapOf("hash" to "dd", "size" to 1),
            "pack.mcmeta" to mapOf("hash" to "ee", "size" to 1),
        )
        assertEquals(mapOf(
            "high_contrast.zip" to IndexPacks.StorePack.Zip("bb"),
            "nested" to IndexPacks.StorePack.Directory(mapOf("pack.mcmeta" to "cc")),
            "programmer_art.zip" to IndexPacks.StorePack.Zip("aa"),
        ), IndexPacks.packs(objects))

        val store = mapOf(
            "programmer_art.zip" to TestPacks.zip(dir.resolve("aa"), mapOf("pack.mcmeta" to TestPacks.META)),
            "high_contrast.zip" to TestPacks.zip(dir.resolve("bb"), mapOf("pack.mcmeta" to TestPacks.META)),
        )
        val vanilla = PackSources.vanilla { throw UnsupportedOperationException() }
        val repository = PackRepository(listOf(PackSources.builtIn(vanilla, listOf(PackSources.ownRoot()!!), PackDetector(SymlinkAllowList.NONE), store))).apply { refresh() }
        assertEquals(listOf(PackSources.HIGH_CONTRAST, PackSources.PROGRAMMER_ART, PackSources.VANILLA), repository.available.keys.toList())
        val art = repository[PackSources.PROGRAMMER_ART]!!
        assertEquals(PackText("resourcePack.programmer_art.name"), art.title)
        assertEquals(PackSource.BUILT_IN, art.source)
        assertEquals(KnownPack("minecraft", PackSources.PROGRAMMER_ART, PackSources.GAME_VERSION), art.known)
        val artDescription = art.description as PackText
        assertEquals("libreblock:resourcePack.programmer_art.description", artDescription.key)
        assertEquals("Textures from before the redesign", IntegratedLanguage.englishOwn.forceTranslate(libreblock(artDescription.key.removePrefix("libreblock:"))).message)
        val contrastDescription = repository[PackSources.HIGH_CONTRAST]!!.description as PackText
        assertEquals("libreblock:resourcePack.high_contrast.description", contrastDescription.key)
        assertEquals("Black widgets with bright outlines", IntegratedLanguage.englishOwn.forceTranslate(libreblock(contrastDescription.key.removePrefix("libreblock:"))).message)
    }

    @Test
    fun `asset store folders are packs only with a pack mcmeta at their root`() {
        val objects = mapOf(
            "minecraft/resourcepacks/folder/pack.mcmeta" to mapOf("hash" to "aa", "size" to 1),
            "minecraft/resourcepacks/folder/assets/minecraft/a.txt" to mapOf("hash" to "bb", "size" to 1),
            "minecraft/resourcepacks/loose/assets/minecraft/pack.mcmeta" to mapOf("hash" to "cc", "size" to 1),
            "minecraft/resourcepacks//pack.mcmeta" to mapOf("hash" to "dd", "size" to 1),
            "minecraft/resourcepacks/pack.zip/pack.mcmeta" to mapOf("hash" to "ee", "size" to 1),
        )
        assertEquals(mapOf(
            "folder" to IndexPacks.StorePack.Directory(mapOf("pack.mcmeta" to "aa", "assets/minecraft/a.txt" to "bb")),
            "pack.zip" to IndexPacks.StorePack.Directory(mapOf("pack.mcmeta" to "ee")),
        ), IndexPacks.packs(objects))
    }

    @Test
    fun `asset store files keep the other packs when one fails and load as built-in packs`(@TempDir dir: Path) {
        val objects = dir.resolve("objects")
        val zip = TestPacks.zip(objects.resolve("zz"), mapOf("pack.mcmeta" to TestPacks.META, "assets/minecraft/zipped.txt" to "from zip"))
        fun sha1(content: String) = java.security.MessageDigest.getInstance("SHA-1").digest(content.toByteArray()).toHexString()
        val meta = sha1(TestPacks.META)
        val file = sha1("from folder")
        val missing = sha1("missing")
        val contents = mapOf(meta to TestPacks.META, file to "from folder")
        val zips = mutableListOf<String>()
        val reads = mutableListOf<String>()
        val packs = mapOf(
            "zipped.zip" to IndexPacks.StorePack.Zip("zz"),
            "broken.zip" to IndexPacks.StorePack.Zip("missing"),
            "folder" to IndexPacks.StorePack.Directory(mapOf("pack.mcmeta" to meta, "assets/minecraft/folder.txt" to file)),
            "unreadable" to IndexPacks.StorePack.Directory(mapOf("pack.mcmeta" to meta, "assets/minecraft/x.txt" to missing)),
            "escaping" to IndexPacks.StorePack.Directory(mapOf("pack.mcmeta" to meta, "../outside.txt" to file)),
        )
        val directories = dir.resolve("packs")
        fun files() = IndexPacks.files(packs, directories, zip = { hash -> zips += hash; if (hash == "zz") zip else throw java.io.IOException("no $hash") }, read = { hash -> reads += hash; contents[hash]?.toByteArray() ?: throw java.io.IOException("no $hash") })

        val files = files()
        assertEquals(mapOf("folder" to directories.resolve("folder").toAbsolutePath().normalize(), "zipped.zip" to zip), files)
        assertEquals("from folder", java.nio.file.Files.readString(files["folder"]!!.resolve("assets/minecraft/folder.txt")))
        assertTrue(!java.nio.file.Files.exists(directories.resolve("outside.txt")))

        // Written folder files are not read again.
        reads.clear()
        assertEquals(files, files())
        assertTrue(file !in reads)

        // Unless they are damaged.
        java.nio.file.Files.write(files["folder"]!!.resolve("assets/minecraft/folder.txt"), ByteArray(11))
        assertEquals(files, files())
        assertEquals("from folder", java.nio.file.Files.readString(files["folder"]!!.resolve("assets/minecraft/folder.txt")))

        // Each file is only looked through again once its size or time changed.
        val written = files["folder"]!!.resolve("assets/minecraft/folder.txt")
        val time = java.nio.file.Files.getLastModifiedTime(written)
        java.nio.file.Files.writeString(written, "FROM FOLDER")
        java.nio.file.Files.setLastModifiedTime(written, time)
        files()
        assertEquals("FROM FOLDER", java.nio.file.Files.readString(written))
        java.nio.file.Files.setLastModifiedTime(written, java.nio.file.attribute.FileTime.fromMillis(time.toMillis() + 2000))
        files()
        assertEquals("from folder", java.nio.file.Files.readString(written))

        val vanilla = PackSources.vanilla { throw UnsupportedOperationException() }
        val repository = PackRepository(listOf(PackSources.builtIn(vanilla, emptyList(), PackDetector(SymlinkAllowList.NONE), files))).apply { refresh() }
        assertEquals(listOf("folder", PackSources.VANILLA, "zipped"), repository.available.keys.toList())
        val zipped = repository["zipped"]!!
        assertEquals("zipped", zipped.title)
        assertEquals(KnownPack("minecraft", "zipped", PackSources.GAME_VERSION), zipped.known)
        zipped.open().use { assertEquals("from zip", String(it.read("minecraft", "zipped.txt")!!)) }
        repository["folder"]!!.open().use { assertEquals("from folder", String(it.read("minecraft", "folder.txt")!!)) }
    }
}
