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

package org.libreblock.gui.rendering.gui.gui.screen.menu.world

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.abilities.Gamemodes.ADVENTURE
import org.libreblock.data.abilities.Gamemodes.CREATIVE
import org.libreblock.data.abilities.Gamemodes.SPECTATOR
import org.libreblock.data.abilities.Gamemodes.SURVIVAL
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostOptionsSpec as Host
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsSpec as Spec

/** Test vectors of spec ui/lan-host statements 7 to 33. */
class HostOptionsSpecTest {
    private var nextFree = 40000
    private val taken = mutableSetOf(8080)
    private var hostAccess = false
    private var hostForce = true

    private fun state(
        default: Gamemodes = SURVIVAL,
        personal: Gamemodes? = SURVIVAL,
        commands: Boolean = false,
        published: Boolean = false,
        port: Int = 0,
        hardcore: Boolean = false,
        level: Int = if (commands) 4 else 0,
        demo: Boolean = false,
    ) = Host.State(
        Host.Initial(default, personal, commands, published, port, hostAccess, hostForce, hardcore, demo),
        level,
        hostAccess = { hostAccess },
        hostForce = { hostForce },
        free = { nextFree++ },
        available = { it !in taken },
    )

    private fun parse(text: String, current: Int = 30000, initial: Int = 0) = Host.parsePort(text, current, initial, { 41000 }, { it !in taken })

    private fun Host.State.apply(difficulty: Spec.State = Spec.State(Difficulties.NORMAL, false)) = Host.apply(difficulty, this)

    @Test
    fun `content and scroll area at 427 by 240`() {
        val content = Spec.contentHeight(hosted = true, personal = true)
        assertEquals(218, content)
        assertEquals(324, Spec.GRID_WIDTH + 2 * Spec.PADDING)
        assertEquals(41, Spec.scrollX(427))
        assertEquals(174, Spec.scrollHeight(240))
        assertEquals(51, Spec.scrollX(427) + Spec.RESERVE)
        assertEquals(44, Spec.maxScroll(240, content))
        assertEquals(194, Spec.contentHeight(hosted = true, personal = false))
        assertEquals(20, Spec.maxScroll(240, 194))
        // one row less than the spec: LibreBlock has no chat restrictions button
        assertEquals(57, Spec.contentHeight(hosted = false, personal = false))
    }

    @Test
    fun `general and multiplayer grid rows`() {
        assertEquals(listOf(41, 62, 86, 110, 134), (0..4).map { Spec.rowY(it, 0) })
        assertEquals(59, Spec.columnX(427, 0))
        assertEquals(217, Spec.columnX(427, 1))
        assertEquals(347, Spec.columnX(427, 1) + Spec.DIFFICULTY_WIDTH)
        val grid = Spec.multiplayerGrid(personal = true)
        assertEquals(178, Spec.rowY(0, 0, grid))
        assertEquals(199, Spec.rowY(1, 0, grid))
        assertEquals(223, Spec.rowY(2, 0, grid))
        assertEquals(190, Spec.sectionX(427, 38 + 8))
        val footer = ScreenSpec.HeaderFooter(427, 240, Spec.HEADER, Spec.FOOTER)
        assertEquals(59, footer.centerX(308))
        assertEquals(214, footer.footerButtonY)
        assertEquals(12, footer.titleY)
        assertEquals(207, 240 - Spec.FOOTER)
        assertEquals(86, Spec.rowY(2, 0))
    }

    @Test
    fun `visibility and scrolling`() {
        val grid = Spec.multiplayerGrid(personal = true)
        assertTrue(Spec.rowY(2, 0, grid) > 207)
        assertEquals(179, Spec.rowY(2, 44, grid))
        assertEquals(-3, Spec.rowY(0, 44))
        assertTrue(Spec.rowY(0, 44) + Spec.SECTION_HEIGHT < Spec.HEADER)
        assertEquals(18, Spec.rowY(1, 44))
        val bar = ScrollArea(41, 33, 344, 174, 218)
        assertEquals(379, bar.barX)
        assertEquals(138, bar.handleHeight)
        assertEquals(33, bar.handleTop)
        bar.amount = 44.0
        assertEquals(69, bar.handleTop)
        assertEquals(Pair(11, 15), Spec.textureStart(427, 240, 0))
        assertEquals(Pair(11, 25), Spec.textureStart(427, 240, 10))
        assertEquals(308, Spec.scrollX(960))
        assertEquals(474, Spec.scrollHeight(540))
        assertEquals(0, Spec.maxScroll(540, 218))
    }

