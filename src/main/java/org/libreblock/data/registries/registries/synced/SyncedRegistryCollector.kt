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

package org.libreblock.data.registries.registries.synced

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.client.crash.CrashReportSection
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.ItemRegistry
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.ResourceLocationRegistry
import org.libreblock.data.registries.registries.synced.RegistryLoadErrors.Companion.lines
import org.libreblock.data.world.environment.Timeline
import org.libreblock.data.world.environment.Timelines
import org.libreblock.protocol.packets.s2c.configuration.KnownPacksS2CP.KnownPack
import org.libreblock.protocol.protocol.buffers.RegistryLookups.tagIds
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.Snbt

/** Registry entries and tags received during one configuration session, assembled on finish configuration. */
class SyncedRegistryCollector {
    var packs: List<KnownPack> = emptyList()
    val entries = LinkedHashMap<ResourceLocation, MutableList<Pair<ResourceLocation, Any?>>>()
    val tags = LinkedHashMap<ResourceLocation, Map<ResourceLocation, IntArray>>()
    var received = false
        private set

    fun addEntries(registry: ResourceLocation, entries: List<Pair<ResourceLocation, Any?>>) {
        received = true
        this.entries.getOrPut(registry) { ArrayList() } += entries
    }

    fun addTags(tags: Map<ResourceLocation, Map<ResourceLocation, IntArray>>) {
        this.tags += tags
    }

    /** Builds the synchronized registries (if any registry data arrived), binds the tags and returns the new tag bindings. */
    fun finish(registries: Registries, tags: TagManager, repository: KnownPackRepository, builtIn: Set<ResourceLocation>, strict: Boolean = true, wire: Boolean = false): TagManager {
        if (!received) return tags.with(bind(registries, this.tags, builtIn, strict), ids(registries, this.tags)).also { bindTimelineTags(registries, this.tags) }

        for (id in SyncedRegistries.IDS) {
            val names = HashSet<ResourceLocation>()
            for ((name, _) in entries[id].orEmpty()) if (!names.add(name)) throw RegistryLoadException("Network Registry Load", "Adding duplicate key 'ResourceKey[$id / $name]' to registry", listOf(received(builtIn)))
        }
        val references = SyncedReferences()
        val errors = RegistryLoadErrors()
        val bound = this.tags.filterValues { it.isNotEmpty() }
        for (id in SyncedRegistries.IDS) {
            build(id, registries, repository, references, strict, wire, errors, tags, bound)
            if (id == TIMELINE && (wire || errors.empty)) prepareTimelines(registries, this.tags)
        }
        if (wire) references.checkSynced(registries, bound, errors)
        errors.check { received(builtIn) }
        val cleared = SyncedRegistries.IDS.associateWith { TagList<RegistryItem>() }
        val result = tags.with(cleared, SyncedRegistries.IDS.associateWith { emptyMap() }).with(bind(registries, bound, builtIn, strict), ids(registries, bound))
        if (!strict) return result
        if (!wire) references.check(registries, result)
        for (id in SyncedRegistries.NON_EMPTY) {
            if (registries.syncedRegistry(id)!!.size == 0) errors.registry(id, "Registry must be non-empty: $id")
        }
        errors.check { received(builtIn) }
        return result
    }

