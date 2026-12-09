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

package org.libreblock.assets

import org.junit.jupiter.api.Test
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePack
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePackType
import org.libreblock.data.registries.identified.ResourceLocation
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals

class AssetsLoaderTest {

    private fun createPack(root: Path, name: String): ResourcePack {
        val directory = root.resolve(name)
        val asset = directory.resolve("assets/minecraft/test.txt")
        Files.createDirectories(asset.parent)
        Files.writeString(asset, name)
        return ResourcePack(ResourcePackType.DIRECTORY, directory.toString())
    }

    private fun read(packs: List<ResourcePack>, vanilla: ResourcePack): String {
        val manager = PriorityAssetsManager()
        for (pack in packs) {
            manager += pack.type.creator(pack)
        }
        manager += vanilla.type.creator(vanilla)
        manager.load()
        return manager[ResourceLocation("minecraft", "test.txt")].readBytes().decodeToString()
    }

    @Test
    fun `default pack is below user packs and above vanilla`() {
        val root = Files.createTempDirectory("libreblock-pack-order")
        try {
            val user = createPack(root, "user")
            val default = createPack(root, "default")
            val vanilla = createPack(root, "vanilla")

            assertEquals(listOf(user, default), orderedResourcePacks(listOf(user), default))
            assertEquals("user", read(orderedResourcePacks(listOf(user), default), vanilla))
            assertEquals("default", read(orderedResourcePacks(emptyList(), default), vanilla))
            assertEquals("vanilla", read(orderedResourcePacks(emptyList(), null), vanilla))
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