    @Test
    fun `port parse`() {
        assertEquals(Host.PortParse(true, null, 41000), parse(""))
        assertEquals(Host.PortParse(true, null, 41000), parse("   "))
        assertEquals(Host.PortParse(true, null, 25565), parse("25565"))
        for (text in listOf("1023", "65536", "-1")) assertEquals(Host.PortParse(false, Host.PORT_INVALID, 30000), parse(text))
        for (text in listOf("abc", " 25565", "99999999999")) assertEquals(Host.PortParse(false, Host.PORT_INVALID, 41000), parse(text))
        assertEquals(Host.PortParse(true, null, 25565), parse("+25565"))
        assertEquals(Host.PortParse(false, Host.PORT_UNAVAILABLE, 30000), parse("8080"))
        taken += 51234
        assertEquals(Host.PortParse(true, null, 51234), parse("51234", 51234, 51234))
        assertEquals(Host.PortParse(true, null, 25565), parse("٢٥٥٦٥"))
    }

    @Test
    fun `port box colours and hint`() {
        val state = state()
        assertEquals("", state.boxText)
        assertNull(state.hint)
        assertFalse(state.boxActive)
        state.toggleLan()
        assertTrue(state.boxActive)
        assertEquals(state.port, state.hint)
        state.typed("8080")
        assertFalse(state.boxValid)
        assertEquals(Host.PORT_UNAVAILABLE, state.boxError)
        state.typed("")
        assertTrue(state.boxValid)
        assertEquals(state.port, state.hint)
    }

    @Test
    fun `guest command access and forced mode`() {
        hostAccess = false
        hostForce = true
        var state = state(commands = true)
        assertFalse(state.access.value)
        assertFalse(state.access.active)
        assertEquals(Host.ACCESS_SCOPE, state.access.tooltip)
        assertTrue(state.force.value)
        assertFalse(state.force.active)
        assertEquals(Host.FORCE_SCOPE, state.force.tooltip)

        state = state(commands = false)
        state.toggleLan()
        assertFalse(state.access.value)
        assertFalse(state.access.active)
        assertEquals(Host.ACCESS_COMMANDS, state.access.tooltip)
        assertTrue(state.force.value)
        assertTrue(state.force.active)
        assertEquals(Host.FORCE_ON, state.force.tooltip)

        hostAccess = true
        state = state(commands = true)
        state.toggleLan()
        assertTrue(state.access.value)
        assertTrue(state.access.active)
        assertFalse(state.force.value)
        assertFalse(state.force.active)
        assertEquals(Host.FORCE_COMMANDS, state.force.tooltip)

        hostAccess = false
        hostForce = false
        state = state(commands = true)
        state.toggleLan()
        assertFalse(state.access.value)
        assertTrue(state.access.active)
        assertFalse(state.force.value)
        assertTrue(state.force.active)
        assertEquals(Host.FORCE_OFF, state.force.tooltip)

        state = state(hardcore = true)
        state.toggleLan()
        assertTrue(state.force.value)
        assertFalse(state.force.active)
        assertEquals(Host.FORCE_HARDCORE, state.force.tooltip)
    }

    @Test
    fun `allow cheats off resets game modes`() {
        val state = state(default = CREATIVE, personal = SURVIVAL, commands = true)
        state.cycleDefault(false)
        assertEquals(ADVENTURE, state.default.value)
        state.cyclePersonal(true)
        assertEquals(SPECTATOR, state.personal!!.value)
        state.toggleAllow()
        assertEquals(CREATIVE, state.default.value)
        assertEquals(CREATIVE, state.personal!!.value)
        for (control in listOf(state.default, state.personal!!)) {
            assertFalse(control.active)
            assertEquals(Host.GAME_MODE_OPERATOR, control.tooltip)
        }
        state.toggleAllow()
        assertTrue(state.default.active)
        assertTrue(state.personal!!.active)
        assertEquals(CREATIVE, state.default.value)
        assertEquals(CREATIVE, state.personal!!.value)
        assertEquals(Host.Changes(personalGameMode = CREATIVE), state.changes())
    }

