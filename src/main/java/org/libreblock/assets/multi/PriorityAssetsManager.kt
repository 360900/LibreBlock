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

package org.libreblock.assets.multi

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.Cleanup
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * A set of assets managers (sorted)
 */
open class PriorityAssetsManager(
    vararg managers: AssetsManager,
) : MultiAssetsManager {
    private val managers: MutableSet<AssetsManager> = mutableSetOf()
    private val optional: MutableSet<AssetsManager> = mutableSetOf()
    override val namespaces: Set<String> get() = managers.flatMapTo(HashSet()) { it.namespaces }
    override val loaded: Boolean
        get() {
            if (managers.isEmpty()) return false
            for (manager in managers) {
                if (!manager.loaded) {
                    return false
                }
            }
            return true
        }

    init {
        for (manager in managers) {
            add(manager)
        }
    }

    override fun unload() {
        val cleanup = Cleanup()
        val previous = managers.toList()
        this.managers.clear()
        for (manager in previous) cleanup.step { manager.unload() }
        cleanup.finish()
    }

    fun add(manager: AssetsManager) {
        this.managers += manager
    }

    operator fun plusAssign(manager: AssetsManager) = add(manager)

    /** A source the client works without: when it can not be loaded it is left out. */
    fun addOptional(manager: AssetsManager) {
        optional += manager
        add(manager)
    }

    override fun get(path: ResourceLocation): InputStream {
        return getOrNull(path) ?: throw FileNotFoundException("Can not find asset $path")
    }

    override fun getOrNull(path: ResourceLocation): InputStream? {
        for (manager in managers) {
            return manager.getOrNull(path) ?: continue
        }
        return null
    }

    override fun getAll(path: ResourceLocation, list: MutableList<InputStream>) {
        for (manager in managers) {
            manager.getAll(path, list)
        }
    }

    override fun packs() = managers.flatMap { it.packs() }

    override fun list(directory: String) = managers.flatMapTo(HashSet()) { it.list(directory) }

    override fun load(latch: AbstractLatch?) {
        for (manager in managers.toList()) {
            if (manager.loaded) {
                continue
            }
            if (manager !in optional) {
                manager.load(latch)
                continue
            }
            try {
                manager.load(latch)
            } catch (error: Exception) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Could not load ${manager::class.simpleName}, continuing without it: $error" }
                managers -= manager
            }
        }
    }

    override fun getMetadataOrNull(path: ResourceLocation): InputStream? {
        val meta = ResourceLocation(path.namespace, path.path + ".mcmeta")
        for (manager in managers) {
            if (manager.getAssetsManager(path) != null) return manager.getMetadataOrNull(path)
            return manager.getOrNull(meta) ?: continue
        }
        return null
    }

    override fun getAssetsManager(path: ResourceLocation): AssetsManager? {
        for (manager in managers) {
            return manager.getAssetsManager(path) ?: continue
        }

        return null
    }

    override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> = useLayers { layers ->
        val result = linkedSetOf<ResourceLocation>()
        for (layer in layers.asReversed()) {
            result.removeIf { layer.blocksLower(it) }
            result += layer.listAssets(prefix, suffix)
        }
        result
    }

    override fun layers(): List<AssetsManager> = managers.flatMap { it.layers() }

    override fun <T> useLayers(action: (List<AssetsManager>) -> T): T {
        val snapshot = managers.toList()
        val layers = ArrayList<AssetsManager>()
        return useLayers(snapshot, 0, layers) { action(layers) }
    }

    private fun <T> useLayers(managers: List<AssetsManager>, index: Int, layers: MutableList<AssetsManager>, action: () -> T): T {
        if (index == managers.size) return action()
        return managers[index].useLayers { child ->
            val start = layers.size
            layers += child
            try {
                useLayers(managers, index + 1, layers, action)
            } finally {
                while (layers.size > start) layers.removeAt(layers.lastIndex)
            }
        }
    }
}
