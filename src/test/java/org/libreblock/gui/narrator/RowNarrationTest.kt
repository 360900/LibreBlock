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

import org.junit.jupiter.api.Test
import org.libreblock.gui.narrator.RowNarration.ServerStates
import kotlin.test.assertEquals

/** Test vectors of spec ui/narration section 6, other lists and rows. */
class RowNarrationTest {
    private val anonymous = Pair("00000000-0000-0000-0000-000000000000", "Anonymous Player")

    private fun texts(block: (NarrationOutput) -> Unit) {
        val collector = NarrationCollector()
        collector.update(NarrationTriggers.SYSTEM, NarrationTexts::english, block)
    }

    @Test
    fun `server rows`() = texts { output ->
        val sample = RowNarration.playerNames(output, listOf(Pair("1", "x"), Pair("2", "y")), 3, anonymous)
        assertEquals("Selected: A. Online. Ping 42 milliseconds. Message of the day: Hi. 3 out of 20 players online. x, y, ... and 1 more ...", RowNarration.server(output, "A", ServerStates.ONLINE, 42, "Hi", null, Pair(3, 20), sample))
        val anonymousSample = RowNarration.playerNames(output, listOf(anonymous, Pair("3", "z")), 2, anonymous)
        assertEquals("Selected: A. Online. Ping 5 milliseconds. Message of the day: Hi. 2 out of 2 players online. Anonymous Player, z", RowNarration.server(output, "A", ServerStates.ONLINE, 5, "Hi", null, Pair(2, 2), anonymousSample))
        assertEquals("Selected: A. Online. Ping 5 milliseconds. Message of the day: Hi. 7 out of 20 players online. ", RowNarration.server(output, "A", ServerStates.ONLINE, 5, "Hi", null, Pair(7, 20), RowNarration.playerNames(output, emptyList(), 7, anonymous)))
        assertEquals("Selected: A. (no connection)", RowNarration.server(output, "A", ServerStates.UNREACHABLE, 0, null, null, null, emptyList()))
        assertEquals("Selected: A. Online. Ping 0 milliseconds. Message of the day: null", RowNarration.server(output, "A", ServerStates.ONLINE, 0, null, null, null, emptyList()))
        assertEquals("Selected: A. Incompatible version!. Server version: 1.0. Message of the day: Hi", RowNarration.server(output, "A", ServerStates.INCOMPATIBLE, 0, "Hi", "1.0", null, emptyList()))
        assertEquals("Selected: A. Pinging...", RowNarration.server(output, "A", ServerStates.PINGING, 0, null, null, null, emptyList()))
        assertEquals("Selected: LAN World Hello", RowNarration.lan(output, "Hello"))
    }

    @Test
    fun `key bind buttons`() = texts { output ->
        val attack = output.tr("key.attack")
        val left = output.tr("key.mouse.left")
        assertEquals("Attack/Destroy is bound to [ Left Button ] button", RowNarration.keyBind(output, attack, left, conflict = true, rebinding = false))
        assertEquals("Attack/Destroy is bound to > [ Left Button ] < button", RowNarration.keyBind(output, attack, left, conflict = true, rebinding = true))
        assertEquals("Attack/Destroy is not bound", RowNarration.keyBind(output, attack, null, conflict = false, rebinding = false))
        assertEquals("Reset Attack/Destroy button", output.tr("narrator.controls.reset", attack))
    }

    @Test
    fun `debug entry button`() = texts { output ->
        assertEquals("fps: Currently off: Always", RowNarration.debugButton(output, "fps", false, RowNarration.DebugStates.NEVER, output.tr("debug.options.always")))
        assertEquals("§ofps: Currently off: Always", RowNarration.debugButton(output, "fps", true, RowNarration.DebugStates.NEVER, "Always"))
        val pass = NarrationCollector()
        pass.update(NarrationTriggers.MOUSE, NarrationTexts::english) {
            WidgetNarration.widgetRow(it, { o ->
                o.add(NarrationElements.TITLE, RowNarration.debugButton(o, "fps", false, RowNarration.DebugStates.NEVER, "Always"))
                o.add(NarrationElements.USAGE, o.tr("narration.cycle_button.usage.hovered", "Always"))
            }, 2, 3, 0, 1)
        }
        assertEquals("fps: Currently off: Always. Selected row element 3 out of 3. Left-click to switch to Always", pass.collect(true))
    }

    @Test
    fun `report and chat selection rows`() = texts { output ->
        assertEquals("T: D", RowNarration.reportReason(output, "T", "D"))
        assertEquals("Alex said: hi at t", RowNarration.chatMessage(output, "Alex", "hi", "t", ticked = false))
        assertEquals("Selected: Alex said: hi at t", RowNarration.chatMessage(output, "Alex", "hi", "t", ticked = true))
    }

    @Test
    fun `statistics rows`() = texts { output ->
        assertEquals("Selected: Jumps 12", RowNarration.generalStat(output, "Jumps", "12"))
        assertEquals("Selected: You killed 2 Zombies. Zombie killed you 1 time", RowNarration.mobStat(output, "You killed 2 Zombies", "Zombie killed you 1 time"))
        val pass = NarrationCollector()
        pass.update(NarrationTriggers.MOUSE, NarrationTexts::english) { RowNarration.statColumn(it, "Mined", false) }
        assertEquals("Mined button. Mined. Left-click to activate", pass.collect(true))
    }
}
