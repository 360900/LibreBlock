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

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

/** The selected packs over the vanilla assets ([vanilla] is the `vanilla` pack) */
class PackStackAssetsManager(
    val vanilla: AssetsManager,
    packs: List<Pack>,
) : AssetsManager {
    private val vanillaResources = AssetsManagerPackResources(vanilla)

    @Volatile
    var packs: List<Pack> = packs
        private set

    @Volatile
    var stack: PackStack = PackStack(emptyList())
        private set

    @Volatile
    var languages: Map<String, LanguageInfo> = PackLanguages.DEFAULT
        private set

    override val loaded get() = vanilla.loaded && stack.packs.isNotEmpty()

    override val image get() = vanilla.image
    override val properties get() = vanilla.properties
    override val namespaces: Set<String>
        get() = if (stack.packs.isEmpty()) vanilla.namespaces else stack.packs.flatMapTo(LinkedHashSet()) { (it.resources as? AssetsManagerPackResources)?.manager?.namespaces ?: it.resources.namespaces ?: emptySet() }

    private fun open(packs: List<Pack>): PackStack {
        val opened = ArrayList<StackedPack>()
        try {
            for (pack in packs) {
                val resources = if (pack.id == PackSources.VANILLA) vanillaResources else pack.open()
                opened += StackedPack(resources, pack.metadata.filter, pack.known?.namespace)
            }
        } catch (error: Throwable) {
            for (stacked in opened) if (stacked.resources !== vanillaResources) stacked.resources.close()
            throw error
        }
        return PackStack(opened)
    }

    /** Opens [packs] (bottom to top) and replaces the lookup, closing the previous one */
    @Synchronized
    fun reload(packs: List<Pack>) {
        val next = open(packs.ifEmpty { listOf(PackSources.vanilla { vanillaResources }) })
        val previous = stack
        this.packs = packs
        stack = next
        languages = PackLanguages.collect(next.packs.map { it.resources })
        for (pack in previous.packs) if (pack.resources !== vanillaResources) pack.resources.close()
    }

    override fun load(latch: AbstractLatch?) {
        if (!vanilla.loaded) vanilla.load(latch)
        reload(packs)
    }

    override fun unload() {
        vanilla.unload()
        for (pack in stack.packs) if (pack.resources !== vanillaResources) pack.resources.close()
        stack = PackStack(emptyList())
    }

    override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException("Can not find asset $path")

    override fun getOrNull(path: ResourceLocation): InputStream? = try {
        stack.find(path)?.read()?.let { ByteArrayInputStream(it) }
    } catch (error: Exception) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read $path: $error" }
        null
    }

    override fun getAll(path: ResourceLocation, list: MutableList<InputStream>) {
        for (resource in stack.stack(path).asReversed()) list += ByteArrayInputStream(resource.read())
    }

    override fun list(directory: String) = namespaces.flatMapTo(HashSet()) { stack.list(it, directory).keys }

    override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (stack.find(path) != null) this else null

    /** One layer per selected pack, the top pack first; the vanilla pack contributes its own layers */
    override fun layers(): List<AssetsManager> = stack.packs.asReversed().flatMap { if (it.resources === vanillaResources) vanilla.layers() else listOf(PackLayer(it)) }

    override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> {
        val result = linkedSetOf<ResourceLocation>()
        for (layer in layers().asReversed()) {
            result.removeIf { layer.blocksLower(it) }
            result += layer.listAssets(prefix, suffix)
        }
        return result
    }

    fun metadata(path: ResourceLocation): ByteArray? = stack.find(path)?.metadata()

    private class PackLayer(private val pack: StackedPack) : AssetsManager {
        private val resources get() = pack.resources
        override val loaded get() = true
        override val builtin get() = false
        override val namespaces get() = resources.namespaces ?: emptySet()

        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit

        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException("Can not find asset $path")

        override fun getOrNull(path: ResourceLocation): InputStream? = try {
            if (resources.provides(path.namespace)) resources.read(path.namespace, path.path)?.let { ByteArrayInputStream(it) } else null
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read $path from ${resources.name}: $error" }
            null
        }

        override fun getAssetsManager(path: ResourceLocation) = if (resources.provides(path.namespace) && resources.has(path.namespace, path.path)) this else null

        override fun list(directory: String) = namespaces.flatMapTo(HashSet()) { namespace -> resources.list(namespace, directory).map { ResourceLocation(namespace, it) } }

        override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> {
            val directory = prefix.substringBeforeLast('/', "")
            val result = linkedSetOf<ResourceLocation>()
            for (namespace in namespaces) {
                for (path in resources.list(namespace, directory)) {
                    if (path.startsWith(prefix) && path.endsWith(suffix)) result += ResourceLocation(namespace, path)
                }
            }
            return result
        }

        override fun blocksLower(path: ResourceLocation) = pack.filter?.let { it.coversNamespace(path.namespace) && it.coversPath(path.path) } ?: false
    }
}
