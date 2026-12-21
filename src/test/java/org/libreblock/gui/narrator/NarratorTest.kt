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

import de.bixilon.kutil.os.OSTypes
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NarratorTest {

    private class Recorder(override var active: Boolean = true) : NarratorBackend {
        val log = mutableListOf<String>()
        override fun say(text: String, interrupt: Boolean, volume: Float) {
            log += if (interrupt) "!$text" else text
        }

        override fun clear() {
            log += "clear"
        }
    }

    private fun narrator(mode: NarratorModes, backend: Recorder = Recorder()): Pair<Narrator, Recorder> {
        var current = mode
        return Pair(Narrator(backend, { current }, { current = it }), backend)
    }

    private fun receive(mode: NarratorModes): List<String> {
        val (narrator, backend) = narrator(mode)
        narrator.say(NarratorChannels.CHAT, "player chat")
        narrator.say(NarratorChannels.SYSTEM_CHAT, "system chat")
        narrator.say(NarratorChannels.SYSTEM_QUEUED, "actionbar")
        narrator.say(NarratorChannels.SYSTEM_NOW, "screen")
        return backend.log
    }

    @Test
    fun `chat mode`() {
        assertEquals(listOf("player chat", "system chat"), receive(NarratorModes.CHAT))
    }

    @Test
    fun `system mode`() {
        assertEquals(listOf("system chat", "actionbar", "clear", "!screen"), receive(NarratorModes.SYSTEM))
    }

    @Test
    fun `all and off`() {
        assertEquals(listOf("player chat", "system chat", "actionbar", "clear", "!screen"), receive(NarratorModes.ALL))
        assertEquals(emptyList(), receive(NarratorModes.OFF))
    }

    @Test
    fun `modes step forward and back, wrapping around`() {
        assertEquals(listOf(NarratorModes.ALL, NarratorModes.CHAT, NarratorModes.SYSTEM, NarratorModes.OFF), NarratorModes.entries.map { it.next() })
        assertEquals(listOf(NarratorModes.SYSTEM, NarratorModes.OFF, NarratorModes.ALL, NarratorModes.CHAT), NarratorModes.entries.map { it.previous() })
    }

    @Test
    fun `empty text is never spoken`() {
        val (narrator, backend) = narrator(NarratorModes.ALL)
        narrator.say(NarratorChannels.CHAT, "")
        narrator.sayDirect("")
        assertEquals(emptyList(), backend.log)
    }

    @Test
    fun `modes wrap`() {
        assertEquals(NarratorModes.OFF, NarratorModes.byId(4))
        assertEquals(NarratorModes.SYSTEM, NarratorModes.byId(-1))
        assertEquals(NarratorModes.OFF, NarratorModes.SYSTEM.next())
    }

    @Test
    fun `hotkey uses command on mac and control elsewhere`() {
        assertEquals<Set<KeyCodes>?>(setOf(KeyCodes.KEY_LEFT_CONTROL), NarratorHotkey.binding(OSTypes.LINUX).action[KeyActions.MODIFIER])
        assertEquals<Set<KeyCodes>?>(setOf(KeyCodes.KEY_LEFT_SUPER), NarratorHotkey.binding(OSTypes.MAC).action[KeyActions.MODIFIER])
        assertEquals<Set<KeyCodes>?>(setOf(KeyCodes.KEY_B), NarratorHotkey.binding(OSTypes.MAC).action[KeyActions.PRESS])
    }

    @Test
    fun `hotkey from off`() {
        val (narrator, backend) = narrator(NarratorModes.OFF)
        narrator.translator = { key, _ -> mapOf("options.narrator" to "Narrator", "options.narrator.all" to "Narrates All")[key] ?: key }
        val toasts = mutableListOf<Pair<String, List<String>>>()
        narrator.toast = { title, message -> toasts += Pair(title, message) }
        assertTrue(narrator.hotkey(enabled = true, release = false, typing = false))
        assertEquals(NarratorModes.ALL, narrator.mode)
        assertEquals(listOf("clear", "!Narrator : Narrates All"), backend.log)
        assertEquals(listOf(Pair("narrator.toast.enabled", listOf("options.narrator.all"))), toasts)
    }

    @Test
    fun `switching off skips the queue clear and still speaks`() {
        val (narrator, backend) = narrator(NarratorModes.SYSTEM)
        val toasts = mutableListOf<String>()
        narrator.toast = { title, message -> toasts += title + message }
        narrator.hotkey(enabled = true, release = false, typing = false)
        assertEquals(NarratorModes.OFF, narrator.mode)
        assertEquals(listOf("!options.narrator : options.narrator.off"), backend.log)
        assertEquals(listOf("narrator.toast.disabled[]"), toasts)
    }

    @Test
    fun `hotkey conditions`() {
        val (narrator, _) = narrator(NarratorModes.OFF)
        assertFalse(narrator.hotkey(enabled = false, release = false, typing = false))
        assertFalse(narrator.hotkey(enabled = true, release = true, typing = false))
        assertFalse(narrator.hotkey(enabled = true, release = false, typing = true))
        val (inactive, _) = narrator(NarratorModes.OFF, Recorder(active = false))
        assertFalse(inactive.hotkey(enabled = true, release = false, typing = false))
        assertEquals(NarratorModes.OFF, inactive.mode)
    }

    @Test
    fun `pending speech is cleared whatever the mode`() {
        val (narrator, backend) = narrator(NarratorModes.OFF)
        narrator.sayDirect("prompt")
        narrator.clear()
        narrator.clearPending()
        assertEquals(listOf("!prompt", "clear"), backend.log)
    }

    @Test
    fun `hotkey uses command on apple platforms`() {
        assertEquals(KeyCodes.KEY_LEFT_CONTROL, NarratorHotkey.binding(OSTypes.LINUX).action[KeyActions.MODIFIER]!!.single())
        assertEquals(KeyCodes.KEY_LEFT_SUPER, NarratorHotkey.binding(OSTypes.MAC).action[KeyActions.MODIFIER]!!.single())
        assertEquals(KeyCodes.KEY_B, NarratorHotkey.binding(OSTypes.MAC).action[KeyActions.PRESS]!!.single())
    }

    @Test
    fun `mode change without backend`() {
        val (narrator, _) = narrator(NarratorModes.OFF, Recorder(active = false))
        val toasts = mutableListOf<String>()
        narrator.toast = { title, message -> toasts += title + message }
        narrator.change(NarratorModes.ALL)
        assertEquals(listOf("narrator.toast.disabled[options.narrator.notavailable]"), toasts)
    }

    @Test
    fun `screen schedule`() {
        val schedule = NarrationSchedule()
        schedule.init(1000, keyboard = false)
        schedule.mouseMove(1500)
        assertEquals(2250, schedule.next)
        assertEquals(3000, schedule.suppressUntil)
        assertNull(schedule.poll(2500, true))
        assertNull(schedule.poll(3000, true))
        assertEquals(NarrationTriggers.MOUSE, schedule.poll(3001, true))
        assertEquals(Long.MAX_VALUE, schedule.next)
    }

    @Test
    fun `strict timer checks and keyboard suppression`() {
        val schedule = NarrationSchedule()
        schedule.init(0, keyboard = true)
        schedule.mouseMove(10)
        assertNull(schedule.poll(1_000_000, true))
        schedule.keyboard(100)
        assertNull(schedule.poll(300, true))
        assertNull(schedule.poll(301, false))
        assertEquals(NarrationTriggers.KEYBOARD, schedule.poll(301, true))
    }

    @Test
    fun `hotkey on an open screen`() {
        val schedule = NarrationSchedule()
        schedule.init(0, keyboard = true)
        schedule.enabled(5000, NarrationTriggers.KEYBOARD)
        assertEquals(7000, schedule.next)
        assertEquals(Long.MAX_VALUE, schedule.suppressUntil)
        schedule.keyboard(5000)
        assertEquals(5200, schedule.next)
        assertEquals(Long.MIN_VALUE, schedule.suppressUntil)
    }

    @Test
    fun `widget selection by trigger`() {
        val entries = listOf("W0", "W1")
        val priority = { trigger: NarrationTriggers -> { it: String -> NarrationPriorities.of(focused = it == "W0", hovered = it == "W1", trigger) } }
        val mouse = NarrationSelector<String>().select(entries, NarrationTriggers.MOUSE, priority(NarrationTriggers.MOUSE))!!
        assertEquals("W1", mouse.entry)
        assertEquals(NarrationPriorities.NONE, priority(NarrationTriggers.MOUSE)("W0"))
        val keyboard = NarrationSelector<String>().select(entries, NarrationTriggers.KEYBOARD, priority(NarrationTriggers.KEYBOARD))!!
        assertEquals("W0", keyboard.entry)
        assertEquals(NarrationPriorities.FOCUSED, keyboard.priority)
    }

    @Test
    fun `previous terminal widget is only a fallback`() {
        val selector = NarrationSelector<String>()
        val focused = { name: String -> { it: String -> if (it == name) NarrationPriorities.FOCUSED else NarrationPriorities.NONE } }
        assertEquals("A", selector.select(listOf("A", "B"), NarrationTriggers.SYSTEM, focused("A"))!!.entry)
        assertEquals("A", selector.previous)
        assertEquals("A", selector.select(listOf("A", "B"), NarrationTriggers.SYSTEM, focused("A"))!!.entry)
        val hovered = { it: String -> if (it == "A") NarrationPriorities.FOCUSED else NarrationPriorities.HOVERED }
        assertEquals("B", selector.select(listOf("A", "B"), NarrationTriggers.SYSTEM, hovered)!!.entry)
        assertEquals("A", selector.select(listOf("A", "B"), NarrationTriggers.KEYBOARD, hovered)!!.entry)
        assertNull(selector.select(listOf("A"), NarrationTriggers.SYSTEM) { NarrationPriorities.NONE })
    }

    @Test
    fun `collector order`() {
        val collector = NarrationCollector()
        collector.update {
            it.add(NarrationElements.TITLE, "S")
            it.add(NarrationElements.POSITION, "1 of 2")
            it.add(NarrationElements.USAGE, "U0")
            val nested = it.nest()
            nested.add(NarrationElements.TITLE, "B")
            nested.add(NarrationElements.HINT, "H1")
            nested.add(NarrationElements.USAGE, "U1")
        }
        assertEquals("S. B. 1 of 2. H1. U0. U1", collector.collect(true))
    }

    @Test
    fun `collector empty string`() {
        val collector = NarrationCollector()
        collector.update {
            it.add(NarrationElements.TITLE, "")
            it.add(NarrationElements.USAGE, "U0")
            it.nest().add(NarrationElements.TITLE)
        }
        assertEquals(". U0", collector.collect(true))
    }

    @Test
    fun `collector repeats after a gap`() {
        val collector = NarrationCollector()
        val texts = listOf("X", "X", null, "X")
        val spoken = texts.map { text ->
            collector.update { if (text != null) it.add(NarrationElements.TITLE, text) }
            collector.collect(false)
        }
        assertEquals(listOf("X", "", "", "X"), spoken)
    }

    @Test
    fun `speech dispatcher cancels before it speaks and stays quiet at volume 0`(@TempDir dir: Path) {
        val log = dir.resolve("log")
        val command = dir.resolve("spd-say")
        Files.writeString(command, "#!/bin/sh\nif [ \"$1\" = -C ]; then sleep 0.3; echo cancel >> '$log'; else echo \"$2 $4\" >> '$log'; fi\n")
        command.toFile().setExecutable(true)
        val backend = NarratorBackend.SpeechDispatcher(command.toString())
        backend.say("muted", false, 0.0f)
        backend.clear()
        backend.say("hello", false, 1.0f)
        val deadline = System.currentTimeMillis() + 10_000
        while (Files.readAllLines(log.takeIf { Files.exists(it) } ?: command).lastOrNull() != "100 hello") {
            check(System.currentTimeMillis() < deadline) { "No speech" }
            Thread.sleep(20)
        }
        assertEquals(listOf("cancel", "100 hello"), Files.readAllLines(log))
    }

    private fun command(path: Path, script: String) {
        Files.writeString(path, "#!/bin/sh\n$script\n")
        path.toFile().setExecutable(true)
    }

    private fun await(log: Path, lines: List<String>) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!Files.exists(log) || Files.readAllLines(log) != lines) {
            check(System.currentTimeMillis() < deadline) { "No speech" }
            Thread.sleep(20)
        }
    }

    @Test
    fun `system speech on mac and windows`(@TempDir dir: Path) {
        val mac = dir.resolve("mac.log")
        command(dir.resolve("say"), "printf '%s\\n' \"$1\" >> '$mac'")
        NarratorBackend.system(OSTypes.MAC, dir.toString()).say("hi [[slnc 9]]", false, 0.5f)
        await(mac, listOf("[[volm 0.5]] hi [ [slnc 9]]"))
        NarratorBackend.system(OSTypes.MAC, dir.toString()).say("quiet", false, 0.0001f)
        await(mac, listOf("[[volm 0.5]] hi [ [slnc 9]]", "[[volm 0.00010]] quiet"))

        val windows = dir.resolve("windows.log")
        command(dir.resolve("powershell.exe"), "echo \"\$NARRATOR_VOLUME \$NARRATOR_TEXT\" >> '$windows'")
        val backend = NarratorBackend.system(OSTypes.WINDOWS, dir.toString())
        backend.say("muted", false, 0.0f)
        backend.say("\"ünï\" \$x", false, 0.5f)
        await(windows, listOf("50 \"ünï\" \$x"))

        assertFalse(NarratorBackend.system(OSTypes.LINUX, dir.toString()).active)
    }

    @Test
    fun `an interrupt ends the running line and drops the waiting ones`(@TempDir dir: Path) {
        val log = dir.resolve("log")
        command(dir.resolve("say"), "echo \"$1\" >> '$log'\ncase \"$1\" in *long) exec sleep 60;; esac")
        val backend = NarratorBackend.system(OSTypes.MAC, dir.toString())
        backend.say("long", false, 1.0f)
        await(log, listOf("[[volm 1.0]] long"))
        backend.say("waiting", false, 1.0f)
        backend.say("now", true, 1.0f)
        await(log, listOf("[[volm 1.0]] long", "[[volm 1.0]] now"))
    }
}
