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

package org.libreblock.assets.minecraft.index

import de.bixilon.kutil.collections.CollectionUtil.synchronizedMapOf
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.worker.unconditional.UnconditionalTask
import de.bixilon.kutil.concurrent.worker.unconditional.UnconditionalWorker
import de.bixilon.kutil.json.JsonUtil.asJsonObject
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.primitive.LongUtil.toLong
import de.bixilon.kutil.string.StringUtil.formatPlaceholder
import de.bixilon.kutil.url.URLUtil.toURL
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.error.AssetCorruptedError
import org.libreblock.assets.error.AssetNotFoundError
import org.libreblock.assets.minecraft.MinecraftAssetsManager
import org.libreblock.assets.minecraft.VanillaBrandingAssets
import org.libreblock.assets.pack.ListedPaths
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.data.language.LanguageUtil
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.FileAssetsUtil
import org.libreblock.assets.util.FileAssetsUtil.toAssetName
import org.libreblock.assets.util.HashTypes
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Integrated assets-manager, that provides files from the minecraft assets index json
 */
class IndexAssetsManager(
    private val profile: ResourcesProfile,
    private val assetsVersion: String,
    private val indexHash: String,
    private val types: Set<IndexAssetsType>,
    packFormat: Int,
    private val progress: AssetsProgress? = null,
) : MinecraftAssetsManager {
    private val verify: Boolean = profile.verify
    private val assets: MutableMap<ResourceLocation, AssetsProperty> = synchronizedMapOf()
    private val listed = ListedPaths("asset index $assetsVersion")
    override var loaded: Boolean = false
        private set
    override val properties = AssetsManagerProperties(PackProperties(format = packFormat))

    private fun readAssetsIndex(): Map<String, Any> {
        return FileAssetsUtil.readOrNull(indexHash, FileAssetsTypes.GAME, verify = verify)?.let { ByteArrayInputStream(it).readJsonObject() } ?: downloadAssetsIndex()
    }

    private fun downloadAssetsIndex(): Map<String, Any> {
        Log.log(LogMessageType.ASSETS, LogLevels.VERBOSE) { "Downloading assets index ($indexHash)" }
        val data = FileAssetsUtil.read(profile.source.mojangPackages.formatPlaceholder(
            "fullHash" to indexHash,
            "filename" to "$assetsVersion.json",
        ).toURL().openStream(), FileAssetsTypes.GAME, hash = HashTypes.SHA1).data

        return Jackson.MAPPER.readValue(data, Jackson.JSON_MAP_TYPE)
    }

    fun verifyAsset(property: AssetsProperty) {
        if (FileAssetsUtil.verify(property.hash, type = property.type.type, lazy = !verify)) {
            return
        }
        val url = profile.source.minecraftResources.formatPlaceholder(
            "hashPrefix" to property.hash.substring(0, 2),
            "fullHash" to property.hash,
        ).toURL()

        Log.log(LogMessageType.ASSETS, LogLevels.VERBOSE) { "Downloading asset $url" }

        val hash = FileAssetsUtil.save(url.openStream(), type = property.type.type, hash = HashTypes.SHA1)
        if (hash != property.hash) {
            throw IOException("Verification of asset failed (expected=${property.hash}, hash=$hash)!")
        }
    }

    override fun load(latch: AbstractLatch?) {
        check(!loaded) { "Already loaded!" }

        var assets = readAssetsIndex()

        assets["objects"].let { assets = it.asJsonObject() }

        val worker = UnconditionalWorker(pool = DefaultIOPool)

        val hashes: MutableSet<String> = ObjectOpenHashSet()
        val toVerify: MutableList<AssetsProperty> = mutableListOf()

        for ((path, data) in assets) {
            check(data is Map<*, *>)
            val name = if (path == "pack.mcmeta") LanguageUtil.PACK_META else path.toAssetName(false) ?: continue
            if (VanillaBrandingAssets.isBlocked(name)) {
                continue
            }

            val type = IndexAssetsType.determinate(name)
            if (type == null || type !in this.types) {
                continue
            }

            val size = data["size"]?.toLong() ?: -1
            val hash = data["hash"].toString()
            val property = AssetsProperty(type, hash, size)

            this.assets[name] = property

            if (hash in hashes) {
                // sound is used multiple times
                continue
            }
            hashes += hash
            toVerify += property
        }

        progress?.addTotal(toVerify.size)
        for (property in toVerify) {
            worker += UnconditionalTask(priority = ThreadPool.Priorities.LOW) {
                verifyAsset(property) // TODO: This first verifies the asset, it will be verified another time when loading
                progress?.step()
            }
        }

        worker.work(latch)
        loaded = true
    }

    override val namespaces get() = assets.keys.mapTo(HashSet()) { it.namespace }

    override fun list(directory: String) = assets.keys.filter { it.path.startsWith("$directory/") && listed.valid(it.path) }

    override fun unload() {
        assets.clear()
        loaded = false
    }

    override fun get(path: ResourceLocation): InputStream {
        if (VanillaBrandingAssets.isBlocked(path)) throw AssetNotFoundError(path)
        val property = assets[path] ?: throw AssetNotFoundError(path)
        return FileAssetsUtil.readOrNull(property.hash, type = property.type.type, verify = verify)?.let { ByteArrayInputStream(it) } ?: throw AssetCorruptedError(path)
    }

    override fun getOrNull(path: ResourceLocation): InputStream? {
        if (VanillaBrandingAssets.isBlocked(path)) return null
        val property = assets[path] ?: return null
        return FileAssetsUtil.readOrNull(property.hash, type = property.type.type, verify = verify)?.let { ByteArrayInputStream(it) }
    }

    override fun getAssetsManager(path: ResourceLocation): AssetsManager? {
        if (VanillaBrandingAssets.isBlocked(path)) return null
        return if (path in assets) this else null
    }

    override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> {
        return assets.keys.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) && listed.valid(it.path) }
    }
}
