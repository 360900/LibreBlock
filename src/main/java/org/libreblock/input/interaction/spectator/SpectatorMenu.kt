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

package org.libreblock.input.interaction.spectator

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import java.util.*

/** The spectator hotbar menu (spec ui/spectator-menu): at most one open menu and the last selection time in monotonic milliseconds. */
class SpectatorMenu {
    var category: Category? = null
        private set
    var page = 0
        private set
    var selected = -1
        private set
    var lastSelection = 0L
        private set

    val open get() = category != null

    /** The entry in [slot] of the current page (statement 9), null when empty or without a menu. */
    @Synchronized
    fun slot(slot: Int): Entry? = category?.let { slot(it.entries, page, slot) }

    /** Statement 23: the selected entry's name, else the category's prompt; null without a menu. */
    @Synchronized
    fun prompt(language: Translator): ChatComponent? {
        val category = category ?: return null
        return selected.takeIf { it >= 0 }?.let { slot(it) }?.let { name(it, language) } ?: language.forceTranslate(category.prompt)
    }

    @Synchronized
    fun close() {
        category = null
        page = 0
        selected = -1
        lastSelection = 0L
    }

    /** A hotbar key, statement 3. */
    @Synchronized
    fun hotbarKey(slot: Int, now: Long, root: () -> Category, teleport: (UUID) -> Unit) {
        lastSelection = now
        if (category == null) show(root()) else press(slot, teleport)
    }

    /** The spectator hotbar key, statement 4. */
    @Synchronized
    fun spectatorKey(now: Long, root: () -> Category, teleport: (UUID) -> Unit) {
        lastSelection = now
        if (category == null) show(root()) else if (selected >= 0) press(selected, teleport)
    }

    /** The mouse wheel with [wheel] steps, statement 8; false without a menu. */
    @Synchronized
    fun scroll(wheel: Int, now: Long, teleport: (UUID) -> Unit): Boolean {
        if (category == null) return false
        val step = -wheel
        var slot = selected + step
        while (slot in 0 until SLOTS && slot(slot)?.enabled != true) slot += step
        if (slot !in 0 until SLOTS) return true
        press(slot, teleport)
        lastSelection = now
        return true
    }

    /** A frame drawing the spectator hotbar, statement 6: the fade, the menu ended when it is 0 or less. */
    @Synchronized
    fun frame(now: Long): Float {
        if (category == null) return 0.0f
        val fade = fade(now - lastSelection)
        if (fade <= 0.0f) close()
        return fade
    }

    private fun show(category: Category, page: Int = 0) {
        this.category = category
        this.page = page
        this.selected = -1
    }

    /** Statement 5. */
    private fun press(slot: Int, teleport: (UUID) -> Unit) {
        val entry = slot(slot) ?: return
        if (slot != selected || !entry.enabled) {
            selected = slot
            return
        }
        when (entry) {
            is CategoryEntry -> show(entry.category)
            is TeamEntry -> show(Category(players(entry.members), TELEPORT_PROMPT))
            is PageEntry -> page += if (entry.next) 1 else -1
            is PlayerEntry -> teleport(entry.uuid)
            CloseEntry -> close()
        }
    }

    sealed interface Entry {
        val enabled: Boolean
    }

    class Category(val entries: List<Entry>, val prompt: ResourceLocation)

    class CategoryEntry(val name: ResourceLocation, val sprite: String, val category: Category) : Entry {
        override val enabled get() = category.entries.isNotEmpty()
    }

    /** A player of the list: the player-list entry snapshot, with its game mode read live. */
    class PlayerEntry(val uuid: UUID, val player: PlayerAdditional) : Entry {
        val name: String = player.name
        val listed: Boolean = player.listed
        private val snapshotGamemode: Gamemodes = player.gamemode
        internal val eligible: Boolean get() = snapshotGamemode != Gamemodes.SPECTATOR
        override val enabled get() = player.gamemode != Gamemodes.SPECTATOR
    }

