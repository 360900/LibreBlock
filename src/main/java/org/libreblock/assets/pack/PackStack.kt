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

package org.libreblock.assets.pack

import org.libreblock.assets.pack.server.OldPackResources
import org.libreblock.data.registries.identified.ResourceLocation
import java.util.TreeMap

class StackedPack(val resources: PackResources, val filter: ResourceFilter? = null, val knownNamespace: String? = null) {
    internal fun isPaletteAlias(path: ResourceLocation) = (resources as? OldPackResources)?.isPaletteAlias(path.namespace, path.path) == true
}

class PackResource(val pack: StackedPack, val location: ResourceLocation, private val metadataSource: StackedPack?, private val data: (() -> ByteArray)? = null) {
    fun read(): ByteArray = data?.invoke() ?: pack.resources.read(location.namespace, location.path) ?: throw java.io.FileNotFoundException(location.toString())
    fun metadata(): ByteArray? = metadataSource?.resources?.read(location.namespace, location.path + METADATA)

    companion object {
        const val METADATA = ".mcmeta"
    }
}

/** The lookup over the selected packs, given bottom to top */
class PackStack(val packs: List<StackedPack>) {
    private class Layer(val pack: StackedPack?, val filter: ResourceFilter?) {
        fun has(location: ResourceLocation) = pack?.resources?.has(location.namespace, location.path) == true
        fun covers(path: String) = filter?.coversPath(path) == true
    }

    private val layers = HashMap<String, List<Layer>>()

    private fun layers(namespace: String): List<Layer> = synchronized(layers) {
        layers.getOrPut(namespace) {
            packs.mapNotNull { pack ->
                val filter = pack.filter?.takeIf { it.coversNamespace(namespace) }
                when {
                    pack.resources.provides(namespace) -> Layer(pack, filter)
                    filter != null -> Layer(null, filter)
                    else -> null
                }
            }
        }
    }

    val namespaces: Set<String>? get() = packs.fold(LinkedHashSet<String>()) { result, pack -> result.apply { addAll(pack.resources.namespaces ?: return null) } }

    private fun metadataSource(layers: List<Layer>, from: Int, to: Int, location: ResourceLocation): StackedPack? {
        val meta = ResourceLocation(location.namespace, location.path + PackResource.METADATA)
        for (index in from downTo to) {
            val layer = layers[index]
            if (layer.has(meta)) return layer.pack
            if (layer.covers(meta.path)) return null
        }
        return null
    }

    fun find(location: ResourceLocation): PackResource? {
        val layers = layers(location.namespace)
        fun resource(index: Int) = PackResource(layers[index].pack!!, location, metadataSource(layers, layers.lastIndex, index, location))
        var alias = -1
        for (index in layers.indices.reversed()) {
            val layer = layers[index]
            if (layer.has(location)) {
                if (!layer.pack!!.isPaletteAlias(location)) return resource(index)
                if (alias < 0) alias = index
            }
            if (layer.covers(location.path)) break
        }
        return if (alias >= 0) resource(alias) else null
    }

    /** Packs that may hold a copy of [location], bottom to top, without reading; respects filters. */
    fun stackedPacks(location: ResourceLocation): List<StackedPack> {
        val layers = layers(location.namespace)
        val result = ArrayList<StackedPack>()
        for (index in layers.indices.reversed()) {
            val layer = layers[index]
            layer.pack?.let(result::add)
            if (layer.covers(location.path)) break
        }
        result.reverse()
        return result
    }

    /** Every copy, bottom to top */
    fun stack(location: ResourceLocation): List<PackResource> {
        val layers = layers(location.namespace)
        val result = ArrayList<PackResource>()
        val meta = location.path + PackResource.METADATA
        var metaHidden = false
        for (index in layers.indices.reversed()) {
            val layer = layers[index]
            if (layer.has(location)) {
                val pack = layer.pack!!
                val metadata = if (!metaHidden && pack.resources.has(location.namespace, meta)) pack else null
                for (data in pack.resources.readAll(location.namespace, location.path).asReversed()) result += PackResource(pack, location, metadata) { data }
            }
            if (layer.covers(meta)) metaHidden = true
            if (layer.covers(location.path)) break
        }
        result.reverse()
        return result
    }

    fun list(namespace: String, directory: String, predicate: (String) -> Boolean = { true }): Map<ResourceLocation, PackResource> {
        val files = HashMap<String, Pair<Int, StackedPack>>()
        val metadata = HashMap<String, Pair<Int, StackedPack>>()
        val layers = layers(namespace)
        for ((index, layer) in layers.withIndex()) {
            layer.filter?.let { filter ->
                files.keys.removeIf { filter.coversPath(it) }
                metadata.keys.removeIf { filter.coversPath(it) }
            }
            val pack = layer.pack ?: continue
            for (path in pack.resources.list(namespace, directory)) {
                if (path.endsWith(PackResource.METADATA)) {
                    if (predicate(path.removeSuffix(PackResource.METADATA))) metadata[path] = Pair(index, pack)
                } else if (predicate(path)) {
                    files[path] = Pair(index, pack)
                }
            }
        }
        val result = TreeMap<ResourceLocation, PackResource>(compareBy({ it.namespace }, { it.path }))
        for ((path, file) in files) {
            val meta = metadata[path + PackResource.METADATA]?.takeIf { it.first >= file.first }?.second
            val location = ResourceLocation(namespace, path)
            result[location] = PackResource(file.second, location, meta)
        }
        return result
    }

    fun listStacks(namespace: String, directory: String, predicate: (String) -> Boolean = { true }): Map<ResourceLocation, List<PackResource>> {
        class Copy(val pack: StackedPack, var metadata: StackedPack?)
        val files = HashMap<String, MutableList<Copy>>()
        val layers = layers(namespace)
        for (layer in layers) {
            layer.filter?.let { filter ->
                for ((path, copies) in files) {
                    if (filter.coversPath(path)) copies.clear()
                    if (filter.coversPath(path + PackResource.METADATA)) copies.forEach { it.metadata = null }
                }
            }
            val pack = layer.pack ?: continue
            val listed = pack.resources.list(namespace, directory).toSet()
            for (path in listed) {
                if (path.endsWith(PackResource.METADATA) || !predicate(path)) continue
                files.getOrPut(path) { mutableListOf() } += Copy(pack, if (path + PackResource.METADATA in listed) pack else null)
            }
        }
        val result = TreeMap<ResourceLocation, List<PackResource>>(compareBy({ it.namespace }, { it.path }))
        for ((path, copies) in files) {
            if (copies.isEmpty()) continue
            val location = ResourceLocation(namespace, path)
            result[location] = copies.map { PackResource(it.pack, location, it.metadata) }
        }
        return result
    }

    fun close() {
        for (pack in packs) pack.resources.close()
    }
}
