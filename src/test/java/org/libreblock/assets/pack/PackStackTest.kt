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

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.file.ZipAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.div

class PackStackTest {
    private val root: Path = Files.createTempDirectory("libreblock-stack")

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun pack(name: String, vararg files: String) = DirectoryPackResources(TestPacks.directory(Files.createDirectories(root / name), files.associate { "assets/$it" to name }), name)

    private fun filter(namespace: String?, path: String?) = ResourceFilter(listOf(Pair(namespace?.let { Regex(it) }, path?.let { Regex(it) })))

    private fun PackResource?.text() = this?.read()?.decodeToString()

    private val stone = ResourceLocation("minecraft", "textures/block/stone.png")

    @Test
    fun `a parent loads the pack stack even when vanilla is already loaded`() {
        val directory = TestPacks.directory(root, mapOf("assets/minecraft/textures/block/stone.png" to "stone"))
        val vanilla = DirectoryAssetsManager(directory).apply { load() }
        val assets = PriorityAssetsManager(PackStackAssetsManager(vanilla, emptyList()))

        assets.load()

        assertEquals("stone", assets[stone].use { it.readBytes().decodeToString() })
    }

    @Test
    fun `a missing base is not an optional pack open failure`() {
        val missing = NoSuchFileException("base")
        val base = object : AssetsManager by DirectoryAssetsManager(root) {
            override fun load(latch: AbstractLatch?) = throw missing
        }
        val vanilla = PackSources.vanilla { error("unused") }
        val local = Pack("file/a.zip", "a", PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) { error("base not loaded") }
        val manager = PackStackAssetsManager(base, listOf(vanilla, local))
        assertSame(missing, assertThrows(NoSuchFileException::class.java) { manager.loadStartup() })
        assertFalse(manager.loaded)
    }

    @Test
    fun `ordinary load propagates the open failure and closes every partial resource once`() {
        val closed = mutableListOf<String>()
        val missing = NoSuchFileException("gone.zip")
        fun local(id: String) = Pack("file/$id", id, PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) {
            if (id == "gone.zip") throw missing
            object : PackResources by pack(id) {
                override fun close() {
                    closed += id
                    if (id == "a") error("close")
                }
            }
        }
        val packs = listOf(PackSources.vanilla { error("unused") }, local("a"), local("b"), local("gone.zip"))
        val manager = PackStackAssetsManager(DirectoryAssetsManager(root), packs)
        assertSame(missing, assertThrows(NoSuchFileException::class.java) { manager.load() })
        assertEquals("close", missing.suppressed.single().message)
        assertFalse(manager.loaded)
        manager.unload()
        assertEquals(listOf("a", "b"), closed.sorted())
    }

    @Test
    fun `a session loads without a selected pack that can no longer be opened`() {
        fun local(id: String, source: PackSource = PackSource.FOLDER) = Pack("file/$id", id, source, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) {
            if (id == "gone.zip") throw NoSuchFileException(id)
            pack(id, "minecraft/$id.txt")
        }
        val vanilla = PackSources.vanilla { error("unused") }
        val packs = listOf(vanilla, local("a"), local("gone.zip"), local("b"))
        val manager = PackStackAssetsManager(DirectoryAssetsManager(root), packs, skipUnreadable = true)
        manager.load()
        assertTrue(manager.loaded)
        for (id in listOf("a", "b")) assertEquals(id, manager[ResourceLocation("minecraft", "$id.txt")].use { it.readBytes().decodeToString() })
        assertThrows(NoSuchFileException::class.java) { manager.reload(packs) }
        manager.unload()
        assertThrows(NoSuchFileException::class.java) { PackStackAssetsManager(DirectoryAssetsManager(root), listOf(vanilla, local("gone.zip", PackSource.BUILT_IN)), skipUnreadable = true).load() }
    }

    @Test
    fun `startup optional open failure closes every opened pack once even when a close fails`() {
        val closed = mutableListOf<String>()
        val missing = NoSuchFileException("gone.zip")
        fun local(id: String) = Pack("file/$id", id, PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) {
            if (id == "gone.zip") throw missing
            object : PackResources by pack(id) {
                override fun close() {
                    closed += id
                    if (id == "a") error("close")
                }
            }
        }
        val base = DirectoryAssetsManager(root)
        val manager = PackStackAssetsManager(base, listOf(PackSources.vanilla { error("unused") }, local("a"), local("b"), local("gone.zip")))
        assertFalse(manager.loadStartup())
        assertEquals(listOf("a", "b"), closed.sorted())
        assertTrue(manager.vanilla.loaded)
        assertFalse(manager.loaded)
        manager.unload()
        assertEquals(listOf("a", "b"), closed.sorted())
    }

