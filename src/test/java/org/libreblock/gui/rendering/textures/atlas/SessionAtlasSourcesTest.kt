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
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.*
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import java.nio.file.Files
import java.nio.file.Path

/** Atlases built from the resource packs of a play session (rules 3, 7, 13 and 42). */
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

    private fun session(vararg packs: Pack): SessionAssetsManager {
        val vanilla = PriorityAssetsManager(vanilla())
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

    private fun AtlasSprite.argb() = mipChain[0].let { (it.getA(0, 0) shl 24) or (it.getR(0, 0) shl 16) or (it.getG(0, 0) shl 8) or it.getB(0, 0) }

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