    /** A team, statement 14: the team itself, its member snapshot and the icon member. */
    class TeamEntry(val team: Team, val members: List<PlayerEntry>, val icon: PlayerEntry) : Entry {
        override val enabled get() = true
    }

    class PageEntry(val next: Boolean, override val enabled: Boolean) : Entry {
        val name get() = if (next) NEXT_PAGE else PREVIOUS_PAGE
    }

    data object CloseEntry : Entry {
        override val enabled get() = true
    }

    companion object {
        const val SLOTS = 9
        const val VISIBLE_MS = 3000L
        const val TIMEOUT_MS = 5000L
        const val DISABLED_BRIGHTNESS = 0.25f
        val ROOT_PROMPT = minecraft("spectatorMenu.root.prompt")
        val TELEPORT = minecraft("spectatorMenu.teleport")
        val TELEPORT_PROMPT = minecraft("spectatorMenu.teleport.prompt")
        val TEAM_TELEPORT = minecraft("spectatorMenu.team_teleport")
        val TEAM_TELEPORT_PROMPT = minecraft("spectatorMenu.team_teleport.prompt")
        val PREVIOUS_PAGE = minecraft("spectatorMenu.previous_page")
        val NEXT_PAGE = minecraft("spectatorMenu.next_page")
        val CLOSE = minecraft("spectatorMenu.close")
        private val PREVIOUS = PageEntry(false, true)
        private val UUID_ORDER = compareBy<PlayerEntry>({ it.uuid.mostSignificantBits }, { it.uuid.leastSignificantBits })

        /** ui/hud statement 24a: fully visible for 3000 ms, then fading to 0 at 5000 ms. */
        fun fade(elapsed: Long) = ((TIMEOUT_MS - elapsed) / (TIMEOUT_MS - VISIBLE_MS).toFloat()).coerceAtMost(1.0f)

        /** Statement 9. */
        fun slot(entries: List<Entry>, page: Int, slot: Int): Entry? = when {
            slot == 8 -> CloseEntry
            slot == 7 -> PageEntry(true, entries.size > 7 + 6 * page)
            slot == 0 && page > 0 -> PREVIOUS
            else -> entries.getOrNull(slot + 6 * page)
        }

        fun name(entry: Entry, language: Translator): ChatComponent = when (entry) {
            is CategoryEntry -> language.forceTranslate(entry.name)
            is PageEntry -> language.forceTranslate(entry.name)
            CloseEntry -> language.forceTranslate(CLOSE)
            is PlayerEntry -> TextComponent(entry.name)
            is TeamEntry -> entry.team.formatting.name
        }

        fun pages(entries: Int) = if (entries <= 7) 1 else 1 + (entries - 7 + 5) / 6

        /** The non-spectators of [players] sorted by profile UUID (statements 11 and 18). */
        fun players(players: Collection<PlayerEntry>) = players.filter { it.enabled }.sortedWith(UUID_ORDER)

        /** The root category from already snapshotted [entries] and the scoreboard [teams]. */
        fun root(entries: List<PlayerEntry>, teams: Collection<Team>, random: (Int) -> Int = { Random().nextInt(it) }): Category {
            val teleport = Category(entries.filter { it.listed && it.eligible }.sortedWith(UUID_ORDER), TELEPORT_PROMPT)
            val byName = HashMap<String, PlayerEntry>()
            for (entry in entries) byName.putIfAbsent(entry.name, entry)
            val teamEntries = teams.sortedBy { it.name }.mapNotNull { team ->
                val members = team.members.toList().mapNotNull { byName[it] }.filter { it.eligible }
                if (members.isEmpty()) null else TeamEntry(team, members, members[random(members.size)])
            }
            return Category(listOf(
                CategoryEntry(TELEPORT, "spectator/teleport_to_player", teleport),
                CategoryEntry(TEAM_TELEPORT, "spectator/teleport_to_team", Category(teamEntries, TEAM_TELEPORT_PROMPT)),
            ), ROOT_PROMPT)
        }
    }
}
