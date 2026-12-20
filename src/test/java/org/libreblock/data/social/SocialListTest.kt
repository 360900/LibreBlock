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

import org.junit.jupiter.api.Test
import org.libreblock.data.social.SocialList.Entry
import org.libreblock.data.social.SocialList.Sorts
import org.libreblock.data.social.SocialList.Tabs
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SocialListTest {
    private fun v4(id: Long) = UUID(0x4000L or (id shl 16), 0x8000000000000000UL.toLong() or id)
    private fun v2(id: Long) = UUID(0x2000L or (id shl 16), 0x8000000000000000UL.toLong() or id)

    private val a = Entry(v4(1), "zoe")
    private val b = Entry(v4(2), "!bob")
    private val c = Entry(v4(3), "alice", removed = true)
    private val d = Entry(v4(4), "charlie")
    private val e = Entry(v2(5), "aaron")
    private val players = listOf(e, d, c, b, a)
    private val draft: (UUID) -> Boolean = { it == a.uuid }

    @Test
    fun `presence order`() {
        assertEquals(2, e.uuid.version())
        assertEquals(listOf(a, d, c, b, e), SocialList.sorted(players, Sorts.PRESENCE, draft))
    }

    @Test
    fun `alphabetical order`() {
        assertEquals(listOf(a, c, d, b, e), SocialList.sorted(players, Sorts.ALPHABETICAL, draft))
    }

    @Test
    fun `sort cycles presence then alphabetical`() {
        assertEquals(Sorts.ALPHABETICAL, Sorts.PRESENCE.next())
        assertEquals(Sorts.PRESENCE, Sorts.ALPHABETICAL.next())
    }

    @Test
    fun search() {
        val query = SocialList.query("  AL ")
        assertEquals("al", query)
        val names = listOf("Alice", "hal", "bob").map { Entry(UUID.randomUUID(), it) }
        assertEquals(listOf("Alice", "hal"), SocialList.filter(names, query).map { it.name })
        assertEquals(SocialList.query("al"), SocialList.query("AL"))
    }

    @Test
    fun `all tab is the union of online, seen and chat senders`() {
        val local = v4(9)
        val sources = SocialList.Sources(
            online = linkedMapOf(a.uuid to "zoe", local to "me"),
            seen = linkedMapOf(a.uuid to "zoe", c.uuid to "alice"),
            messages = listOf(d.uuid to "charlie", a.uuid to "zoe", local to "me"),
            local = local,
        )
        val entries = SocialList.entries(Tabs.ALL, sources, emptySet()) { false }
        assertEquals(listOf("zoe", "alice", "charlie"), entries.map { it.name })
        assertEquals(listOf(false, true, true), entries.map { it.removed })
        assertEquals(listOf(true, false, true), entries.map { it.recentMessages })
    }

    @Test
    fun `muted and blocked tabs only hold online players`() {
        val sources = SocialList.Sources(online = linkedMapOf(a.uuid to "zoe", d.uuid to "charlie"), seen = mapOf(c.uuid to "alice"), messages = listOf(a.uuid to "zoe"))
        val muted = SocialList.entries(Tabs.MUTED, sources, setOf(a.uuid, c.uuid)) { false }
        assertEquals(listOf("zoe"), muted.map { it.name })
        assertTrue(muted.single().recentMessages)
        assertEquals(listOf("charlie"), SocialList.entries(Tabs.BLOCKED, sources, emptySet()) { it == d.uuid }.map { it.name })
    }

    @Test
    fun `live join and leave`() {
        val source = mutableListOf(Entry(a.uuid, "zoe", removed = true))
        val shown = source.toMutableList()
        assertTrue(SocialList.join(source, shown, a.uuid, "zoe", Tabs.MUTED, hidden = false, query = "x"))
        assertFalse(shown[0].removed)
        assertTrue(SocialList.join(source, shown, d.uuid, "charlie", Tabs.ALL, hidden = false, query = "ch"))
        assertTrue(SocialList.join(source, shown, b.uuid, "!bob", Tabs.ALL, hidden = false, query = "ch"))
        assertFalse(SocialList.join(source, shown, e.uuid, "aaron", Tabs.MUTED, hidden = false, query = ""))
        assertTrue(SocialList.join(source, shown, e.uuid, "aaron", Tabs.BLOCKED, hidden = true, query = ""))
        assertEquals(listOf("zoe", "charlie", "aaron"), shown.map { it.name })
        assertEquals(listOf("zoe", "charlie", "!bob", "aaron"), source.map { it.name })
        assertTrue(SocialList.leave(source, d.uuid))
        assertTrue(shown[1].removed)
        assertTrue(SocialList.leave(source, b.uuid))
        assertFalse(SocialList.leave(source, c.uuid))
    }

    @Test
    fun `a filtered-out join turns the empty tab notice into no results`() {
        val source = mutableListOf<Entry>()
        val shown = mutableListOf<Entry>()
        assertEquals("gui.player_interactions.empty", SocialList.emptyState(Tabs.ALL, source.isEmpty(), shown.isEmpty()))
        assertTrue(SocialList.join(source, shown, b.uuid, "!bob", Tabs.ALL, hidden = false, query = "ch"))
        assertEquals(emptyList(), shown)
        assertEquals("gui.player_interactions.search.no_results", SocialList.emptyState(Tabs.ALL, source.isEmpty(), shown.isEmpty()))
        assertFalse(SocialList.join(source, shown, d.uuid, "charlie", Tabs.MUTED, hidden = false, query = "ch"))
        assertEquals("gui.player_interactions.empty_muted", SocialList.emptyState(Tabs.MUTED, sourceEmpty = true, shownEmpty = true))
    }

    @Test
    fun `matching joins append in arrival order without re-sorting`() {
        val source = mutableListOf(Entry(d.uuid, "charlie"))
        val shown = source.toMutableList()
        assertTrue(SocialList.join(source, shown, a.uuid, "zoe", Tabs.ALL, hidden = false, query = ""))
        assertTrue(SocialList.join(source, shown, e.uuid, "aaron", Tabs.ALL, hidden = false, query = ""))
        assertEquals(listOf("charlie", "zoe", "aaron"), shown.map { it.name })
        assertEquals(null, SocialList.emptyState(Tabs.ALL, source.isEmpty(), shown.isEmpty()))
    }

    @Test
    fun `a muted-only player joining the blocked tab is listed`() {
        val source = mutableListOf<Entry>()
        val shown = mutableListOf<Entry>()
        assertTrue(SocialList.join(source, shown, a.uuid, "zoe", Tabs.BLOCKED, hidden = true, query = ""))
        assertEquals(listOf("zoe"), shown.map { it.name })
        assertEquals(null, SocialList.emptyState(Tabs.BLOCKED, source.isEmpty(), shown.isEmpty()))
    }

    @Test
    fun `empty states`() {
        assertEquals("gui.player_interactions.empty", SocialList.emptyState(Tabs.ALL, sourceEmpty = true, shownEmpty = true))
        assertEquals("gui.player_interactions.empty_muted", SocialList.emptyState(Tabs.MUTED, sourceEmpty = true, shownEmpty = true))
        assertEquals("gui.player_interactions.empty_blocked", SocialList.emptyState(Tabs.BLOCKED, sourceEmpty = true, shownEmpty = true))
        assertEquals("gui.player_interactions.search.no_results", SocialList.emptyState(Tabs.ALL, sourceEmpty = false, shownEmpty = true))
        assertEquals(null, SocialList.emptyState(Tabs.ALL, sourceEmpty = false, shownEmpty = false))
        assertEquals(null, SocialList.emptyState(Tabs.ALL, sourceEmpty = true, shownEmpty = false))
        assertEquals(null, SocialList.emptyState(Tabs.BLOCKED, sourceEmpty = true, shownEmpty = false))
    }

    @Test
    fun `empty narration`() {
        assertEquals("gui.player_interactions.search.no_results", SocialList.emptyNarration(Tabs.ALL, " ", shownEmpty = true, searchFocused = false, mutedEmpty = false, blockedEmpty = false))
        assertEquals(null, SocialList.emptyNarration(Tabs.ALL, " ", shownEmpty = true, searchFocused = true, mutedEmpty = false, blockedEmpty = false))
        assertEquals("gui.player_interactions.empty_muted", SocialList.emptyNarration(Tabs.MUTED, "", shownEmpty = true, searchFocused = false, mutedEmpty = true, blockedEmpty = true))
        assertEquals(null, SocialList.emptyNarration(Tabs.MUTED, "", shownEmpty = true, searchFocused = false, mutedEmpty = false, blockedEmpty = true))
        assertEquals("gui.player_interactions.empty_blocked", SocialList.emptyNarration(Tabs.BLOCKED, "", shownEmpty = true, searchFocused = false, mutedEmpty = true, blockedEmpty = true))
    }

    @Test
    fun `status line`() {
        assertEquals(Pair("gui.friends.presence.status.online", null), SocialList.status(d, muted = false, blocked = false))
        assertEquals(Pair("gui.friends.presence.status.offline", "gui.player_options.status.muted"), SocialList.status(c, muted = true, blocked = false))
        assertEquals(Pair("gui.friends.presence.status.online", "gui.player_options.status.blocked"), SocialList.status(d, muted = true, blocked = true))
        assertEquals(0xFF00FF00.toInt(), SocialList.statusColor(d))
        assertEquals(0xFFA0A0A0.toInt(), SocialList.statusColor(c))
    }

    @Test
    fun `muting toggles and the account block list needs online mode`() {
        val manager = SocialManager()
        assertTrue(manager.toggleMute(a.uuid))
        assertTrue(manager.isMuted(a.uuid))
        assertFalse(manager.toggleMute(a.uuid))
        assertFalse(manager.isMuted(a.uuid))
        manager.accountBlocked = { it == b.uuid }
        assertFalse(SocialSession(manager).isAccountBlocked(b.uuid))
        assertTrue(SocialSession(manager, { true }).isAccountBlocked(b.uuid))
    }

    @Test
    fun `signed message senders are kept newest first`() {
        val social = SocialSession(SocialManager())
        social.signedMessage(a.uuid, "zoe")
        social.signedMessage(b.uuid, "!bob")
        assertEquals(listOf(b.uuid, a.uuid), social.messageSenders().map { it.first })
    }
}
