/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import com.fasterxml.jackson.databind.JsonNode
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.string.StringUtil.formatPlaceholder
import de.bixilon.kutil.url.URLUtil.toURL
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.InvalidAssetException
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.pack.ListedPaths
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.FileAssetsUtil
import org.libreblock.assets.util.HashTypes
import org.libreblock.assets.util.InputStreamUtil.readTarArchive
import org.libreblock.assets.util.InputStreamUtil.readZipArchive
import org.libreblock.assets.util.PathUtil
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.versions.Version
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.kamranzafar.jtar.TarEntry
import org.kamranzafar.jtar.TarHeader
import org.kamranzafar.jtar.TarOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream


/**
 * Integrated assets-manager, that provides the assets in the minecraft.jar file
 * First downloads the original minecraft jar, then removes all unnecessary files
 * Then stores it in another archive (just done once)
 */
class JarAssetsManager(
    val jarAssetsHash: String,
    val clientJarHash: String,
    val profile: ResourcesProfile,
    val version: Version,
    val expectedTarBytes: Int = DEFAULT_TAR_BYTES,
    private val progress: AssetsProgress? = null,
) : MinecraftAssetsManager {
    override var loaded: Boolean = false
        private set
    private var assets: MutableMap<String, ByteArray> = mutableMapOf()
    private val listed = ListedPaths("client jar $version")
    override val properties = AssetsManagerProperties(PackProperties(format = version.packFormat))


    private fun tryLoadAssets(): Boolean {
        val assets = FileAssetsUtil.readOrNull(jarAssetsHash, FileAssetsTypes.GAME, verify = profile.verify)?.let { ByteArrayInputStream(it).readTarArchive() } ?: return false

        for ((path, data) in assets) {
            val cut = path.removePrefix("assets/" + Namespaces.MINECRAFT + "/")
            if (!VanillaBrandingAssets.isBlocked(cut)) {
                this.assets[cut] = data
            }
        }
        loaded = true

        return true
    }

    private fun readClientJar(): Map<String, ByteArray> {
        val clientJar = FileAssetsUtil.readOrNull(clientJarHash, FileAssetsTypes.GAME, verify = profile.verify)?.let { ByteArrayInputStream(it).readZipArchive(filter = ::isAsset) }
        if (clientJar != null) {
            return clientJar
        }

        Log.log(LogMessageType.ASSETS, LogLevels.VERBOSE) { "Downloading minecraft jar ($clientJarHash)" }
        val downloaded = FileAssetsUtil.read(profile.source.pistonObjects.formatPlaceholder(
            "fullHash" to clientJarHash,
            "filename" to "client.jar",
        ).toURL().openStream(), FileAssetsTypes.GAME, compress = false, hash = HashTypes.SHA1)
        check(downloaded.hash == clientJarHash) { "Minecraft client.jar verification failed!" }

        return ByteArrayInputStream(downloaded.data).readZipArchive(filter = ::isAsset)
    }

    override fun load(latch: AbstractLatch?) {
        check(!loaded) { "Already loaded!" }

        progress?.addTotal(1)

        if (tryLoadAssets()) {
            progress?.step()
            return
        }

        val clientJar = readClientJar()

        val assets: MutableMap<String, ByteArray> = mutableMapOf()

        val output = ByteArrayOutputStream(expectedTarBytes)
        val tar = TarOutputStream(output)

        for ((filename, data) in clientJar) {
            if (!filename.startsWith("assets/")) {
                continue
            }
            var cutFilename = filename.removePrefix("assets/")
            val splitFilename = cutFilename.split("/", limit = 2)
            if (splitFilename[0] != Namespaces.MINECRAFT) {
                continue
            }
            cutFilename = splitFilename.getOrNull(1) ?: continue

            var outData = data
            if (cutFilename.endsWith(".json")) {
                outData = minifyJson(data)
            }

            if (!isRequired(cutFilename)) {
                continue
            }

            if (!VanillaBrandingAssets.isBlocked(cutFilename)) {
                assets[cutFilename] = outData
            }
            tar.putNextEntry(TarEntry(TarHeader.createHeader(filename, outData.size.toLong(), 0L, false, 777).apply { generalize() }))
            tar.write(outData)
            tar.flush()
        }

        tar.close()
        val tarBytes = output.toByteArray()
        val savedHash = FileAssetsUtil.save(ByteArrayInputStream(tarBytes), FileAssetsTypes.GAME)
        PathUtil.getAssetsPath(hash = clientJarHash, type = FileAssetsTypes.GAME).toFile().delete()

        if (savedHash != jarAssetsHash) {
            throw InvalidAssetException("jar_assets".toResourceLocation(), savedHash, jarAssetsHash, tarBytes.size)
        }

        this.assets = assets
        loaded = true
        progress?.step()
    }

    override fun get(path: ResourceLocation): InputStream {
        check(path.namespace == Namespaces.MINECRAFT) { "Jar Assets manager does only provides minecraft assets!" }
        if (VanillaBrandingAssets.isBlocked(path)) throw FileNotFoundException("Can not find asset: $path")
        return ByteArrayInputStream(assets[path.path] ?: throw FileNotFoundException("Can not find asset: $path"))
    }

    override fun getOrNull(path: ResourceLocation): InputStream? {
        if (path.namespace != Namespaces.MINECRAFT || VanillaBrandingAssets.isBlocked(path)) {
            return null
        }
        return ByteArrayInputStream(assets[path.path] ?: return null)
    }

    override val namespaces get() = setOf(Namespaces.MINECRAFT)

    override fun list(directory: String) = assets.keys.filter { it.startsWith("$directory/") && listed.valid(it) }.map { ResourceLocation(Namespaces.MINECRAFT, it) }

    override fun unload() {
        assets = mutableMapOf()
        loaded = false
    }

    override fun getAssetsManager(path: ResourceLocation): AssetsManager? {
        if (path.namespace != Namespaces.MINECRAFT || VanillaBrandingAssets.isBlocked(path)) {
            return null
        }
        return if (path.path in assets) this else null
    }

    override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> {
        val result = linkedSetOf<ResourceLocation>()
        for (path in assets.keys) {
            if (path.startsWith(prefix) && path.endsWith(suffix) && listed.valid(path)) {
                result += ResourceLocation(Namespaces.MINECRAFT, path)
            }
        }
        return result
    }

    companion object {
        const val DEFAULT_TAR_BYTES = 10_000_000
        private val REQUIRED_FILE_PREFIXES = arrayOf(
            "blockstates/",
            "equipment/",
            "font/",
            "items/",
            "lang/",
            "models/",
            "particles/",
            "texts/",
            "textures/",
            "recipes/",
        )

        /** Only the jar's `assets/minecraft/` entries are extracted; the rest (classes, data) is never read into memory. */
        private fun isAsset(name: String) = name.startsWith("assets/" + Namespaces.MINECRAFT + "/")

        internal fun isRequired(name: String): Boolean {
            for (prefix in REQUIRED_FILE_PREFIXES) {
                if (name.startsWith(prefix)) {
                    return true
                }
            }
            return false
        }

        private fun minifyJson(data: ByteArray): ByteArray {
            val node = Jackson.MAPPER.readValue(data, JsonNode::class.java)
            return node.toString().toByteArray()
        }

        private fun TarHeader.generalize() {
            userId = 0
            groupId = 0
            modTime = 0L
            userName = StringBuffer("nobody")
            groupName = StringBuffer("nobody")
        }
    }
}