    @Test
    fun `publishing an unpublished world`() {
        var state = state()
        assertFalse(state.apply())
        state.toggleLan()
        assertTrue(state.apply())
        assertEquals(Host.Scope(false, state.hint), state.changes().scope)

        state = state()
        state.toggleLan()
        state.typed("80")
        assertFalse(state.apply())
    }

    @Test
    fun `changing the port of a published world`() {
        taken += 51234
        var state = state(published = true, port = 51234)
        assertEquals("51234", state.boxText)
        assertTrue(state.boxValid)
        assertFalse(state.apply())
        state.typed("51235")
        assertTrue(state.apply())
        assertEquals(Host.Scope(true, 51235), state.changes().scope)

        state = state(published = true, port = 51234)
        state.typed("")
        assertTrue(state.port != 51234)
        assertTrue(state.apply())
        assertEquals(Host.Scope(true, state.port), state.changes().scope)

        state = state(published = true, port = 51234)
        state.toggleLan()
        assertEquals(Host.Scope(true, null), state.changes().scope)
    }

    @Test
    fun `LAN off then on refills the box`() {
        taken += 51234
        hostAccess = false
        hostForce = true
        val state = state(published = true, port = 51234)
        state.toggleLan()
        assertEquals("", state.boxText)
        assertTrue(state.port != 51234)
        assertTrue(state.apply())
        state.toggleLan()
        assertEquals("51234", state.boxText)
        assertEquals(51234, state.port)
        assertFalse(state.apply())
    }

    @Test
    fun `allow commands and LAN in one apply`() {
        val state = state(default = SURVIVAL, personal = SURVIVAL, commands = false)
        state.toggleAllow()
        state.toggleLan()
        state.typed("")
        state.toggleAccess()
        state.cycleDefault(false)
        state.cycleDefault(false)
        state.cyclePersonal(false)
        assertFalse(state.force.value)
        assertEquals(Host.Changes(true, false, ADVENTURE, CREATIVE, true, Host.Scope(false, state.port)), state.changes())
        assertTrue(state.apply())
    }

    @Test
    fun `hardcore and permission rules`() {
        var state = state(hardcore = true, commands = true)
        assertFalse(state.gameRulesActive)
        assertEquals(Host.GAME_RULES_HARDCORE, state.gameRulesTooltip)
        assertEquals(Host.GAME_MODE_HARDCORE, state.default.tooltip)
        assertNull(Spec.groupTooltip(gameMaster = true, locked = false, hardcore = false))
        assertEquals(Spec.HARDCORE_TOOLTIP, Spec.groupTooltip(gameMaster = true, locked = false, hardcore = true))

        state = state(commands = false, level = 0)
        assertFalse(state.gameRulesActive)
        assertEquals(Spec.GAME_RULES_TOOLTIP, state.gameRulesTooltip)
        assertFalse(state.default.active)
        assertEquals(Host.GAME_MODE_OPERATOR, state.personal!!.tooltip)
        state.toggleAllow()
        assertTrue(state.default.active)
        assertTrue(state.personal!!.active)
        assertFalse(state.gameRulesActive)

        state = state(commands = false, level = 4)
        assertTrue(state.default.active)
        assertTrue(state.allow.active)
        assertEquals(Host.ALLOW_TOOLTIP, state.allow.tooltip)
        assertFalse(state(hardcore = true, level = 2).allow.active)
        assertEquals(Host.ALLOW_DISABLED, state(hardcore = true, level = 2).allow.tooltip)
        assertTrue(state(hardcore = true, level = 4).allow.active)
        assertEquals(Host.ALLOW_DEMO, state(demo = true).allow.tooltip)
    }

    @Test
    fun `permission crossing refreshes edit game rules`() {
        val state = state(commands = false, level = 0)
        state.refresh(true, crossing = true)
        assertTrue(state.gameRulesActive)
        assertNull(state.gameRulesTooltip)
        assertTrue(state.default.active)
        state.refresh(false, crossing = true)
        assertFalse(state.gameRulesActive)
    }

