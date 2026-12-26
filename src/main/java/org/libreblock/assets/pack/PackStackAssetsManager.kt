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
import org.libreblock.assets.minecraft.index.IndexAssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.util.Cleanup
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/**
 * The selected packs over the vanilla assets ([vanilla] is the `vanilla` pack).
 * [plainBase] is [vanilla] without the default pack; its layers are loaded and unloaded by [vanilla].
 * With [skipUnreadable] an ordinary load goes on without local packs that can not be opened.
 */
class PackStackAssetsManager(
    val vanilla: AssetsManager,
    packs: List<Pack>,
    private val plainBase: AssetsManager? = null,
    private val skipUnreadable: Boolean = false,
) : AssetsManager {
    private val vanillaResources = AssetsManagerPackResources(vanilla)
    private val plainResources = plainBase?.let { AssetsManagerPackResources(it) }
    private val lock = Any()

    /** Counts its holders under [lock]; [close] runs once the last one releases. */
    private class Lease(var holders: Int, private val close: () -> Unit) {
        fun release() {
            if (--holders == 0) close()
        }
    }

    private inner class Snapshot(val stack: PackStack, val packs: List<Pack>, val languages: Map<String, LanguageInfo>, val plain: PackStack? = null, val lease: Lease = Lease(1) {}) {
        /** The definitions and textures the packs over the base have or hide with their filter, listed once. */
        val replacements: Set<ResourceLocation> by lazy {
            val files = HashSet<ResourceLocation>()
            for (pack in stack.packs.drop(stack.packs.indexOfFirst { it.resources === vanillaResources } + 1)) {
                pack.filter?.let { filter ->
                    for (directory in REPLACEABLE) vanilla.list(directory).filterTo(files) { filter.coversNamespace(it.namespace) && filter.coversPath(it.path) }
                }
                for (namespace in pack.resources.namespaces ?: continue) for (directory in REPLACEABLE) {
                    pack.resources.list(namespace, directory).mapTo(files) { ResourceLocation(namespace, it) }
                }
            }
            files
        }
    }

    // Bumped by every load, reload and unload; an open started under an older value never publishes.
    private var generation = 0L
    private var unloaded = false

    /** Held from [load] to [unload], by each snapshot over it and by a running [load]; the last release unloads [vanilla] unless loaded again. */
    private var base: Lease? = null

    @Volatile
    private var published = Snapshot(PackStack(emptyList()), packs, PackLanguages.DEFAULT)

    val packs: List<Pack> get() = published.packs
    val languages: Map<String, LanguageInfo> get() = published.languages

    /** Identity of the published stack; changes on every reload and unload. */
    val revision: Any get() = published

    override val loaded get() = vanilla.loaded && published.stack.packs.isNotEmpty()

    override val image get() = vanilla.image
    override val properties get() = vanilla.properties
    override val namespaces: Set<String> get() = useStack { namespaces(it) }

    private fun namespaces(stack: PackStack): Set<String> =
        if (stack.packs.isEmpty()) vanilla.namespaces else stack.packs.flatMapTo(LinkedHashSet()) { (it.resources as? AssetsManagerPackResources)?.manager?.namespaces ?: it.resources.namespaces ?: emptySet() }

    /** Keeps the published stack open while [action] runs; a later reload or unload closes it afterwards. */
    fun <T> useStack(action: (PackStack) -> T): T = useSnapshot { action(it.stack) }

    private fun <T> useSnapshot(action: (Snapshot) -> T): T {
        val snapshot = synchronized(lock) { published.also { it.lease.holders++ } }
        try {
            return action(snapshot)
        } finally {
            try {
                synchronized(lock) { snapshot.lease.release() }
            } catch (error: Throwable) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not close pack stack resources: $error" }
            }
        }
    }

    override fun <T> useLayers(action: (List<AssetsManager>) -> T): T = useStack { stack ->
        vanilla.useLayers { base -> action(stack.packs.asReversed().flatMap { if (it.resources === vanillaResources) base else listOf(PackLayer(it)) }) }
    }

    private fun close(packs: List<StackedPack>, cause: Throwable? = null, base: Lease? = null) {
        val cleanup = Cleanup(cause)
        for (pack in packs) if (pack.resources !== vanillaResources) cleanup.step { pack.resources.close() }
        if (base != null) cleanup.step { base.release() }
        cleanup.finish()
    }

    private fun discard(packs: List<StackedPack>) = try {
        close(packs)
    } catch (error: Throwable) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not close discarded pack resources: $error" }
    }

    private fun isCurrent(token: Long): Boolean {
        if (Thread.interrupted()) throw InterruptedException()
        return synchronized(lock) { generation == token }
    }

    /** Opens [packs] bottom to top; null if superseded or, at [startup], an optional local pack is missing. */
    private fun open(packs: List<Pack>, token: Long, startup: Boolean, skip: Boolean): List<StackedPack>? {
        val opened = ArrayList<StackedPack>()
        var skipped = 0
        try {
            for (pack in packs) {
                if (!isCurrent(token)) break
                val resources = if (pack.id == PackSources.VANILLA) vanillaResources else try {
                    pack.open()
                } catch (error: IOException) {
                    if ((!startup && !skip) || pack.source != PackSource.FOLDER || pack.required || packs.size < 2 || !vanilla.loaded) throw error
                    Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Could not open selected pack ${pack.id}: $error" }
                    if (startup) break
                    skipped++
                    continue
                }
                opened += StackedPack(resources, pack.metadata.filter, pack.known?.namespace)
            }
            if (opened.size + skipped == packs.size && isCurrent(token)) return opened
        } catch (error: Throwable) {
            close(opened, error)
        }
        discard(opened)
        return null
    }

    /** Opens and publishes [packs] unless a newer load, reload or unload started meanwhile. */
    private fun publish(packs: List<Pack>, token: Long, startup: Boolean, skip: Boolean = false): Boolean {
        val opened = open(packs.ifEmpty { listOf(PackSources.vanilla { vanillaResources }) }, token, startup, skip) ?: return false
        val languages = try {
            PackLanguages.collect(opened.map { it.resources })
        } catch (error: Throwable) {
            close(opened, error)
            throw error
        }
        synchronized(lock) {
            if (generation == token) {
                val previous = published
                val held = base?.also { it.holders++ }
                published = Snapshot(PackStack(opened), packs, languages, plainStack(opened), Lease(1) { close(opened, base = held) })
                previous.lease.release()
                return true
            }
        }
        discard(opened)
        return false
    }

    /** Opens [packs] (bottom to top) and replaces the lookup, closing the previous one */
    fun reload(packs: List<Pack>) {
        val token = synchronized(lock) {
            if (unloaded) return
            ++generation
        }
        useSnapshot { snapshot ->
            if (snapshot.stack.packs.isEmpty() || !isCurrent(token)) return@useSnapshot
            for (layer in vanilla.packs()) {
                if (layer is IndexAssetsManager && layer.loaded) layer.restoreMissing()
            }
        }
        publish(packs, token, startup = false)
    }

    /** False only for a failed optional local open. The base stays loaded for a required-only [reload]. */
    internal fun loadStartup() = load(null, startup = true)

    override fun load(latch: AbstractLatch?) {
        load(latch, startup = false)
    }

    private fun load(latch: AbstractLatch?, startup: Boolean): Boolean {
        val token: Long
        val packs: List<Pack>
        val lease = synchronized(lock) {
            unloaded = false
            token = ++generation
            packs = published.packs
            (base ?: Lease(1) { if (base == null) vanilla.unload() }.also { base = it }).also { it.holders++ }
        }
        try {
            if (!vanilla.loaded) vanilla.load(latch)
            return publish(packs, token, startup, skipUnreadable && !startup)
        } finally {
            synchronized(lock) { lease.release() }
        }
    }

    override fun unload() = synchronized(lock) {
        unloaded = true
        generation++
        val previous = published
        val held = base
        base = null
        published = Snapshot(PackStack(emptyList()), previous.packs, previous.languages)
        val cleanup = Cleanup()
        cleanup.step { previous.lease.release() }
        if (held != null) cleanup.step { held.release() }
        cleanup.finish()
    }

    override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException("Can not find asset $path")

    override fun getOrNull(path: ResourceLocation): InputStream? = useStack { read(it, path) }

    private fun read(stack: PackStack, path: ResourceLocation): InputStream? = try {
        stack.find(path)?.read()?.let { ByteArrayInputStream(it) }
    } catch (error: Exception) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read $path: $error" }
        null
    }

    override fun getAll(path: ResourceLocation, list: MutableList<InputStream>) = useStack { readAll(it, path, list) }

    private fun readAll(stack: PackStack, path: ResourceLocation, list: MutableList<InputStream>) {
        for (pack in stack.stackedPacks(path).asReversed()) {
            val copies = try {
                pack.resources.readAll(path.namespace, path.path)
            } catch (error: Exception) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read $path from ${pack.resources.name}: $error" }
                continue
            }
            for (data in copies.asReversed()) list += ByteArrayInputStream(data)
        }
    }

    override fun list(directory: String) = useStack { stack ->
        namespaces(stack).flatMapTo(HashSet()) { stack.list(it, directory).keys }
    }

    override fun getAssetsManager(path: ResourceLocation): AssetsManager? = useStack { stack ->
        if (stack.find(path) != null) this else null
    }

    override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> = useLayers { AssetsManager.listTop(it, prefix, suffix) }

    /** Whether the file [path] is the one of a selected pack and not of the base */
    fun supplies(path: ResourceLocation) = useStack { stack -> stack.find(path).let { it != null && it.pack.resources !== vanillaResources } }

    fun metadata(path: ResourceLocation): ByteArray? = useStack { stack -> stack.find(path)?.metadata() }

    private fun plainStack(packs: List<StackedPack>): PackStack? {
        val plain = plainResources ?: return null
        return PackStack(packs.map { if (it.resources === vanillaResources) StackedPack(plain, it.filter, it.knownNamespace) else it })
    }

    /** The selected packs over the base without the default pack; null without such a base. */
    val plain: PlainView? get() = if (plainBase?.loaded == true) PlainView() else null

    inner class PlainView : AssetsManager {
        private val extra = vanilla.packs() - (plainBase?.packs() ?: emptyList()).toSet()
        override val loaded get() = plainBase?.loaded == true

        /** Whether any selected pack has or hides a block state, item definition, model or texture. */
        val replacesAny get() = useSnapshot { it.replacements.isNotEmpty() }

        /** Whether a selected pack supplies [path], or its metadata, instead of the base, or hides it. */
        fun replaces(path: ResourceLocation) = useSnapshot { snapshot ->
            val metadata = ResourceLocation(path.namespace, path.path + PackResource.METADATA) in snapshot.replacements
            if (path !in snapshot.replacements && !metadata) return@useSnapshot false
            val resource = snapshot.stack.find(path) ?: return@useSnapshot path in snapshot.replacements
            resource.pack.resources !== vanillaResources || metadata
        }

        /** Whether a selected pack supplies the file [path] itself. */
        fun supplies(path: ResourceLocation) = useSnapshot { snapshot -> path in snapshot.replacements && snapshot.stack.find(path).let { it != null && it.pack.resources !== vanillaResources } }

        /** Whether the default pack has a [path] of its own; all other files are the same with and without it. */
        fun differs(path: ResourceLocation) = extra.any { path in it }

        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException("Can not find asset $path")
        override fun getOrNull(path: ResourceLocation) = useSnapshot { snapshot -> snapshot.plain?.let { read(it, path) } }
        override fun getAll(path: ResourceLocation, list: MutableList<InputStream>) = useSnapshot { snapshot -> snapshot.plain?.let { readAll(it, path, list) } ?: Unit }
        override fun getAssetsManager(path: ResourceLocation) = if (useSnapshot { it.plain?.find(path) } != null) this else null
    }

    internal class PackLayer(private val pack: StackedPack) : AssetsManager {
        private val resources get() = pack.resources
        fun isPaletteAlias(path: ResourceLocation) = pack.isPaletteAlias(path)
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

    private companion object {
        /** The directories a [PlainView] looks for replacements in. */
        val REPLACEABLE = listOf("blockstates", "items", "models", "textures")
    }
}