    @Test
    fun `unload closes every pack once even when one close fails`() {
        val closed = mutableListOf<String>()
        fun local(id: String) = Pack("file/$id", id, PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) {
            object : PackResources by pack(id) {
                override fun close() {
                    closed += id
                    if (id == "a") error("close")
                }
            }
        }
        val base = DirectoryAssetsManager(root)
        val manager = PackStackAssetsManager(base, listOf(PackSources.vanilla { error("unused") }, local("a"), local("b")))
        assertTrue(manager.loadStartup())
        val error = assertThrows(IllegalStateException::class.java) { manager.unload() }
        assertEquals("close", error.message)
        assertEquals(listOf("a", "b"), closed.sorted())
        assertFalse(manager.loaded)
        manager.unload()
        assertEquals(listOf("a", "b"), closed.sorted())
    }

    @Test
    fun `filter hides lower files of covered paths`() {
        val vanilla = pack("vanilla", "minecraft/textures/block/stone.png", "minecraft/textures/item/x.png")
        val stack = PackStack(listOf(StackedPack(vanilla), StackedPack(pack("p", "minecraft/other.txt"), filter("minecraft", "textures/block/"))))
        assertNull(stack.find(stone))
        assertEquals("vanilla", stack.find(ResourceLocation("minecraft", "textures/item/x.png")).text())
    }

    @Test
    fun `filter never hides the pack's own files`() {
        val vanilla = pack("vanilla", "minecraft/textures/block/stone.png")
        val stack = PackStack(listOf(StackedPack(vanilla), StackedPack(pack("p", "minecraft/textures/block/stone.png"), filter("minecraft", "textures/block/"))))
        assertEquals("p", stack.find(stone).text())
    }

    @Test
    fun `filter paths are searched, not fully matched`() {
        val vanilla = pack("vanilla", "minecraft/blockstates/stone.json")
        val stack = PackStack(listOf(StackedPack(vanilla), StackedPack(pack("p", "minecraft/x.txt"), filter(null, "block"))))
        assertNull(stack.find(ResourceLocation("minecraft", "blockstates/stone.json")))
    }

    @Test
    fun `filter of a namespace nobody provides has no effect`() {
        val vanilla = pack("vanilla", "minecraft/textures/block/stone.png")
        val stack = PackStack(listOf(StackedPack(vanilla), StackedPack(pack("p", "minecraft/x.txt"), filter("other", null))))
        assertEquals("vanilla", stack.find(stone).text())
        assertNull(stack.find(ResourceLocation("other", "x")))
    }

    @Test
    fun `higher metadata applies to lower files in single lookups only`() {
        val vanilla = pack("vanilla", "minecraft/a.png")
        val p = pack("p", "minecraft/a.png.mcmeta")
        val stack = PackStack(listOf(StackedPack(vanilla), StackedPack(p)))
        val single = stack.find(ResourceLocation("minecraft", "a.png"))!!
        assertEquals("vanilla", single.text())
        assertEquals("p", single.metadata()!!.decodeToString())
        val stacked = stack.stack(ResourceLocation("minecraft", "a.png"))
        assertEquals(listOf("vanilla"), stacked.map { it.text() })
        assertNull(stacked.single().metadata())
    }

    @Test
    fun `stacked lookup stops at the first covering filter`() {
        val location = ResourceLocation("minecraft", "lang/en_us.json")
        val stack = PackStack(listOf(StackedPack(pack("a", "minecraft/lang/en_us.json")), StackedPack(pack("b", "minecraft/lang/en_us.json"), filter(null, "lang")), StackedPack(pack("c", "minecraft/lang/en_us.json"))))
        assertEquals(listOf("b", "c"), stack.stack(location).map { it.text() })
    }

    @Test
    fun `listing replaces lower files and drops filtered ones`() {
        val stack = PackStack(listOf(
            StackedPack(pack("a", "minecraft/textures/x.png", "minecraft/textures/y.png", "minecraft/textures/x.png.mcmeta")),
            StackedPack(pack("b", "minecraft/textures/x.png"), filter(null, "y.png")),
        ))
        val listed = stack.list("minecraft", "textures")
        assertEquals(listOf(ResourceLocation("minecraft", "textures/x.png")), listed.keys.toList())
        assertEquals("b", listed.values.single().text())
        assertNull(listed.values.single().metadata())
        val stacks = stack.listStacks("minecraft", "textures")
        assertEquals(listOf("a", "b"), stacks[ResourceLocation("minecraft", "textures/x.png")]!!.map { it.text() })
    }

    @Test
    fun `unpacked packs reject invalid paths`() {
        val p = pack("p", "minecraft/a.png")
        assertNull(p.read("minecraft", "../p/assets/minecraft/a.png"))
        assertNull(p.read("minecraft", "A.png"))
        assertNull(p.read("minecraft", "x//a.png"))
    }