    @Test
    fun `latent command access counts after a change`() {
        hostAccess = true
        val state = state()
        assertFalse(state.access.value)
        state.toggleAllow()
        state.toggleAllow()
        assertTrue(state.apply())
        assertEquals(false, state.changes().commandAccess)
    }

    @Test
    fun `host game mode changes`() {
        var state = state(personal = SURVIVAL, commands = true)
        state.hostPersonal(CREATIVE)
        assertEquals(CREATIVE, state.personal!!.value)
        assertEquals(SURVIVAL, state.pendingPersonal)
        state.toggleLan()
        state.toggleLan()
        assertTrue(state.apply())
        assertEquals(SURVIVAL, state.changes().personalGameMode)

        state = state(hardcore = true)
        assertEquals(Host.GAME_MODE_HARDCORE, state.personal!!.tooltip)
        state.hostPersonal(SPECTATOR)
        assertEquals(SPECTATOR, state.personal!!.value)
        assertFalse(state.personal!!.active)
        assertEquals(Host.PERSONAL_TOOLTIP, state.personal!!.tooltip)

        state = state(commands = true)
        state.toggleAllow()
        assertEquals(Host.GAME_MODE_OPERATOR, state.default.tooltip)
        state.hostDefault(ADVENTURE)
        assertEquals(ADVENTURE, state.default.value)
        assertFalse(state.default.active)
        assertEquals(Host.DEFAULT_TOOLTIP, state.default.tooltip)
        state.toggleAllow()
        state.toggleAllow()
        assertEquals(Host.GAME_MODE_OPERATOR, state.default.tooltip)
    }

    @Test
    fun `difficulty changes alone`() {
        val state = state()
        val difficulty = Spec.State(Difficulties.NORMAL, false)
        assertFalse(state.apply(difficulty))
        difficulty.cycle(false)
        assertTrue(state.apply(difficulty))
        assertEquals(Host.Changes(), state.changes())
        assertFalse(Host.Changes().any)
        assertTrue(state.changes().copy(difficulty = difficulty.changedDifficulty).any)
        difficulty.cycle(true)
        assertFalse(state.apply(difficulty))
        difficulty.toggleLock()
        assertTrue(state.apply(difficulty))
        assertTrue(difficulty.asksLock)
    }

    @Test
    fun `published by command on a port below 1024`() {
        val state = state(published = true, port = 80)
        assertEquals("80", state.boxText)
        assertFalse(state.boxValid)
        assertEquals(Host.PORT_INVALID, state.boxError)
        assertEquals(80, state.port)
        val difficulty = Spec.State(Difficulties.NORMAL, false)
        difficulty.cycle(false)
        assertFalse(state.apply(difficulty))
        state.toggleLan()
        assertEquals("", state.boxText)
        assertTrue(state.boxValid)
        assertTrue(state.apply(difficulty))
        assertEquals(Host.Scope(true, null), state.changes().scope)
    }

    @Test
    fun `scope change messages`() {
        val t: (String, Array<out Any?>) -> org.libreblock.data.text.ChatComponent = { key, data -> org.libreblock.data.text.TextComponent(key + data.joinToString(",", "(", ")") { (it as? org.libreblock.data.text.ChatComponent)?.message ?: it.toString() }) }
        assertEquals(listOf("${Host.STARTED}(chat.square_brackets(51234))"), HostedWorld.messages(t, Host.Scope(false, 51234), true).map { it.message })
        assertEquals(listOf("${Host.STOPPED}()", "${Host.STARTED}(chat.square_brackets(51235))"), HostedWorld.messages(t, Host.Scope(true, 51235), true).map { it.message })
        assertEquals(listOf("${Host.STOPPED}()"), HostedWorld.messages(t, Host.Scope(true, null), false).map { it.message })
        assertEquals(listOf("${Host.FAILED}()"), HostedWorld.messages(t, Host.Scope(false, 51234), false).map { it.message })
    }

    @Test
    fun `host values read after building count as read at building`() {
        hostAccess = false
        hostForce = true
        val state = state(commands = true, published = true, port = 51234)
        assertTrue(state.force.value)
        hostForce = false
        state.hostGuests(false, false)
        assertFalse(state.force.value)
        assertEquals(Host.FORCE_OFF, state.force.tooltip)
        assertFalse(state.initialForce)
        assertFalse(state.changes().any)
        hostAccess = true
        state.hostGuests(true, false)
        assertTrue(state.access.value)
        assertTrue(state.initialAccess)
        assertFalse(state.force.value)
        assertEquals(Host.FORCE_COMMANDS, state.force.tooltip)
        assertFalse(state.changes().any)
    }

