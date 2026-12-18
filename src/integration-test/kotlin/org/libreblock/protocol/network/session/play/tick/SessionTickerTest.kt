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

package org.libreblock.protocol.network.session.play.tick

import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.tutorial.Tutorial
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.TutorialHost
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.SessionTestUtil.setDeferred
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.packets.c2s.common.PongC2SP
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["network"], singleThreaded = true)
class SessionTickerTest {
    private val tickMethod = SessionTicker::class.java.getDeclaredMethod("tick").apply { isAccessible = true }

    private val runMethod = SessionTicker::class.java.getDeclaredMethod("run").apply { isAccessible = true }

    private fun tick(ticker: SessionTicker) {
        tickMethod.invoke(ticker)
    }

    fun `a paused game keeps the level tick interval`() {
        val session = createSession()
        session.world.loaded = true
        session.world.ticks.state(10.0f, false)
        session.world.ticks.tick()
        val ticker = SessionTicker(session)
        val previous = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = true
            runMethod.invoke(ticker)
            assertEquals(TickTimer.GAME.target, 100.0f)
        } finally {
            TickTimer.GAME.paused = previous
            session.world.ticks.state(20.0f, false)
            runMethod.invoke(ticker)
        }
    }

    fun `a tick without a level clears the spectated effect`() {
        val session = createSession()
        val ticker = SessionTicker(session).apply { init() }
        session.world.loaded = true
        session.camera.effect.choose(minecraft("creeper"))
        tick(ticker)
        assertEquals(session.camera.effect.requested, minecraft("creeper"))
        session.world.loaded = false
        tick(ticker)
        assertNull(session.camera.effect.id)
        assertEquals(session.camera.effect.active, false)
    }

    fun `paused ticks still tick interactions`() {
        val player = create(floor = true)
        val session = player.session
        val interactions = session.camera.interactions
        session.world[BlockPosition(0, 65, 2)] = stone(session)
        interactions.use.start()
        interactions.missTime = 0
        interactions.screen = { true }
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = true
            tick(ticker)
            assertEquals(interactions.use.delay, 3)
            assertEquals(interactions.missTime, 10000)
            assertEquals((session.camera.target.target as? BlockTarget)?.blockPosition, BlockPosition(0, 65, 2))
        } finally {
            TickTimer.GAME.paused = previous
            interactions.screen = { false }
        }
    }

    /** The look event runs in every client tick, paused or not, after picking. */
    fun `paused ticks still pass the target to the tutorial`() {
        val player = create(floor = true)
        val session = player.session
        val stone = stone(session)
        session.world[BlockPosition(0, 65, 2)] = stone
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(minecraft("completes_find_tree_tutorial") to Tag<RegistryItem>(setOf(stone.block))))))
        val tutorial = Tutorial.instance
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        try {
            tutorial.host = TutorialHost(session, ToastsElement(GuiRenderTestUtil.create()))
            tutorial.set(Tutorial.Steps.FIND_TREE, false)
            TickTimer.GAME.paused = true
            tick(ticker)
            assertTrue(tutorial.step is Tutorial.PunchTree)
        } finally {
            TickTimer.GAME.paused = previous
            tutorial.host = null
            tutorial.set(Tutorial.Steps.NONE, false)
        }
    }

    fun `tutorial survival follows the local game mode`() {
        val session = createSession()
        val host = TutorialHost(session, ToastsElement(GuiRenderTestUtil.create()))
        session.player.localGamemode = Gamemodes.SURVIVAL
        session.player.testEntryGamemode(Gamemodes.CREATIVE)
        assertTrue(host.survival)
        session.player.localGamemode = Gamemodes.CREATIVE
        session.player.testEntryGamemode(Gamemodes.SURVIVAL)
        assertTrue(!host.survival)
    }

    fun `loading screen skips interactions`() {
        val player = create(floor = true)
        val session = player.session
        val interactions = session.camera.interactions
        session.world[BlockPosition(0, 65, 2)] = stone(session)
        interactions.use.start()
        interactions.press(Keys.DROP)
        player.items.hotbar = 1
        session.packets()
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        try {
            session.load.start(WorldLoadReasons.OTHER)
            TickTimer.GAME.paused = false
            tick(ticker)
            assertEquals(interactions.use.delay, 4)
            assertNull(session.camera.target.target)
            assertTrue(session.packets().isEmpty())
        } finally {
            session.load.stop()
            TickTimer.GAME.paused = previous
        }
    }

    fun `unloaded level skips level interactions`() {
        val player = create(floor = true)
        val session = player.session
        val interactions = session.camera.interactions
        session.world[BlockPosition(0, 65, 2)] = stone(session)
        session.world.loaded = false
        interactions.press(Keys.DROP)
        player.items.hotbar = 1
        interactions.screen = { false }
        session.packets()
        interactions.tick()
        assertNull(session.camera.target.target)
        assertTrue(session.packets().isEmpty())
    }

    /** A paused singleplayer game does not tick the connection, so deferred packets wait. */
    fun `a paused game does not flush deferred packets`() {
        val session = createSession()
        var stalled = true
        val deferred = DeferredPackets({ stalled }) {}
        setDeferred(session, deferred)
        deferred.send(PongC2SP(1), now = 0L)
        stalled = false
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = true
            tick(ticker)
            assertEquals(deferred.size, 1)
            TickTimer.GAME.paused = false
            tick(ticker)
            assertEquals(deferred.size, 0)
        } finally {
            TickTimer.GAME.paused = previous
        }
    }
}
