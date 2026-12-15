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

package org.libreblock.data.container.creative

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException

/** The name and tag search trees of the search tab (ui/creative-inventory rules 31 to 37), with exact substring matching. */
class CreativeSearch {
    /** Notify independent indexes too, without making the session retain every index it has ever built. */
    internal class Updates {
        private val searches = WeakHashMap<CreativeSearch, Unit>()

        @Synchronized
        fun register(search: CreativeSearch) {
            searches[search] = Unit
        }

        @Synchronized
        fun unregister(search: CreativeSearch) {
            searches.remove(search)
        }

        fun reload(session: PlaySession, tagsOnly: Boolean = false) {
            val current = synchronized(this) { ArrayList(searches.keys) }
            for (search in current) search.refresh(session, names = !tagsOnly)
        }
    }

    private class TagIndex(
        val members: Map<ResourceLocation, List<RegistryItem>>,
        val byItem: Map<RegistryItem, List<ResourceLocation>>,
    )

    private class Generation(
        val owner: Updates?,
        val inputs: CreativeSearchInputs,
        val names: CompletableFuture<List<List<String>>>,
        val tags: CompletableFuture<TagIndex>,
    ) {
        fun revision(text: String): Any = when {
            text.isEmpty() -> inputs
            text.startsWith('#') -> tags
            else -> names
        }
    }

    /** Keep the grid's tooltip membership with the exact query that produced the grid. */
    internal class Result(
        val revision: Any,
        val entries: List<ItemStack>,
        val visible: Map<ResourceLocation, List<RegistryItem>> = emptyMap(),
    )

    @Volatile
    private var generation = Generation(
        null, CreativeSearchInputs(emptyList()),
        CompletableFuture.completedFuture(emptyList()),
        CompletableFuture.completedFuture(TagIndex(emptyMap(), emptyMap())),
    )
    private var lastQuery = 0L

    @Volatile
    internal var visible: Map<ResourceLocation, List<RegistryItem>> = emptyMap()
        private set
    val visibleTags get() = visible.keys

    internal fun revision(text: String) = generation.revision(text)

    fun rebuild(entries: List<ItemStack>, session: PlaySession) = refresh(session, CreativeSearchInputs(java.util.List.copyOf(entries)))

    fun rebuildNames(session: PlaySession) = refresh(session, tags = false)

    fun rebuildTags(session: PlaySession) = refresh(session, names = false)

    /** Publish the entries and both tree handles together. No callbacks or waits under the publication lock. */
    private fun refresh(session: PlaySession, inputs: CreativeSearchInputs? = null, names: Boolean = true, tags: Boolean = true) {
        val owner = session.player.items.creative.searchUpdates
        val next = synchronized(this) {
            val old = generation
            if (old.owner !== owner) {
                if (inputs == null) return
                old.owner?.unregister(this)
                owner.register(this)
            }
            val next = Generation(
                owner, inputs ?: old.inputs,
                if (names) CompletableFuture() else old.names,
                if (tags) CompletableFuture() else old.tags,
            )
            generation = next
            if (names) old.names.cancel(false)
            if (tags) old.tags.cancel(false)
            next
        }
        if (tags) next.tags.build {
            val list = session.tags[MinecraftTagTypes.ITEM]
            completeAsync {
                val empty = TagIndex(emptyMap(), emptyMap())
                if (isCancelled) return@completeAsync empty
                val members = LinkedHashMap<ResourceLocation, List<RegistryItem>>()
                if (list != null) for (tag in list.identifiers) {
                    if (isCancelled) return@completeAsync empty
                    members[tag] = list[tag]!!.values.toList()
                }
                val byItem = HashMap<RegistryItem, MutableList<ResourceLocation>>()
                for ((tag, items) in members) {
                    if (isCancelled) return@completeAsync empty
                    for (item in items) byItem.getOrPut(item) { ArrayList() }.add(tag)
                }
                TagIndex(members, byItem)
            }
        }
        if (names) next.names.build {
            val context = next.inputs.capture(session)
            val entries = next.inputs.entries
            completeAsync {
                entries.map { stack ->
                    if (isCancelled) return@completeAsync emptyList()
                    ItemTooltipGenerator.generate(stack, context).map { it.message.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
                }
            }
        }
    }

    /** A failure while sampling inputs or submitting work must also release waiters on this tree. */
    private inline fun <T> CompletableFuture<T>.build(start: CompletableFuture<T>.() -> Unit) {
        if (isCancelled) return
        try {
            start()
        } catch (error: Throwable) {
            completeExceptionally(error)
        }
    }

    /** Rule 31: [text] is the search field text. Wait only for the tree this query uses (rule 37). */
    fun search(text: String, connected: Boolean = true) = query(text, connected).entries

    internal fun query(text: String, connected: Boolean = true): Result {
        val term = text.lowercase(Locale.ROOT)
        val request = synchronized(this) {
            visible = emptyMap()
            ++lastQuery
        }
        while (true) {
            val current = generation
            val revision = current.revision(term)
            val entries = current.inputs.entries
            if (term.isEmpty()) return Result(revision, entries)
            if (!connected) return Result(revision, emptyList())
            try {
                if (term.startsWith('#')) {
                    val tag = term.substring(1)
                    val index = current.tags.join()
                    val visible = index.members.filterKeys { matchesTags(tag, listOf(it)) }
                    val matches = entries.filter { matchesTags(tag, index.byItem[it.item].orEmpty()) }
                    synchronized(this) {
                        if (generation.tags === current.tags) {
                            if (lastQuery == request) this.visible = visible
                            return Result(revision, matches, visible)
                        }
                    }
                } else {
                    val names = current.names.join()
                    val matches = entries.filterIndexed { index, stack -> matchesName(term, stack.item.identifier, names[index]) }
                    if (generation.names === current.names) return Result(revision, matches)
                }
            } catch (cancelled: CancellationException) {
                // A newer build superseded this query's tree while we were waiting.
                if (generation.revision(term) === revision) throw cancelled
            } catch (failed: CompletionException) {
                if (generation.revision(term) === revision) throw failed
            }
        }
    }

    companion object {

        private fun split(term: String): Pair<String, String> {
            val index = term.indexOf(':')
            return Pair(term.substring(0, index).trim(), term.substring(index + 1).trim())
        }

        /** Rule 33. */
        fun matchesName(term: String, id: ResourceLocation, lines: List<String>): Boolean {
            if (':' !in term) return lines.any { term in it }
            val (namespace, path) = split(term)
            return namespace in id.namespace && (path in id.path || lines.any { path in it })
        }

        /** Rule 34: the parts may match different tags. */
        fun matchesTags(term: String, tags: List<ResourceLocation>): Boolean {
            if (':' !in term) return tags.any { term in it.path }
            val (namespace, path) = split(term)
            return tags.any { namespace in it.namespace } && tags.any { path in it.path }
        }
    }
}