    private fun build(
        id: ResourceLocation,
        registries: Registries,
        repository: KnownPackRepository,
        references: SyncedReferences,
        strict: Boolean,
        wire: Boolean,
        errors: RegistryLoadErrors,
        previousTags: TagManager,
        receivedTags: Map<ResourceLocation, Map<ResourceLocation, IntArray>>,
    ) {
        val registry = registries.syncedRegistry(id) ?: throw IllegalStateException("Missing synchronized registry $id")
        val entries = this.entries[id].orEmpty()

        registry.clear()
        if (registry !== registries.messageType) registry.parent = null // the client's own system and game message types stay reachable
        val decoded = entries.mapIndexedNotNull { index, (name, nbt) ->
            var pack: KnownPack? = null
            try {
                val raw = nbt ?: repository.find(packs, id, name) { pack = it }
                if (raw == null) {
                    errors.entry(id, name, "Failed to find resource ${name.namespace}:${id.path}/${name.path}.json for element $name")
                    return@mapIndexedNotNull null
                }
                val value = when {
                    !strict -> raw
                    wire -> {
                        val own = SyncedReferences()
                        SyncedSchemas.decodeWire(id, raw, own, registries).also {
                            own.checkBuiltIn(registries, previousTags, receivedTags)
                            references += own
                        }
                    }
                    else -> SyncedSchemas.decode(id, raw, references, registries, name)
                }
                Triple(index, name, requireNotNull(value) { "Empty entry" })
            } catch (error: Exception) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not read $name of $id: $error" }
                errors.entry(id, name, pack?.let { "Failed to parse $name from pack ${it.namespace}:${it.id}" } ?: "Failed to parse value ${text(nbt)} for key $name from server")
                null
            }
        }
        if (!wire && !errors.empty) return
        registries.putSynced(id, decoded.map { (_, name, data) -> name to data })
        if (registry is Registry<*> && registry.codec == SyncedEntry) {
            @Suppress("UNCHECKED_CAST")
            for ((index, name, data) in decoded) (registry as Registry<SyncedEntry>).add(index, SyncedEntry(name, data))
            return
        }
        registry.updateNbt(decoded.map { (index, name, data) -> mapOf("name" to name.toString(), "id" to index, "element" to data) }, registries.version, registries)
    }

    private fun received(builtIn: Set<ResourceLocation>): CrashReportSection {
        val ids = (entries.keys + tags.keys).sortedWith(RegistryLoadErrors.ID)
        val (static, dynamic) = ids.partition { it in builtIn }
        fun tags(id: ResourceLocation) = tags[id]?.size ?: 0
        val section = CrashReportSection("Received Elements and Tags")
        section["Dynamic Registries"] = dynamic.filter { entries[it].orEmpty().isNotEmpty() || tags(it) > 0 }.lines { "$it: elements=${entries[it]?.size ?: 0} tags=${tags(it)}" }
        section["Static Registries"] = static.filter { tags(it) > 0 }.lines { "$it: tags=${tags(it)}" }
        return section
    }

    companion object {
        private fun text(data: Any?) = try {
            Snbt.write(data)
        } catch (_: Exception) {
            data.toString()
        }

        private val TIMELINE = minecraft("timeline")

        private fun prepareTimelines(registries: Registries, tags: Map<ResourceLocation, Map<ResourceLocation, IntArray>>) {
            val names = registries.synced[TIMELINE].orEmpty().map { it.first }
            val data = registries.syncedData[TIMELINE].orEmpty()
            registries.timelines = names.associateWith { name ->
                val value = data[name] as? Map<*, *> ?: throw IllegalArgumentException("Invalid timeline data for $name")
                Timelines.decode(name, value)
            }
            registries.timelineTags = timelineTags(names, tags[TIMELINE].orEmpty())
        }

        private fun timelineTags(names: List<ResourceLocation>, tags: Map<ResourceLocation, IntArray>) = tags.mapValues { (_, ids) ->
            ids.filter { it in names.indices }.map { names[it] }
        }

        /** Replaces the timeline tags with those in [tags], if it names the timeline registry; dimension types resolve them lazily. */
        fun bindTimelineTags(registries: Registries, tags: Map<ResourceLocation, Map<ResourceLocation, IntArray>>) {
            val payload = tags[TIMELINE] ?: return
            registries.timelineTags = timelineTags(registries.synced[TIMELINE].orEmpty().map { it.first }, payload)
        }

        /**
         * Binds tag payloads to the registries they name. An unknown registry fails when [strict];
         * built-in registries this client does not model are accepted and not bound.
         */
        fun bind(registries: Registries, tags: Map<ResourceLocation, Map<ResourceLocation, IntArray>>, builtIn: Set<ResourceLocation>, strict: Boolean): Map<ResourceLocation, TagList<*>> {
            val result = LinkedHashMap<ResourceLocation, TagList<*>>()
            for ((id, entries) in tags) {
                val registry = registries.syncedRegistry(id) ?: registries[id]
                if (registry == null || registry is ResourceLocationRegistry) {
                    if (strict && id !in builtIn && id !in SyncedRegistries) throw IllegalArgumentException("Unknown tag registry $id")
                    continue
                }
                @Suppress("UNCHECKED_CAST")
                result[id] = build(entries, registry as AbstractRegistry<RegistryItem>)
            }
            return result
        }

        /** The tag ids of [tags], those of built-in and synchronized registries without the ids out of range. */
        fun ids(registries: Registries, tags: Map<ResourceLocation, Map<ResourceLocation, IntArray>>) = tags.mapValues { (id, entries) ->
            val registry = if (id.namespace == Namespaces.MINECRAFT && id.path in BuiltinRegistries.names) registries[id] else registries.syncedRegistry(id)
            if (registry == null) entries else entries.mapValues { registry.tagIds(it.value) }
        }

        /** Resolves numeric ids against [registry], dropping negative and unknown ids and keeping duplicates in order. */
        fun <T : RegistryItem> build(entries: Map<ResourceLocation, IntArray>, registry: AbstractRegistry<T>): TagList<T> {
            return TagList(entries.mapValues { (_, ids) ->
                val items = ArrayList<T>(ids.size)
                for (id in ids) items += (if (id < 0) null else if (registry is ItemRegistry) registry.entry(id).unsafeCast() else registry.getOrNull(id)) ?: continue
                Tag(items)
            })
        }

        /** The entries and tags required on finish configuration (section 4). */
        fun checkRequired(registries: Registries, tags: TagManager) {
            for ((registry, entries) in SyncedRegistries.REQUIRED_ENTRIES) {
                val target = registries.syncedRegistry(registry)!!
                for (entry in entries) check(target.has(entry)) { "Missing required entry $entry in $registry" }
            }
            for ((registry, names) in SyncedRegistries.REQUIRED_TAGS) {
                for (name in names) check(tags.bound(registry, name)) { "Missing required tag #$name in $registry" }
            }
        }

        /** The registries the login packet needs (section 4). */
        fun checkLogin(registries: Registries) {
            check(registries.dimension.size > 0) { "No dimension types" }
            check(registries.biome.has(SyncedRegistries.PLAINS)) { "Missing biome ${SyncedRegistries.PLAINS}" }
            for (type in SyncedRegistries.LOGIN_DAMAGE_TYPES) check(registries.damageType.has(type)) { "Missing damage type $type" }
        }

        fun AbstractRegistry<*>.has(entry: ResourceLocation) = when (this) {
            is ResourceLocationRegistry -> getId(entry) >= 0
            is Registry<*> -> this[entry] != null
            else -> false
        }
    }
}