    @Test
    fun `host values read anew after a change`() {
        hostAccess = false
        hostForce = true
        val state = state(commands = true)
        state.toggleLan()
        assertTrue(state.force.value)
        hostForce = false
        state.hostReread(all = true)
        assertFalse(state.force.value)
        assertEquals(false, state.changes().forcedGameMode)
        state.toggleAccess()
        assertTrue(state.access.value)
        state.toggleAccess()
        hostForce = true
        hostAccess = true
        state.hostReread(all = false)
        assertTrue(state.force.value)
        assertFalse(state.access.value)
        assertEquals(Host.FORCE_ON, state.force.tooltip)
    }

    @Test
    fun `forced game mode chosen by hand`() {
        hostAccess = false
        hostForce = true
        val state = state(commands = true)
        state.toggleLan()
        assertFalse(state.changes().forceChosen)
        state.toggleForce()
        assertTrue(state.changes().forceChosen)
        assertEquals(false, state.changes().forcedGameMode)
        state.toggleLan()
        assertFalse(state.changes().forceChosen)
    }

    private class RefusingHost(private val takes: Boolean) : org.libreblock.singleplayer.WorldHost {
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        override val hostName = "Player"
        override val published = false
        override val publishedPort: Int? = null
        override val defaultGameMode = SURVIVAL
        override val allowCommands = true
        override val commandAccess = false
        override val forcedGameMode = false
        override fun setDifficulty(difficulty: Difficulties) { calls += "difficulty" }
        override fun setAllowCommands(allow: Boolean) { calls += "allow $allow" }
        override fun setForcedGameMode(forced: Boolean): Boolean { calls += "forced $forced"; return takes }
        override fun setDefaultGameMode(mode: Gamemodes) { calls += "default ${mode.name.lowercase()}" }
        override fun setPersonalGameMode(mode: Gamemodes) { calls += "personal ${mode.name.lowercase()}" }
        override fun setCommandAccess(access: Boolean) { calls += "access $access" }
    }

    /** Applies [changes] to [host] and waits for it; the rejections, then the scope changes that ran. */
    private fun applied(host: RefusingHost, changes: Host.Changes): Pair<List<Boolean>, List<Host.Scope>> {
        val rejected = java.util.concurrent.CopyOnWriteArrayList<Boolean>()
        val scopes = java.util.concurrent.CopyOnWriteArrayList<Host.Scope>()
        val done = java.util.concurrent.CountDownLatch(1)
        HostedWorld.apply(host, changes, {}, { rejected += it }) { scopes += it }
        HostedWorld.read({}, {}) { done.countDown() }
        assertTrue(done.await(10, java.util.concurrent.TimeUnit.SECONDS))
        return rejected to scopes
    }

    @Test
    fun `a refused forced game mode chosen by hand is reported and leaves the publish out`() {
        val publish = Host.Scope(false, 51234)
        var host = RefusingHost(takes = false)
        assertEquals(listOf(true) to emptyList<Host.Scope>(), applied(host, Host.Changes(forcedGameMode = true, defaultGameMode = CREATIVE, scope = publish, forceChosen = true)))
        assertEquals(listOf("forced true", "default creative"), host.calls)

        val unpublish = Host.Scope(true, null)
        assertEquals(listOf(false) to listOf(unpublish), applied(RefusingHost(takes = false), Host.Changes(forcedGameMode = false, scope = unpublish, forceChosen = true)))

        host = RefusingHost(takes = false)
        assertEquals(emptyList<Boolean>() to listOf(publish), applied(host, Host.Changes(forcedGameMode = false, commandAccess = true, scope = publish)))
        assertEquals(listOf("forced false", "access true"), host.calls)

        assertEquals(emptyList<Boolean>() to listOf(publish), applied(RefusingHost(takes = true), Host.Changes(forcedGameMode = true, scope = publish, forceChosen = true)))
    }
}
