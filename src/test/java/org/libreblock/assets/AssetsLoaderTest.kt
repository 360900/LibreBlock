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

import kotlin.test.assertNull
import kotlin.test.assertIs
import org.libreblock.assets.properties.version.AssetsVersionProperty
import org.junit.jupiter.api.Test
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePack
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePackType
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.versions.Versions
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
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
    fun `the assets of the first window need no network`() {
        val root = Files.createTempDirectory("libreblock-first-window")
        val previous = ProxySelector.getDefault()
        val path = AssetsOptions.path
        val asked = ArrayList<URI>()
        ProxySelector.setDefault(object : ProxySelector() {
            override fun select(uri: URI): List<Proxy> {
                asked += uri
                throw IllegalArgumentException("No network")
            }
            override fun connectFailed(uri: URI, address: SocketAddress, exception: IOException) = Unit
        })
        AssetsOptions.path = root
        try {
            AssetsLoader.createIntegrated(ResourcesProfile(), Versions.AUTOMATIC)
            assertEquals(emptyList(), asked)
        } finally {
            ProxySelector.setDefault(previous)
            AssetsOptions.path = path
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `assets that could not be downloaded are reported`() {
        val root = Files.createTempDirectory("libreblock-missing-assets")
        val previous = AssetsOptions.path
        AssetsOptions.path = root
        try {
            val profile = ResourcesProfile()
            profile.assets.defaultResourcePack = false
            profile.assets.defaultSounds = false
            profile.assets.disableIndexAssets = true
            profile.source.pistonObjects = "http://127.0.0.1:1/\${fullHash}/\${filename}"
            val property = AssetsVersionProperty("1", "0".repeat(40), "1".repeat(40), "2".repeat(40), 1000, null)
            val missing = AssetsLoader.create(profile, Versions.AUTOMATIC, property, packs = emptyList())
            missing.packs!!.vanilla.load()
            assertIs<IOException>(missing.missing)

            profile.assets.disableJarAssets = true
            val complete = AssetsLoader.create(profile, Versions.AUTOMATIC, property, packs = emptyList())
            complete.packs!!.vanilla.load()
            assertNull(complete.missing)
        } finally {
            AssetsOptions.path = previous
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun `legacy sign and bed overrides require the legacy textures`() {
        val profile = ResourcesProfile().apply {
            assets.disableJarAssets = true
            assets.disableIndexAssets = true
            assets.defaultResourcePack = false
            assets.defaultSounds = false
        }
        val property = AssetsVersionProperty("test", "", "", "", null, null)
        val assets = AssetsLoader.create(profile, Versions.AUTOMATIC, property, packs = emptyList())
        assets.load()
        try {
            for (block in listOf("oak_sign", "white_bed")) {
                assertNull(assets.getAssetsManager(ResourceLocation("minecraft", "blockstates/$block.json")))
            }
        } finally {
            assets.unload()
        }
    }

    @Test
    fun `default pack is below user packs and above vanilla`() {
        val root = Files.createTempDirectory("libreblock-pack-order")
        try {
            val user = createPack(root, "user")
            val default = createPack(root, "default")
            val vanilla = createPack(root, "vanilla")

            assertEquals("user", read(orderedResourcePacks(listOf(user), default.type.creator(default), null), vanilla))
            assertEquals("default", read(orderedResourcePacks(emptyList(), default.type.creator(default), null), vanilla))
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

            assertEquals("user", read(orderedResourcePacks(listOf(user), default.type.creator(default), soundsManager, defaultsManager), vanilla))
            assertEquals("defaults", read(orderedResourcePacks(emptyList(), default.type.creator(default), soundsManager, defaultsManager), vanilla))
            assertEquals("default", read(orderedResourcePacks(emptyList(), default.type.creator(default), soundsManager, null), vanilla))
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

            assertEquals("user", read(orderedResourcePacks(listOf(user), default.type.creator(default), soundsManager), vanilla))
            assertEquals("default", read(orderedResourcePacks(emptyList(), default.type.creator(default), soundsManager), vanilla))
            assertEquals("sounds", read(orderedResourcePacks(emptyList(), null, soundsManager), vanilla))
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
