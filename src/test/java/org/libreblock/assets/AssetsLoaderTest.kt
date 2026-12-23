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

    private fun read(managers: List<AssetsManager>, vanilla: ResourcePack): String {
        val manager = PriorityAssetsManager()
        for (pack in managers) {
            manager += pack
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

            assertEquals("user", read(orderedResourcePacks(listOf(user), default, null), vanilla))
            assertEquals("default", read(orderedResourcePacks(emptyList(), default, null), vanilla))
            assertEquals("vanilla", read(orderedResourcePacks(emptyList(), null, null), vanilla))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `defaults are below user packs and above default and sounds`() {
        val root = Files.createTempDirectory("libreblock-defaults-order")
        try {
            val user = createPack(root, "user")
            val defaults = createPack(root, "defaults")
            val default = createPack(root, "default")
            val sounds = createPack(root, "sounds")
            val vanilla = createPack(root, "vanilla")
            val defaultsManager = defaults.type.creator(defaults)
            val soundsManager = sounds.type.creator(sounds)

            assertEquals("user", read(orderedResourcePacks(listOf(user), default, soundsManager, defaultsManager), vanilla))
            assertEquals("defaults", read(orderedResourcePacks(emptyList(), default, soundsManager, defaultsManager), vanilla))
            assertEquals("default", read(orderedResourcePacks(emptyList(), default, soundsManager, null), vanilla))
            assertEquals("sounds", read(orderedResourcePacks(emptyList(), null, soundsManager, null), vanilla))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `sounds are below user and default packs and above vanilla`() {
        val root = Files.createTempDirectory("libreblock-sounds-order")
        try {
            val user = createPack(root, "user")
            val default = createPack(root, "default")
            val sounds = createPack(root, "sounds")
            val vanilla = createPack(root, "vanilla")
            val soundsManager = sounds.type.creator(sounds)

            assertEquals("user", read(orderedResourcePacks(listOf(user), default, soundsManager), vanilla))
            assertEquals("default", read(orderedResourcePacks(emptyList(), default, soundsManager), vanilla))
            assertEquals("sounds", read(orderedResourcePacks(emptyList(), null, soundsManager), vanilla))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `fonts of the default pack do not replace the sheets of lower definitions`() {
        val root = Files.createTempDirectory("libreblock-pack-fonts")
        try {
            fun pack(name: String): ResourcePack {
                for (path in listOf("font/include/default.json", "textures/font/nonlatin_european.png", "textures/block/stone.png")) {
                    val asset = root.resolve(name).resolve("assets/minecraft").resolve(path)
                    Files.createDirectories(asset.parent)
                    Files.writeString(asset, name)
                }
                return createPack(root, name)
            }

            val default = pack("default")
            val vanilla = pack("vanilla")
            val manager = PriorityAssetsManager()
            for (assets in orderedResourcePacks(emptyList(), default, null)) manager += assets
            manager += vanilla.type.creator(vanilla)
            manager.load()

            fun read(path: String) = manager.getAll(ResourceLocation("minecraft", path)).map { it.readBytes().decodeToString() }
            assertEquals(listOf("vanilla"), read("font/include/default.json"))
            assertEquals(listOf("vanilla"), read("textures/font/nonlatin_european.png"))
            assertEquals(listOf("default", "vanilla"), read("textures/block/stone.png"))
            assertEquals("vanilla", manager[ResourceLocation("minecraft", "textures/font/nonlatin_european.png")].readBytes().decodeToString())
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
