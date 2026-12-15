/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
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

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.FileNotFoundException
import java.io.InputStream

interface AssetsManager {
    /**
     * The icon of the assets-manager (probably the pack.png)
     */
    val image: ByteArray?
        get() = null

    /**
     * Various properties
     */
    val properties: AssetsManagerProperties?
        get() = null

    val loaded: Boolean

    /**
     * False for packs the user added, true for the game's own and bundled packs
     */
    val builtin: Boolean
        get() = true

    /**
     * The single packs of this manager, highest priority first
     */
    fun packs(): List<AssetsManager> = listOf(this)

    /**
     * All assets in [directory] (and its sub directories) of every namespace
     */
    fun list(directory: String): Collection<ResourceLocation> = emptyList()

    /**
     * Returns the input stream of an asset or throws FileNotFoundException
     */
    @Throws(FileNotFoundException::class)
    operator fun get(path: ResourceLocation): InputStream

    /**
     * Returns the input stream of an asset or null
     */
    fun getOrNull(path: ResourceLocation): InputStream?

    fun getAllOrNull(path: ResourceLocation): List<InputStream>? {
        val list = mutableListOf<InputStream>()
        getAll(path, list)
        if (list.isEmpty()) {
            return null
        }
        return list
    }

    fun getAll(path: ResourceLocation): List<InputStream> {
        return getAllOrNull(path) ?: throw FileNotFoundException("Can not find any assets matching $path!")
    }

    fun getAll(path: ResourceLocation, list: MutableList<InputStream>) {
        list += getOrNull(path) ?: return
    }

    /**
     * Loads all assets
     */
    fun load(latch: AbstractLatch? = null)

    /**
     * Deletes all assets from memory
     */
    fun unload()

    fun getAssetsManager(path: ResourceLocation): AssetsManager?

    /** Namespaces with at least one asset, where the manager can list them. */
    val namespaces: Set<String> get() = emptySet()

    /** The `.mcmeta` of a resource */
    fun getMetadataOrNull(path: ResourceLocation): InputStream? = getOrNull(ResourceLocation(path.namespace, path.path + ".mcmeta"))
    operator fun contains(path: ResourceLocation) = getAssetsManager(path) != null

    fun listAssets(prefix: String, suffix: String = ""): Set<ResourceLocation> = emptySet()

    /** Pack layers ordered highest priority to lowest priority. */
    fun layers(): List<AssetsManager> = listOf(this)

    /** Runs [action] over [layers] while any underlying snapshot that owns them stays open. Do not retain the layers beyond [action]. */
    fun <T> useLayers(action: (List<AssetsManager>) -> T): T = action(layers())

    /** Whether this pack's filter hides [path] in lower-priority packs. */
    fun blocksLower(path: ResourceLocation): Boolean = false


    companion object {
        const val DEFAULT_ASSETS_PREFIX = "assets"
    }
}
