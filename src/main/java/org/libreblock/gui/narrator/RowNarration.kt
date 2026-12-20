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

package org.libreblock.gui.narrator

import org.libreblock.gui.narrator.WidgetNarration.join

/** Row and button texts of lists and rows (spec ui/narration section 6). */
object RowNarration {
    enum class ServerStates { PINGING, UNREACHABLE, INCOMPATIBLE, ONLINE }

    fun select(output: NarrationOutput, text: String) = output.tr("narrator.select", text)

    /** Statement 41: a saved server row; [players] is the online and maximum count when the status gave one, [names] the player-name list. */
    fun server(output: NarrationOutput, name: String, state: ServerStates, ping: Long, motd: String?, version: String?, players: Pair<Int, Int>?, names: List<String>): String {
        val status = when (state) {
            ServerStates.PINGING -> output.tr("multiplayer.status.pinging")
            ServerStates.UNREACHABLE -> output.tr("multiplayer.status.no_connection")
            ServerStates.INCOMPATIBLE -> join(output.tr("multiplayer.status.incompatible"), output.tr("multiplayer.status.version.narration", version), output.tr("multiplayer.status.motd.narration", motd))
            ServerStates.ONLINE -> {
                val parts = mutableListOf(output.tr("multiplayer.status.online"), output.tr("multiplayer.status.ping.narration", ping), output.tr("multiplayer.status.motd.narration", motd))
                if (players != null) parts += listOf(output.tr("multiplayer.status.player_count.narration", players.first, players.second), names.joinToString(", "))
                join(*parts.toTypedArray())
            }
        }
        return join(select(output, name), status)
    }

    /** Statement 41: the player-name list built when the status answer arrives. */
    fun playerNames(output: NarrationOutput, sample: List<Pair<String, String>>, online: Int, anonymous: Pair<String, String>): List<String> {
        if (sample.isEmpty()) return emptyList()
        val names = sample.map { if (it == anonymous) output.tr("multiplayer.status.anonymous_player") else it.second }
        return if (sample.size < online) names + output.tr("multiplayer.status.and_more", online - sample.size) else names
    }

    /** Statement 41: a LAN row. */
    fun lan(output: NarrationOutput, motd: String) = select(output, output.tr("lanServer.title") + " " + motd)

    /** Statement 43: the key label wrapped while it conflicts and while it is being rebound. */
    fun keyLabel(key: String, conflict: Boolean, rebinding: Boolean): String {
        val label = if (conflict) "[ $key ]" else key
        return if (rebinding) "> $label <" else label
    }

    /** Statement 43: the change button title. */
    fun keyBind(output: NarrationOutput, action: String, key: String?, conflict: Boolean, rebinding: Boolean) =
        if (key == null) output.tr("narrator.controls.unbound", action) else output.tr("narrator.controls.bound", action, WidgetNarration.buttonTitle(output, keyLabel(key, conflict, rebinding)))

    /** Statement 44: a general statistics row. */
    fun generalStat(output: NarrationOutput, name: String, value: String) = select(output, "$name $value")

    /** Statement 44: a mob statistics row. */
    fun mobStat(output: NarrationOutput, kills: String, killedBy: String) = select(output, join(kills, killedBy))

    /** An item statistics column header button, hinted by its column name. */
    fun statColumn(output: NarrationOutput, name: String, focused: Boolean) = WidgetNarration.button(output, WidgetNarration.buttonTitle(output, name), true, focused, name)

    enum class DebugStates(val key: String) {
        ALWAYS("debug.entry.currently.alwaysOn"),
        IN_OVERLAY("debug.entry.currently.inOverlay"),
        NEVER("debug.entry.currently.never"),
    }

    /** Statement 45: a debug option value button, with no "button" suffix; [restricted] entries keep their `§o` prefix. */
    fun debugButton(output: NarrationOutput, entry: String, restricted: Boolean, state: DebugStates, text: String) = output.tr("options.generic_value", output.tr(state.key, if (restricted) "§o$entry" else entry), text)

    /** Statement 46b. */
    fun reportReason(output: NarrationOutput, title: String, description: String) = output.tr("gui.abuseReport.reason.narration", title, description)

    /** Statement 46b. */
    fun chatMessage(output: NarrationOutput, sender: String, content: String, time: String, ticked: Boolean) = output.tr("gui.chatSelection.message.narrate", sender, content, time).let { if (ticked) select(output, it) else it }
}