    @Test
    fun `last active overlay wins over earlier ones and the root`() {
        val meta = TestPacks.meta(extra = """, "overlays": {"entries": [{"directory": "a", "min_format": 104, "max_format": 104}, {"directory": "b", "min_format": 100, "max_format": 110}]}""")
        val files = mutableMapOf("pack.mcmeta" to meta, "assets/minecraft/x" to "root", "a/assets/minecraft/x" to "a", "b/assets/minecraft/x" to "b")
        fun resolve(files: Map<String, String>, zip: Boolean): String? {
            val path = if (zip) TestPacks.zip(root / "${files.size}.zip", files) else TestPacks.directory(Files.createDirectories(root / "dir${files.size}"), files)
            val metadata = PackMetadata.read(files["pack.mcmeta"]!!.toByteArray())
            return PackResourcesOpener.open(path, metadata).use { it.read("minecraft", "x")?.decodeToString() }
        }
        for (zip in listOf(false, true)) {
            assertEquals("b", resolve(files, zip))
            files.remove("b/assets/minecraft/x")
            assertEquals("a", resolve(files, zip))
            files.remove("a/assets/minecraft/x")
            assertEquals("root", resolve(files, zip))
            files["a/assets/minecraft/x"] = "a"
            files["b/assets/minecraft/x"] = "b"
        }
    }

    @Test
    fun `listings skip files whose path is not a valid identifier path`() {
        val files = mapOf("pack.mcmeta" to TestPacks.META, "assets/minecraft/textures/block/a b.png" to "x", "assets/minecraft/textures/block/B.png" to "x", "assets/minecraft/textures/block/c.png" to "x")
        val defaults = listOf(ZipAssetsManager(TestPacks.zip(root / "default.zip", files).toFile()), DirectoryAssetsManager(TestPacks.directory(Files.createDirectories(root / "default"), files)))
        val vanilla = PriorityAssetsManager(*defaults.toTypedArray())
        fun selected(name: String, path: Path) = Pack(name, name, PackSource.FOLDER, false, PackPosition.TOP, false, null, PackMetadata.read(TestPacks.META.toByteArray())!!) { PackResourcesOpener.open(path, null) }
        val manager = PackStackAssetsManager(vanilla, listOf(PackSources.vanilla { AssetsManagerPackResources(vanilla) }, selected("zip", TestPacks.zip(root / "p.zip", files)), selected("dir", TestPacks.directory(Files.createDirectories(root / "p"), files))))
        manager.load()
        val c = ResourceLocation("minecraft", "textures/block/c.png")
        manager.useLayers { layers -> for (layer in layers) assertEquals(setOf(c), layer.listAssets("textures/block/", ".png")) }
        assertEquals(setOf(c), manager.listAssets("textures/block/", ".png"))
        assertEquals(setOf(c), manager.list("textures").toSet())
        manager.useStack { stack ->
            assertEquals(listOf(c), stack.list("minecraft", "textures").keys.toList())
            assertEquals(listOf(c), stack.listStacks("minecraft", "textures").keys.toList())
        }
        manager.unload()
    }

    @Test
    fun `a zip is scanned once for all its listings`() {
        val file = TestPacks.zip(root / "listed.zip", mapOf("data/a/recipe/x/one.json" to "", "data/a/recipe/two.json" to "", "data/a/recipes/three.json" to "", "data/b/recipe/four.json" to "", "over/data/a/recipe/five.json" to "", "data/a/recipe/Six.json" to ""))
        var scans = 0
        val zip = object : ZipFile(file.toFile()) {
            override fun entries() = super.entries().also { scans++ }
        }
        ZipPackResources(zip, type = PackType.DATA).use { pack ->
            repeat(3) {
                assertEquals(setOf("recipe/x/one.json", "recipe/two.json"), pack.list("a", "recipe").toSet())
                assertEquals(setOf("recipe/x/one.json", "recipe/two.json", "recipes/three.json"), pack.list("a", "").toSet())
                assertEquals(listOf("recipe/four.json"), pack.list("b", "recipe"))
                assertEquals(emptyList<String>(), pack.list("b", "dimension"))
            }
            assertEquals(1, scans)
            assertEquals(listOf("recipe/five.json"), pack.overlay("over").list("a", "recipe"))
        }
    }

    @Test
    fun `assets manager exposes vanilla and pack namespaces`() {
        val vanillaDir = TestPacks.directory(Files.createDirectories(root / "vanilla"), mapOf("assets/minecraft/sounds.json" to "{}"))
        val vanilla = DirectoryAssetsManager(vanillaDir)
        val custom = Pack("custom", "custom", PackSource.FOLDER, false, PackPosition.TOP, false, null, PackMetadata.read(TestPacks.meta().toByteArray())!!) { pack("custom", "custom/sounds.json") }
        val manager = PackStackAssetsManager(vanilla, listOf(PackSources.vanilla { AssetsManagerPackResources(vanilla) }, custom))
        manager.load()
        assertEquals(setOf("minecraft", "custom"), manager.namespaces)
        manager.unload()
    }
}
