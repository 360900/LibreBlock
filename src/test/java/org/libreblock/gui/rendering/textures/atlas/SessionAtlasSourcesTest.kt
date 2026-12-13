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

package org.libreblock.gui.rendering.textures.atlas

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.directory.DirectoryAssetsManager
import org.libreblock.assets.file.ZipAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.*
import org.libreblock.assets.pack.server.ServerPackEntry
import org.libreblock.assets.pack.server.ServerPackSource
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Atlases built from the resource packs of a play session (rules 3, 7, 13 and 42; data/resource-packs rule 29). */
class SessionAtlasSourcesTest {
    private val root: Path = Files.createTempDirectory("libreblock-session-atlas")

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    private fun png(argb: Int) = encodePng(16, 16) { _, _ -> argb }

    private fun vanilla() = InMemoryPack().apply {
        put(minecraft("textures/block/stone.png"), png(0xFF7F7F7F.toInt()))
        put(minecraft("textures/block/dirt.png"), png(0xFF866043.toInt()))
        put(minecraft("textures/item/diamond.png"), png(0xFF4AEDD9.toInt()))
        put(minecraft("textures/entity/bell/bell_body.png"), png(0xFFFFD700.toInt()))
    }

    private fun session(vararg packs: Pack, defaults: List<AssetsManager> = emptyList()): SessionAssetsManager {
        val vanilla = PriorityAssetsManager(*defaults.toTypedArray(), vanilla())
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
        assets += PackStackAssetsManager(vanilla, listOf(PackSources.vanilla { AssetsManagerPackResources(vanilla) }, *packs)).apply { load() }
        return assets
    }

    private fun build(assets: SessionAssetsManager) = TextureAtlasRegistry.build(assets, 4, TextureFiltering.NONE, 2, 16384)

    private fun userPack(): Pack {
        val dir = Files.createDirectories(root.resolve("user"))
        Files.writeString(dir.resolve("pack.mcmeta"), TestPacks.meta(extra = """, "filter": {"block": [{"namespace": "minecraft", "path": "textures/block/dirt"}]}"""))
        for ((path, data) in mapOf(
            "assets/minecraft/textures/block/stone.png" to encodePng(16, 32) { _, _ -> 0xFF102030.toInt() },
            "assets/minecraft/textures/block/stone.png.mcmeta" to """{"animation":{}}""".toByteArray(),
            "assets/custom/textures/block/thing.png" to png(0xFFFF0000.toInt()),
        )) {
            val file = dir.resolve(path)
            Files.createDirectories(file.parent)
            Files.write(file, data)
        }
        val metadata = PackMetadata.read(Files.readAllBytes(dir.resolve("pack.mcmeta")))!!
        return Pack("user", "user", PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata) { DirectoryPackResources(dir, "user") }
    }

    private fun invalidFiles(name: String, argb: Int) = mapOf(
        "assets/minecraft/textures/block/copper colour changes.png" to png(0xFF00FF00.toInt()),
        "assets/minecraft/textures/block/Copper.png" to png(0xFF00FF00.toInt()),
        "assets/minecraft/textures/item/Diamond.png" to png(0xFF00FF00.toInt()),
        "assets/minecraft/textures/block/$name.png" to png(argb),
    )

    private fun unpacked(name: String, argb: Int): Path {
        val dir = Files.createDirectories(root.resolve(name))
        Files.writeString(dir.resolve("pack.mcmeta"), TestPacks.META)
        for ((path, data) in invalidFiles(name, argb)) {
            val file = dir.resolve(path)
            Files.createDirectories(file.parent)
            Files.write(file, data)
        }
        return dir
    }

