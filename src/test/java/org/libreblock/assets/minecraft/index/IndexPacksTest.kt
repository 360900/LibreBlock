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

package org.libreblock.assets.minecraft.index

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.minecraft.MinecraftPackFormat
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.assets.properties.version.AssetsVersionProperty
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.FileAssetsUtil
import org.libreblock.assets.util.HashTypes
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.json.Jackson
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

class IndexPacksTest {
    private lateinit var previousPath: Path
    private lateinit var root: Path

    @BeforeEach
    fun setup() {
        previousPath = AssetsOptions.path
        root = Files.createTempDirectory("libreblock-index-packs")
        AssetsOptions.path = root
    }

    @AfterEach
    fun teardown() {
        AssetsOptions.path = previousPath
        root.toFile().deleteRecursively()
    }

    @Test
    fun `the root pack mcmeta is read from the store`() {
        val meta = """{"language":{}}""".toByteArray()
        val hash = TestIndexStore.store(meta)
        val property = TestIndexStore.index(mapOf("pack.mcmeta" to mapOf("hash" to hash, "size" to meta.size)))
        assertArrayEquals(meta, TestIndexStore.latest(property) { IndexPacks.root(TestIndexStore.offline(root)) })
    }

    @Test
    fun `an index without a root pack mcmeta has none`() {
        val property = TestIndexStore.index(mapOf("minecraft/lang/en_us.json" to mapOf("hash" to "00".repeat(20), "size" to 1)))
        assertNull(TestIndexStore.latest(property) { IndexPacks.root(TestIndexStore.offline(root)) })
        assertNull(TestIndexStore.latest(property) { IndexPacks.root(ResourcesProfile().apply { assets.disableIndexAssets = true }) })
        assertNull(TestIndexStore.latest(null) { IndexPacks.root(TestIndexStore.offline(root)) })
    }

    @Test
    fun `an unreadable root pack mcmeta is a read error`() {
        val property = TestIndexStore.unreadableRoot()
        assertThrows<Exception> { TestIndexStore.latest(property) { IndexPacks.root(TestIndexStore.offline(root)) } }
    }

    @Test
    fun `an unreadable index is a read error`() {
        assertThrows<Exception> { TestIndexStore.latest(TestIndexStore.missingIndex()) { IndexPacks.root(TestIndexStore.offline(root)) } }
    }

    @Test
    fun `a resource reload restores indexed textures after the cache is deleted`() {
        val cache = root.resolve("cache")
        val origin = Files.createDirectory(root.resolve("origin"))
        AssetsOptions.path = cache
        val texture = minecraft("textures/item/reload_probe.png")
        val image = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, 0xFF286447.toInt()) }
        val png = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
        val hash = TestIndexStore.store(png)
        Files.write(origin.resolve(hash), png)
        val property = TestIndexStore.index(mapOf("minecraft/${texture.path}" to mapOf("hash" to hash, "size" to png.size)))
        Files.write(origin.resolve(property.indexHash), FileAssetsUtil.read(property.indexHash, FileAssetsTypes.GAME))
        val profile = ResourcesProfile().apply {
            source.minecraftResources = "${origin.toUri()}\${fullHash}"
            source.mojangPackages = "${origin.toUri()}\${fullHash}"
        }
        val indexed = IndexAssetsManager(profile, property.indexVersion, property.indexHash, setOf(IndexAssetsType.TEXTURES), MinecraftPackFormat.LATEST)
        val stack = PackStackAssetsManager(indexed, emptyList())
        stack.load()
        try {
            assertArrayEquals(png, stack.getOrNull(texture)?.use { it.readBytes() })
            assertTrue(cache.toFile().deleteRecursively())

            stack.reload(emptyList())

            assertArrayEquals(png, stack.getOrNull(texture)?.use { it.readBytes() })
            assertTrue(FileAssetsUtil.verify(hash, FileAssetsTypes.GAME))
            assertTrue(FileAssetsUtil.verify(property.indexHash, FileAssetsTypes.GAME))
        } finally {
            stack.unload()
        }
    }
}

/** Asset indexes written into the asset store at [AssetsOptions.path] */
object TestIndexStore {
    @Suppress("UNCHECKED_CAST")
    private val PROPERTIES = AssetsVersionProperties::class.java.getDeclaredField("PROPERTIES").apply { isAccessible = true }.get(AssetsVersionProperties) as MutableMap<Version, AssetsVersionProperty>

    /** Runs [block] with [property] as the only, so latest, assets version property (none when null) */
    fun <T> latest(property: AssetsVersionProperty?, block: () -> T): T {
        val previous = PROPERTIES.toMap()
        PROPERTIES.clear()
        property?.let { PROPERTIES[Versions.AUTOMATIC] = it }
        try {
            return block()
        } finally {
            PROPERTIES.clear()
            PROPERTIES.putAll(previous)
        }
    }

    private fun sha1(data: ByteArray) = HashTypes.SHA1.createDigest().digest(data).toHex()

    /** Stores [data] and returns its hash */
    fun store(data: ByteArray): String {
        val hash = sha1(data)
        FileAssetsUtil.download(hash, FileAssetsTypes.GAME) { ByteArrayInputStream(data) }
        return hash
    }

    /** Stores an index of [objects] */
    fun index(objects: Map<String, Any>): AssetsVersionProperty {
        val hash = store(Jackson.MAPPER.writeValueAsBytes(mapOf("objects" to objects)))
        return AssetsVersionProperty("test", hash, "", "", null, null)
    }

    /** A stored index whose root `pack.mcmeta` is not in the store */
    fun unreadableRoot() = index(mapOf("pack.mcmeta" to mapOf("hash" to sha1(System.nanoTime().toString().toByteArray()), "size" to 1)))

    /** An index that is not in the store */
    fun missingIndex() = AssetsVersionProperty("test", sha1(System.nanoTime().toString().toByteArray()), "", "", null, null)

    /** A profile whose downloads all fail, below [root] */
    fun offline(root: Path) = ResourcesProfile().apply {
        val missing = root.resolve("offline").toUri().toString()
        source.minecraftResources = "$missing/\${fullHash}"
        source.mojangPackages = "$missing/\${fullHash}"
    }
}
