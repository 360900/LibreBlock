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

package org.libreblock.assets.minecraft.index

import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.assets.properties.version.AssetsVersionProperty
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.FileAssetsUtil
import org.libreblock.assets.util.PathUtil
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.div

/** Packs shipped in the asset store, listed by the asset index below [ROOT] */
object IndexPacks {
    const val ROOT = "minecraft/resourcepacks/"
    private const val META = "pack.mcmeta"

    sealed interface StorePack {
        /** A `.zip` pack stored as one object */
        data class Zip(val hash: String) : StorePack

        /** A folder pack, path inside the pack to object hash */
        data class Directory(val files: Map<String, String>) : StorePack
    }

    /** The packs and the root `pack.mcmeta` hash of an index */
    private class Listing(val index: String, val packs: Map<String, StorePack>, val root: String?)

    @Volatile
    private var cache: Listing? = null

    /** A file as it was when it was found whole, or written. */
    private data class Whole(val hash: String, val size: Long, val time: FileTime)

    /** The files of folder packs that need no look before they change: the packs are listed again and again. */
    private val whole = ConcurrentHashMap<Path, Whole>()

    private fun state(file: Path, hash: String) = Files.readAttributes(file, BasicFileAttributes::class.java).let { Whole(hash, it.size(), it.lastModifiedTime()) }

    private fun isWhole(file: Path, hash: String): Boolean {
        if (!Files.isRegularFile(file)) return false
        val state = state(file, hash)
        if (whole[file] == state) return true
        if (!FileAssetsUtil.matchesHash(file, hash, compress = false)) return false
        whole[file] = state
        return true
    }

    /** File name to pack of every pack directly in [ROOT] of an index's [objects]: `.zip` files and folders holding a `pack.mcmeta` */
    fun packs(objects: Map<String, Any>): Map<String, StorePack> {
        val result = TreeMap<String, StorePack>()
        val directories = TreeMap<String, MutableMap<String, String>>()
        for ((path, data) in objects) {
            if (!path.startsWith(ROOT)) continue
            val name = path.substring(ROOT.length)
            val hash = (data as Map<*, *>)["hash"].toString()
            val split = name.indexOf('/')
            if (split < 0) {
                if (name.endsWith(".zip")) result[name] = StorePack.Zip(hash)
                continue
            }
            if (split == 0) continue
            directories.getOrPut(name.substring(0, split)) { TreeMap() }[name.substring(split + 1)] = hash
        }
        for ((name, files) in directories) {
            if (META in files) result[name] = StorePack.Directory(files)
        }
        return result
    }

    /**
     * File name to file of every pack in [packs], skipping (and logging) the ones that can not be fetched.
     * [zip] gives the stored file of a `.zip` pack's hash; the files of folder packs, read by [read], are written below [directories].
     */
    fun files(packs: Map<String, StorePack>, directories: Path, zip: (String) -> Path, read: (String) -> ByteArray): Map<String, Path> {
        val result = TreeMap<String, Path>()
        for ((name, pack) in packs) {
            try {
                result[name] = when (pack) {
                    is StorePack.Zip -> zip(pack.hash)
                    is StorePack.Directory -> directory(directories / name, pack.files, read)
                }
            } catch (error: Exception) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read the asset store pack $name: $error" }
            }
        }
        return result
    }

    private fun directory(root: Path, files: Map<String, String>, read: (String) -> ByteArray): Path {
        val base = root.toAbsolutePath().normalize()
        for ((path, hash) in files) {
            val file = base.resolve(path).normalize()
            if (file == base || !file.startsWith(base)) throw IllegalArgumentException("Invalid path in pack: $path")
            if (isWhole(file, hash)) continue
            Files.createDirectories(file.parent)
            val temporary = Files.createTempFile(file.parent, file.fileName.toString(), ".tmp")
            try {
                Files.write(temporary, read(hash))
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                whole[file] = state(file, hash)
            } finally {
                Files.deleteIfExists(temporary)
            }
        }
        return base
    }

    /** The listing of the index of [property]; null without index assets, throws when the index can not be read */
    private fun listing(profile: ResourcesProfile, property: AssetsVersionProperty?): Listing? {
        if (profile.assets.disableIndexAssets || property == null) return null
        cache?.takeIf { it.index == property.indexHash }?.let { return it }
        val objects = IndexAssetsManager.objects(profile, property.indexVersion, property.indexHash)
        return Listing(property.indexHash, packs(objects), (objects[META] as? Map<*, *>)?.get("hash")?.toString()).also { cache = it }
    }

    private fun latest() = AssetsVersionProperties.latest?.let { AssetsVersionProperties[it] }

    /** The asset store's root `pack.mcmeta` for the latest assets version; null when there is none, throws when it or the index can not be read */
    fun root(profile: ResourcesProfile): ByteArray? {
        val hash = listing(profile, latest())?.root ?: return null
        IndexAssetsManager.download(profile, hash, FileAssetsTypes.GAME)
        return FileAssetsUtil.read(hash, FileAssetsTypes.GAME, verify = profile.verify)
    }

    /** File name to file of the asset store's packs for the latest assets version; empty without index assets or when the index can not be read */
    fun files(profile: ResourcesProfile): Map<String, Path> {
        val listing = try {
            listing(profile, latest())
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read the asset store's pack list: $error" }
            null
        } ?: return emptyMap()
        return files(listing.packs, AssetsOptions.path / "resourcepacks" / listing.index, zip = { hash ->
            IndexAssetsManager.download(profile, hash, FileAssetsTypes.GAME, compress = false)
            PathUtil.getAssetsPath(hash, FileAssetsTypes.GAME)
        }, read = { hash ->
            IndexAssetsManager.download(profile, hash, FileAssetsTypes.GAME)
            FileAssetsUtil.read(hash, FileAssetsTypes.GAME, verify = profile.verify)
        })
    }
}