    private fun zipped(name: String, argb: Int): Path {
        val file = root.resolve("$name.zip")
        ZipOutputStream(Files.newOutputStream(file)).use { zip ->
            for ((path, data) in invalidFiles(name, argb) + ("pack.mcmeta" to TestPacks.META.toByteArray())) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return file
    }

    private fun selected(name: String, file: Path) = Pack(name, name, PackSource.FOLDER, false, PackPosition.TOP, false, null, PackMetadata.read(TestPacks.META.toByteArray())!!) { PackResourcesOpener.open(file, null) }

    private fun assertValidSprites(registry: TextureAtlasRegistry, vararg names: String) {
        val blocks = registry[TextureAtlasType.BLOCKS]!!
        assertTrue(minecraft("block/stone") in blocks)
        assertTrue(minecraft("block/dirt") in blocks)
        for (name in names) assertTrue(minecraft("block/$name") in blocks, name)
        assertFalse(blocks.sprites.keys.any { it.path.contains(' ') || it.path != it.path.lowercase() })
        assertNotSame(registry.missing, registry.model(minecraft("item/diamond")))
    }

    @Test
    fun `invalid file names in default packs are skipped`() {
        val registry = build(session(defaults = listOf(ZipAssetsManager(zipped("zipped", 0xFF0000FF.toInt()).toFile()), DirectoryAssetsManager(unpacked("unpacked", 0xFFFF00FF.toInt())))))
        assertValidSprites(registry, "zipped", "unpacked")
        assertEquals(0xFF0000FF.toInt(), registry[TextureAtlasType.BLOCKS]!![minecraft("block/zipped")].argb())
    }

    @Test
    fun `invalid file names in selected packs are skipped`() {
        val registry = build(session(selected("zipped", zipped("zipped", 0xFF0000FF.toInt())), selected("unpacked", unpacked("unpacked", 0xFFFF00FF.toInt()))))
        assertValidSprites(registry, "zipped", "unpacked")
        assertEquals(0xFFFF00FF.toInt(), registry[TextureAtlasType.BLOCKS]!![minecraft("block/unpacked")].argb())
    }

    private fun AtlasSprite.argb() = mipChain[0].let { (it.getA(0, 0) shl 24) or (it.getR(0, 0) shl 16) or (it.getG(0, 0) shl 8) or it.getB(0, 0) }

    /** rendering/textures 3, 6: the trailing slash fails the atlas. data/resource-packs 35, 40, 68: retry with the recovered server source. */
    @Test
    fun `recovery rebuilds the blocks atlas without the failed server pack`() {
        val pending = ServerPackEntry(UUID(0, 1), null, null).apply {
            path = TestPacks.zip(root.resolve("pending.zip"), mapOf(
                "pack.mcmeta" to TestPacks.META,
                "assets/minecraft/atlases/blocks.json" to """{"sources":[{"type":"directory","source":"block/","prefix":"block/"}]}""",
            ))
        }
        val server = ServerPackSource()
        server.packs = server.build(listOf(pending))!!
        val assets = PackStackAssetsManager(vanilla(), emptyList())
        val base = PackSources.vanilla { AssetsManagerPackResources(assets.vanilla) }
        val repository = PackRepository(listOf(PackSourceProvider { it(base) }, server))
        val attempts = mutableListOf<List<Pack>>()
        var stone: Int? = null
        val hooks = object : ReloadHooks {
            override fun apply(packs: List<Pack>) {
                attempts += packs
                assets.reload(packs)
                val type = TextureAtlasType.BLOCKS
                val atlas = BuiltTextureAtlas.build(type, assets, base = type.vanillaSources)
                stone = atlas[minecraft("block/stone")].argb()
            }

            override fun recoverServerPacks() {
                server.packs = emptyList()
            }
        }
        val failed = server.packs.single()
        try {
            PackReloads(repository, hooks).reload()
            assertEquals(listOf(listOf(base, failed), listOf(base)), attempts)
            assertEquals(0xFF7F7F7F.toInt(), stone)
        } finally {
            assets.unload()
        }
    }

    @Test
    fun `session packs fill the blocks and items atlases`() {
        val registry = build(session())
        val blocks = registry[TextureAtlasType.BLOCKS]!!
        assertTrue(minecraft("block/stone") in blocks)
        assertTrue(minecraft("block/dirt") in blocks)
        assertTrue(minecraft("entity/bell/bell_body") in blocks)
        assertEquals(0xFF7F7F7F.toInt(), blocks[minecraft("block/stone")].argb())
        val diamond = registry.model(minecraft("item/diamond"))
        assertNotNull(diamond)
        assertNotSame(registry.missing, diamond)
        assertEquals(0xFF4AEDD9.toInt(), diamond!!.argb())
        assertEquals(minecraft("block/stone"), registry[minecraft("textures/block/stone.png")]?.id)
    }

    @Test
    fun `selected packs override, filter and add namespaces`() {
        val registry = build(session(userPack()))
        val blocks = registry[TextureAtlasType.BLOCKS]!!
        assertEquals(0xFF102030.toInt(), blocks[minecraft("block/stone")].argb())
        assertEquals(2, blocks[minecraft("block/stone")].animation?.cellCount)
        assertFalse(minecraft("block/dirt") in blocks)
        assertTrue(ResourceLocation("custom", "block/thing") in blocks)
        assertNotNull(registry.model(minecraft("item/diamond")))
    }
}
