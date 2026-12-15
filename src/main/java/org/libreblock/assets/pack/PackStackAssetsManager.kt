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
import org.libreblock.util.Cleanup
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** The selected packs over the vanilla assets ([vanilla] is the `vanilla` pack) */
class PackStackAssetsManager(
    val vanilla: AssetsManager,
    packs: List<Pack>,
) : AssetsManager {
    private val vanillaResources = AssetsManagerPackResources(vanilla)
    private val lock = Any()
    private val baseLock = Any()

    /** Guards [generation], [unloaded], [published] and the base reference state. Opening, reading and closing resources happen outside it. */
    private var generation = 0L
    private var unloaded = false
    private var baseUsers = 0
    private var baseUnloadPending = false
    private var baseLoading = false

    @Volatile
    private var published: Snapshot = Snapshot(PackStack(emptyList()), packs, PackLanguages.DEFAULT, emptyList())

    val packs: List<Pack> get() = published.packs
    val languages: Map<String, LanguageInfo> get() = published.languages

    /** The identity of the current published stack, replaced on every reload and unload. Do not use it to retain resources. */
    internal val revision: Any get() = published

    /** Use [useStack] for reads; retained for callers that only inspect or compare the published stack identity. */
    val stack: PackStack get() = published.stack

    override val loaded get() = vanilla.loaded && published.stack.packs.isNotEmpty()

    override val image get() = vanilla.image
    override val properties get() = vanilla.properties
    override val namespaces: Set<String> get() = useStack { namespaces(it) }

    private fun namespaces(stack: PackStack): Set<String> =
        if (stack.packs.isEmpty()) vanilla.namespaces else stack.packs.flatMapTo(LinkedHashSet()) { (it.resources as? AssetsManagerPackResources)?.manager?.namespaces ?: it.resources.namespaces ?: emptySet() }

    private class Snapshot(
        val stack: PackStack,
        val packs: List<Pack>,
        val languages: Map<String, LanguageInfo>,
        private val owned: List<PackResources> = emptyList(),
        private val releaseBase: (() -> Unit)? = null,
    ) {
        private val references = AtomicInteger(1)
        private val closed = AtomicBoolean(false)

        fun retain(): Boolean {
            while (true) {
                val count = references.get()
                if (count <= 0) return false
                if (references.compareAndSet(count, count + 1)) return true
            }
        }

        fun release(): Throwable? {
            if (references.decrementAndGet() != 0) return null
            if (!closed.compareAndSet(false, true)) return null
            val cleanup = Cleanup()
            for (resource in owned) cleanup.step { resource.close() }
            releaseBase?.let { release -> cleanup.step { release() } }
            return try {
                cleanup.finish()
                null
            } catch (error: Throwable) {
                error
            }
        }
    }

    private class Opened(val stack: PackStack, val owned: List<PackResources>)

    private sealed class OpenResult {
        class Success(val opened: Opened) : OpenResult()
        object Stale : OpenResult()
        object StartupFailure : OpenResult()
    }

    private class BaseLoad(val token: Long, val requested: List<Pack>, val current: Boolean)

    private class StaleReload : Exception(null, null, false, false)

    /** Keeps the published stack open while [action] reads it, without holding [lock] across the read. */
    fun <T> useStack(action: (PackStack) -> T): T {
        val snapshot = synchronized(lock) {
            val current = published
            if (!current.retain()) throw IllegalStateException("The pack stack is already closed")
            current
        }
        try {
            return action(snapshot.stack)
        } finally {
            snapshot.release()?.let { error ->
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not close pack stack resources: $error" }
            }
        }
    }

    override fun <T> useLayers(action: (List<AssetsManager>) -> T): T =
        useStack { stack -> action(layers(stack)) }

    private fun isCurrent(token: Long): Boolean = synchronized(lock) { isCurrentLocked(token) }

    private fun isCurrentLocked(token: Long) = !unloaded && generation == token

    private fun checkOpen(token: Long) {
        if (!isCurrent(token)) throw StaleReload()
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
    }

    private fun closeDiscarded(owned: List<PackResources>) {
        if (owned.isEmpty()) return
        val cleanup = Cleanup()
        for (resource in owned) cleanup.step { resource.close() }
        try {
            cleanup.finish()
        } catch (error: Throwable) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not close discarded pack resources: $error" }
        }
    }

    private fun closeFailure(owned: List<PackResources>, error: Throwable): Nothing {
        val cleanup = Cleanup(error)
        for (resource in owned) cleanup.step { resource.close() }
        cleanup.finish()
        throw error
    }

    private fun open(packs: List<Pack>, token: Long, startup: Boolean): OpenResult {
        val opened = ArrayList<StackedPack>()
        val owned = ArrayList<PackResources>()
        try {
            for (pack in packs) {
                checkOpen(token)
                val resources = if (pack.id == PackSources.VANILLA) vanillaResources else try {
                    pack.open()
                } catch (error: Throwable) {
                    val cleanup = Cleanup(error)
                    for (resource in owned) cleanup.step { resource.close() }
                    owned.clear()
                    if (startup && error is IOException && pack.source == PackSource.FOLDER && !pack.required && packs.size > 1 && vanilla.loaded) {
                        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Could not open selected pack ${pack.id} at startup: $error" }
                        for (closeError in error.suppressed) {
                            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Could not close a pack after ${pack.id} failed to open at startup: $closeError" }
                        }
                        return OpenResult.StartupFailure
                    }
                    throw error
                }
                opened += StackedPack(resources, pack.metadata.filter, pack.known?.namespace)
                if (resources !== vanillaResources) owned += resources
                checkOpen(token)
            }
        } catch (_: StaleReload) {
            closeDiscarded(owned)
            return OpenResult.Stale
        } catch (error: Throwable) {
            closeFailure(owned, error)
        }
        return OpenResult.Success(Opened(PackStack(opened), owned))
    }

    private fun releaseBase() {
        synchronized(lock) { baseUsers -= 1 }
        val error = maybeUnloadBase()
        if (error != null) throw error
    }

    /** Unloads the base once the queued unload has no active snapshot readers and no load owns it; serialized with [load]. */
    private fun maybeUnloadBase(): Throwable? {
        val needed = synchronized(lock) { baseUnloadPending && baseUsers == 0 && !baseLoading }
        if (!needed) return null
        synchronized(baseLock) {
            synchronized(lock) {
                if (!(baseUnloadPending && baseUsers == 0 && !baseLoading)) return null
                baseUnloadPending = false
            }
            return try {
                vanilla.unload()
                null
            } catch (error: Throwable) {
                error
            }
        }
    }

    private fun loadBase(latch: AbstractLatch?): BaseLoad {
        return synchronized(baseLock) {
            val token: Long
            val requested: List<Pack>
            synchronized(lock) {
                unloaded = false
                generation += 1
                token = generation
                requested = published.packs
                baseUnloadPending = false
                baseLoading = true
            }
            try {
                if (!vanilla.loaded) vanilla.load(latch)
            } catch (error: Throwable) {
                synchronized(lock) {
                    baseLoading = false
                    if (generation == token) {
                        unloaded = true
                        generation += 1
                        baseUnloadPending = true
                    }
                }
                maybeUnloadBase()?.let { error.addSuppressed(it) }
                throw error
            }
            var current: Boolean
            var staleUnload = false
            synchronized(lock) {
                baseLoading = false
                current = !unloaded && generation == token
                if (!current) {
                    if (baseUnloadPending && baseUsers == 0) {
                        baseUnloadPending = false
                        staleUnload = true
                    }
                } else {
                    baseUnloadPending = false
                }
            }
            if (staleUnload) vanilla.unload()
            BaseLoad(token, requested, current)
        }
    }

    private fun reloadWithToken(packs: List<Pack>, token: Long, startup: Boolean = false): Boolean {
        if (!isCurrent(token)) return false
        val requested = packs.ifEmpty { listOf(PackSources.vanilla { vanillaResources }) }
        val opened = when (val result = open(requested, token, startup)) {
            OpenResult.Stale -> return false
            OpenResult.StartupFailure -> return false
            is OpenResult.Success -> result.opened
        }
        if (!isCurrent(token)) {
            closeDiscarded(opened.owned)
            return false
        }
        val languages = try {
            PackLanguages.collect(opened.stack.packs.map { it.resources })
        } catch (error: Throwable) {
            closeFailure(opened.owned, error)
        }
        var previous: Snapshot? = null
        synchronized(baseLock) {
            synchronized(lock) {
                if (isCurrentLocked(token)) {
                    previous = published
                    baseUsers += 1
                    baseUnloadPending = false
                    published = Snapshot(opened.stack, packs, languages, opened.owned, ::releaseBase)
                }
            }
        }
        val old = previous
        if (old == null) {
            closeDiscarded(opened.owned)
            return false
        }
        old.release()?.let { throw it }
        return true
    }

    /** Opens [packs] (bottom to top) and replaces the lookup, closing the previous one */
    fun reload(packs: List<Pack>) {
        val token = synchronized(lock) {
            if (unloaded) return
            generation += 1
            generation
        }
        reloadWithToken(packs, token)
    }

    /** False only for a failed optional local open. The base stays loaded for a required-only [reload]. */
    internal fun loadStartup(): Boolean {
        val load = loadBase(null)
        if (!load.current) return false
        return reloadWithToken(load.requested, load.token, startup = true)
    }

    override fun load(latch: AbstractLatch?) {
        val load = loadBase(latch)
        if (!load.current) return
        reloadWithToken(load.requested, load.token)
    }

    override fun unload() {
        var previous: Snapshot? = null
        synchronized(lock) {
            val current = published
            if (!unloaded) {
                unloaded = true
                baseUnloadPending = true
            }
            generation += 1
            published = Snapshot(PackStack(emptyList()), current.packs, current.languages, emptyList())
            previous = current
        }
        val cleanup = Cleanup()
        previous?.release()?.let { error -> cleanup.step { throw error } }
        cleanup.step { maybeUnloadBase()?.let { throw it } }
        cleanup.finish()
    }

    override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException("Can not find asset $path")

    override fun getOrNull(path: ResourceLocation): InputStream? = try {
        useStack { stack -> stack.find(path)?.read()?.let { ByteArrayInputStream(it) } }
    } catch (error: Exception) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read $path: $error" }
        null
    }

    override fun getAll(path: ResourceLocation, list: MutableList<InputStream>) {
        useStack { stack ->
            for (resource in stack.stack(path).asReversed()) list += ByteArrayInputStream(resource.read())
        }
    }

    override fun list(directory: String) = useStack { stack ->
        namespaces(stack).flatMapTo(HashSet()) { stack.list(it, directory).keys }
    }

    override fun getAssetsManager(path: ResourceLocation): AssetsManager? = useStack { stack ->
        if (stack.find(path) != null) this else null
    }

    private fun layers(stack: PackStack): List<AssetsManager> =
        stack.packs.asReversed().flatMap { if (it.resources === vanillaResources) vanilla.layers() else listOf(PackLayer(it)) }

    /** One layer per selected pack, the top pack first; the vanilla pack contributes its own layers */
    override fun layers(): List<AssetsManager> = useStack { layers(it) }

    override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> = useStack { stack ->
        val result = linkedSetOf<ResourceLocation>()
        for (layer in layers(stack).asReversed()) {
            result.removeIf { layer.blocksLower(it) }
            result += layer.listAssets(prefix, suffix)
        }
        result
    }

    fun metadata(path: ResourceLocation): ByteArray? = useStack { stack -> stack.find(path)?.metadata() }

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
