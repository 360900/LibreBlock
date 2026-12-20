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

package org.libreblock.data.social

import java.util.*

/** Tabs, sources, search and order of the social interactions list (ui/social-accessibility 1.3 to 1.6). */
object SocialList {

    enum class Tabs(val key: String, val width: Int) {
        ALL("gui.player_interactions.tab_all", 74),
        MUTED("gui.player_interactions.tab_muted", 73),
        BLOCKED("gui.player_interactions.tab_blocked", 73),
        ;
    }

    enum class Sorts(val key: String) {
        PRESENCE("presence"),
        ALPHABETICAL("alphabetical"),
        ;

        fun next() = entries[(ordinal + 1) % entries.size]
    }

    class Entry(val uuid: UUID, val name: String, var removed: Boolean = false, var recentMessages: Boolean = false) {
        override fun toString() = name
    }

    /** What the list is built from: online players by uuid (without the local player), seen remote player entities and signed chat senders newest first. */
    class Sources(
        val online: Map<UUID, String>,
        val seen: Map<UUID, String> = emptyMap(),
        val messages: List<Pair<UUID, String>> = emptyList(),
        val local: UUID? = null,
    )

    fun entries(tab: Tabs, sources: Sources, muted: Set<UUID>, blocked: (UUID) -> Boolean): MutableList<Entry> {
        val entries = LinkedHashMap<UUID, Entry>()
        when (tab) {
            Tabs.ALL -> {
                for ((uuid, name) in sources.online) if (uuid != sources.local) entries[uuid] = Entry(uuid, name)
                for ((uuid, name) in sources.seen) if (uuid != sources.local) entries.getOrPut(uuid) { Entry(uuid, name, removed = true) }
                for ((uuid, name) in sources.messages) if (uuid != sources.local) entries.getOrPut(uuid) { Entry(uuid, name, removed = true) }.recentMessages = true
            }

            Tabs.MUTED -> for ((uuid, name) in sources.online) if (uuid in muted) entries[uuid] = Entry(uuid, name)
            Tabs.BLOCKED -> for ((uuid, name) in sources.online) if (blocked(uuid)) entries[uuid] = Entry(uuid, name)
        }
        if (tab != Tabs.ALL) for ((uuid, _) in sources.messages) entries[uuid]?.recentMessages = true
        return entries.values.toMutableList()
    }

    fun query(text: String) = text.trim().lowercase(Locale.ROOT)

    fun matches(name: String, query: String) = name.lowercase(Locale.ROOT).contains(query)

    private fun validName(name: String): Boolean {
        if (name.isBlank()) return false
        val first = name.codePointAt(0)
        return first == '_'.code || first in 'A'.code..'Z'.code || first in 'a'.code..'z'.code || first in '0'.code..'9'.code
    }

    /** 0 with a draft report, 2 for a version 2 uuid, else 1. */
    fun tier(uuid: UUID, draft: (UUID) -> Boolean) = when {
        draft(uuid) -> 0
        uuid.version() == 2 -> 2
        else -> 1
    }

    /** Online entries rank 4 and removed ones 5, as on the presence scale where hosting is 0 and offline 5. */
    fun presence(entry: Entry) = if (entry.removed) 5 else 4

    fun comparator(sort: Sorts, draft: (UUID) -> Boolean = { false }): Comparator<Entry> {
        val base = compareBy<Entry> { tier(it.uuid, draft) }.thenBy { if (validName(it.name)) 0 else 1 }
        val names = Comparator<Entry> { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name) }
        return when (sort) {
            Sorts.PRESENCE -> base.thenBy { presence(it) }.then(names)
            Sorts.ALPHABETICAL -> base.then(names)
        }
    }

    fun sorted(entries: List<Entry>, sort: Sorts, draft: (UUID) -> Boolean = { false }) = entries.sortedWith(comparator(sort, draft))

    /**
     * Live join: clears the removed flag of a player already in the tab's [source]; otherwise, on the all tab or when
     * the player is muted or blocked, adds it to [source] and, when its name matches [query], appends it unsorted to
     * [shown]. Returns whether either list changed.
     */
    fun join(source: MutableList<Entry>, shown: MutableList<Entry>, uuid: UUID, name: String, tab: Tabs, hidden: Boolean, query: String): Boolean {
        (shown.find { it.uuid == uuid } ?: source.find { it.uuid == uuid })?.let { it.removed = false; return true }
        if (tab != Tabs.ALL && !hidden) return false
        val entry = Entry(uuid, name)
        source += entry
        if (matches(name, query)) shown += entry
        return true
    }

    fun leave(entries: List<Entry>, uuid: UUID): Boolean {
        val entry = entries.find { it.uuid == uuid } ?: return false
        entry.removed = true
        return true
    }

    /** The key spoken on page load or tab switch, or null. */
    fun emptyNarration(tab: Tabs, search: String, shownEmpty: Boolean, searchFocused: Boolean, mutedEmpty: Boolean, blockedEmpty: Boolean) = when {
        search.isNotEmpty() && shownEmpty && !searchFocused -> "gui.player_interactions.search.no_results"
        tab == Tabs.MUTED && mutedEmpty -> "gui.player_interactions.empty_muted"
        tab == Tabs.BLOCKED && blockedEmpty -> "gui.player_interactions.empty_blocked"
        else -> null
    }

    /** The empty state key: none while a row is shown, by tab when the source is empty, else no results. */
    fun emptyState(tab: Tabs, sourceEmpty: Boolean, shownEmpty: Boolean) = when {
        !shownEmpty -> null
        sourceEmpty -> when (tab) {
            Tabs.ALL -> "gui.player_interactions.empty"
            Tabs.MUTED -> "gui.player_interactions.empty_muted"
            Tabs.BLOCKED -> "gui.player_interactions.empty_blocked"
        }

        else -> "gui.player_interactions.search.no_results"
    }

    /** Status line key and its wrapper: blocked before muted. */
    fun status(entry: Entry, muted: Boolean, blocked: Boolean): Pair<String, String?> {
        val presence = "gui.friends.presence.status." + if (entry.removed) "offline" else "online"
        val wrapper = when {
            blocked -> "gui.player_options.status.blocked"
            muted -> "gui.player_options.status.muted"
            else -> null
        }
        return Pair(presence, wrapper)
    }

    fun statusColor(entry: Entry) = if (entry.removed) 0xFFA0A0A0.toInt() else 0xFF00FF00.toInt()

    fun filter(entries: List<Entry>, query: String) = if (query.isEmpty()) entries else entries.filter { matches(it.name, query) }
}
