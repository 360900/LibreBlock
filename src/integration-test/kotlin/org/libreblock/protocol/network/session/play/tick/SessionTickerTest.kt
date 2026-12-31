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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.concurrent.schedule.QueuedTask
import org.libreblock.util.MonotonicClock
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.tutorial.Tutorial
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.border.WorldBorder
import org.libreblock.data.world.border.area.BorderArea
import org.libreblock.data.world.border.area.StaticBorderArea
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.TutorialHost
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.local.LocalConnection
import org.libreblock.local.generator.VoidGenerator
import org.libreblock.local.storage.MemoryStorage
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.SessionTestUtil.setDeferred
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.common.PongC2SP
import org.libreblock.protocol.packets.c2s.play.ClientTickEndC2SP
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.PositionRotationC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.HotbarSlotC2SP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.ReconfigureS2CP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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

    fun `client ticks are driven from the terrain loading screen on`() {
        val session = createSession()
        session.state = PlaySessionStates.JOINING
        val ticker = SessionTicker(session)
        ticker.init()
        try {
            assertFalse(ticker.driving)
            for (state in listOf(PlaySessionStates.SPAWNING, PlaySessionStates.PLAYING, PlaySessionStates.SPAWNING)) {
                session.state = state
                assertTrue(ticker.driving)
            }
        } finally {
            session.state = PlaySessionStates.DISCONNECTED
        }
        assertFalse(ticker.driving)
    }

    /** A session without a window sleeps until its next tick instead of polling. */
    fun `a session that is not drawn wakes up for its next tick`() {
        val session = createSession()
        session.state = PlaySessionStates.JOINING
        val ticker = SessionTicker(session)
        val ticks = AtomicInteger()
        ticker += Runnable { ticks.incrementAndGet() }
        ticker.init()
        val driver = SessionTicker::class.java.getDeclaredField("driver").apply { isAccessible = true }
        val run = SessionTicker::class.java.getDeclaredMethod("run").apply { isAccessible = true }
        val nanos = MonotonicClock::class.java.getDeclaredField("frozenNanos").apply { isAccessible = true }
        MonotonicClock.freeze()
        val start = MonotonicClock.millis
        try {
            session.state = PlaySessionStates.SPAWNING
            for (time in 0L until 1000L step 10L) {
                nanos.set(MonotonicClock, (start + time) * 1_000_000L)
                run.invoke(ticker) // the scheduler may run it as well: the time stands still, so nothing changes
                val rest = 50L - time % 50L
                assertTrue((driver.get(ticker) as QueuedTask).delay.inWholeMilliseconds in rest..rest + 1L, "after $time ms")
            }
            assertEquals(ticks.get(), 19)
        } finally {
            session.state = PlaySessionStates.DISCONNECTED
            MonotonicClock.unfreeze()
        }
        assertNull(driver.get(ticker))
    }

    fun `level time and sky darkening update at the start of a tick even while frozen`() {
        val session = createSession(1)
        val overworld = minecraft("overworld")
        session.registries.worldClock.addItem(overworld, 0)
        val world = session.world
        world.dimension = DimensionProperties(skyLight = true, defaultClock = overworld)
        world.name = overworld
        world.create()
        world.weather = WorldWeather.SUNNY.withRain(1.0f)
        val position = BlockPosition(0, 64, 0)
        val state = LevelEventTestUtil.state(session, "stone")
        world[position] = state
        var blockAge = -1L
        var blockDarkening = -1
        world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = object : BlockEntity(session, position, state) {
            override fun tick() {
                blockAge = world.time.age
                blockDarkening = world.environment.skyDarkening
            }
        }
        var borderAge = -1L
        var borderDarkening = -1
        world.border.area = object : BorderArea by StaticBorderArea(world.border, WorldBorder.DEFAULT_SIZE) {
            override fun tick(): BorderArea {
                borderAge = world.time.age
                borderDarkening = world.environment.skyDarkening
                return this
            }
        }
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = false
            tick(ticker)
            assertEquals(blockAge, 0L)
            assertEquals(blockDarkening, 0)
            assertEquals(borderAge, 1L)
            assertEquals(borderDarkening, 3)
            world.weather = WorldWeather.SUNNY
            world.ticks.state(20.0f, true)
            tick(ticker)
            assertEquals(world.time.age, 1L)
            assertEquals(world.environment.skyDarkening, 0)
        } finally {
            TickTimer.GAME.paused = previous
        }
    }

    /** One client tick runs entities and block entities, then the music and sound engine, then the tutorial and the level. */
    fun `music and sound engine tick between the block entities and the tutorial and level tick`() {
        val session = createSession(1)
        val world = session.world
        world.loaded = true
        val tutorial = Tutorial.instance
        val joined = GameOptionsManager.options.joinedFirstServer
        val wasJoined = joined.value
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        try {
            joined.set(true)
            tutorial.host = TutorialHost(session, ToastsElement(GuiRenderTestUtil.create()))
            tutorial.set(Tutorial.Steps.MOVEMENT, false)
            val movement = tutorial.step as Tutorial.Movement
            val order = mutableListOf<String>()
            world.audio = object : AbstractAudioPlayer {
                override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = Unit
                override fun playLevel(sound: ResourceLocation, position: Vec3d?, category: SoundCategories, volume: Float, pitch: Float, attenuation: SoundAttenuation, delay: Int, seed: Long?) = Unit
                override fun play(sound: SoundInstance) = Unit
                override fun tick(paused: Boolean) {
                    order += if (movement.waiting == 0) "engine" else "engine after the tutorial"
                }

                override fun stopAll() = Unit
                override fun stop(sound: ResourceLocation) = Unit
            }
            val position = BlockPosition(0, 64, 0)
            val state = LevelEventTestUtil.state(session, "stone")
            world[position] = state
            world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = object : BlockEntity(session, position, state) {
                override fun tick() {
                    order += "block entity"
                }
            }
            world.border.area = object : BorderArea by StaticBorderArea(world.border, WorldBorder.DEFAULT_SIZE) {
                override fun tick(): BorderArea {
                    order += "level"
                    return this
                }
            }
            TickTimer.GAME.paused = false
            tick(ticker)
            assertEquals(order, listOf("block entity", "engine", "level"))
            assertEquals(movement.waiting, 1)
        } finally {
            TickTimer.GAME.paused = previous
            tutorial.host = null
            tutorial.set(Tutorial.Steps.NONE, false)
            joined.set(wasJoined)
        }
    }

    fun `display tick reads the world age and sky darkening of its own tick`() {
        val session = createSession(1)
        val world = session.world
        world.loaded = true
        world.dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.SKY_LIGHT_LEVEL to AttributeModifier.Override(4.0f))))
        world.updateTime(41L)
        val ticker = SessionTicker(session).apply { init() }
        val seen = mutableSetOf<Pair<Long, Int>>()
        LevelEventTestUtil.setRandom(session, object : Random() {
            override fun nextInt(bound: Int): Int {
                if (bound == 32) seen += world.time.age to world.environment.skyDarkening
                return 0
            }
        })
        val previous = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = false
            tick(ticker)
            assertEquals(seen, setOf(42L to 11))
        } finally {
            TickTimer.GAME.paused = previous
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

    /** The renderer tick runs only while a level is loaded: not during reconfiguration, again once a login creates the level. */
    fun `renderer ticks wait for a level after reconfiguration`() {
        val session = createSession()
        session::util.forceSet(SessionUtil(session))
        session.world.loaded = true
        val ticker = SessionTicker(session).apply { init() }
        var ticks = 0
        ticker.registerRenderer { ticks++ }
        val previous = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = false
            tick(ticker)
            assertEquals(ticks, 1)
            read(session, "", ::ReconfigureS2CP).handle(session)
            tick(ticker)
            assertEquals(ticks, 1)
            session.world.create()
            tick(ticker)
            assertEquals(ticks, 2)
        } finally {
            TickTimer.GAME.paused = previous
        }
    }

    /** Without a level the attributes have their defaults, before the first login as well as while the session is configured again. */
    fun `environment attributes keep their defaults until a tick with a level`() {
        val session = createSession()
        session::util.forceSet(SessionUtil(session))
        val environment = session.world.environment
        val fog = EnvironmentAttributes.FOG_START
        environment.camera = { Vec3d.EMPTY }
        fun level() {
            session.world.dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(fog to AttributeModifier.Override(10.0f))))
        }
        level()
        session.world.loaded = false
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        fun assertStarts() {
            repeat(3) {
                assertEquals(environment[fog, 0.5f], fog.default)
                tick(ticker)
            }
            assertEquals(environment[fog, 0.5f], fog.default)
            session.world.create()
            level()
            assertEquals(environment[fog, 0.5f], fog.default)
            tick(ticker)
            assertEquals(environment[fog, 0.5f], 10.0f)
        }
        try {
            TickTimer.GAME.paused = false
            assertStarts()
            read(session, "", ::ReconfigureS2CP).handle(session)
            assertStarts()
        } finally {
            TickTimer.GAME.paused = previous
        }
    }

    /** While the session is configured again there is no local player: nothing moves and no play movement is sent. */
    fun `local player does not tick during reconfiguration`() {
        val player = create(floor = true)
        val session = player.session
        session::util.forceSet(SessionUtil(session))
        session.world.loaded = true
        player.physics().sendMovement()
        session.packets()
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = false
            read(session, "", ::ReconfigureS2CP).handle(session)
            session.packets()
            player.forceTeleport(player.physics.position + Vec3d(0.0, 3.0, 0.0))
            val position = player.physics.position
            tick(ticker)
            assertEquals(player.physics.position, position)
            val network = session.connection as TestNetwork
            assertTrue(generateSequence { network.take() }.none { it is PositionC2SP || it is PositionRotationC2SP })
        } finally {
            TickTimer.GAME.paused = previous
        }
    }

    fun `renderer ticks run once a local world has loaded`() {
        val session = createSession()
        session::util.forceSet(SessionUtil(session))
        session.world.loaded = false
        LocalConnection({ VoidGenerator }, { MemoryStorage(it) }).apply { detach() }.connect(session)
        val ticker = SessionTicker(session).apply { init() }
        var ticks = 0
        ticker.registerRenderer { ticks++ }
        val previous = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = false
            tick(ticker)
            assertEquals(ticks, 1)
        } finally {
            TickTimer.GAME.paused = previous
        }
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

    fun `loading screen still ticks interactions`() {
        val player = create(floor = true)
        val session = player.session
        val interactions = session.camera.interactions
        session.world[BlockPosition(0, 65, 2)] = stone(session)
        interactions.use.start()
        interactions.press(Keys.DROP)
        interactions.missTime = 0
        interactions.screen = { true }
        player.items.hotbar = 1
        session.packets()
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        try {
            session.load.start(WorldLoadReasons.OTHER)
            TickTimer.GAME.paused = false
            tick(ticker)
            assertEquals(interactions.use.delay, 3)
            assertEquals(interactions.missTime, 10000)
            assertEquals((session.camera.target.target as? BlockTarget)?.blockPosition, BlockPosition(0, 65, 2))
            assertEquals(session.packets().map { it::class }, listOf(HotbarSlotC2SP::class))
        } finally {
            session.load.stop()
            TickTimer.GAME.paused = previous
            interactions.screen = { false }
        }
    }

    fun `loading screen ticks the level but not the local player`() {
        val player = create(floor = true)
        val session = player.session
        session.world.loaded = true
        session.world.updateTime(41L)
        player.physics().sendMovement()
        session.packets()
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        try {
            session.load.start(WorldLoadReasons.OTHER)
            TickTimer.GAME.paused = false
            player.forceTeleport(player.physics.position + Vec3d(0.0, 3.0, 0.0))
            val position = player.physics.position
            tick(ticker)
            assertEquals(session.world.time.age, 42L)
            assertEquals(player.physics.position, position)
            val network = session.connection as TestNetwork
            assertEquals(generateSequence { network.take() }.map { it::class }.toList(), listOf(ClientTickEndC2SP::class))
        } finally {
            session.load.stop()
            TickTimer.GAME.paused = previous
        }
    }

    fun `a server up to 1_8 hears nothing of a player that waits for the world`() {
        // the translation turns a tick end without a movement into "the player stands here"
        for ((protocol, expected) in listOf(47 to 0, 107 to 1, ProtocolDefinition.PROTOCOL_VERSION to 1)) {
            val session = create(floor = true).session
            session.world.loaded = true
            session.packets()
            val network = session.connection as TestNetwork
            network.serverProtocol = protocol
            val ticker = SessionTicker(session).apply { init() }
            val previous = TickTimer.GAME.paused
            try {
                session.load.start(WorldLoadReasons.OTHER)
                TickTimer.GAME.paused = false
                tick(ticker)
                assertEquals(generateSequence { network.take() }.count { it is ClientTickEndC2SP }, expected, "loading, protocol $protocol")
                session.load.stop()
                tick(ticker)
                assertEquals(generateSequence { network.take() }.count { it is ClientTickEndC2SP }, 1, "loaded, protocol $protocol")
            } finally {
                session.load.stop()
                TickTimer.GAME.paused = previous
            }
        }
    }

    fun `the tick that ends the load reports it before the first player tick`() {
        val player = create(floor = true)
        val session = player.session
        session.world.loaded = true
        player.physics().sendMovement()
        session.packets()
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        session::state.forceSet(DataObserver(PlaySessionStates.SPAWNING))
        try {
            session.load.start(WorldLoadReasons.OTHER)
            session.load.chunksLoadStart()
            TickTimer.GAME.paused = false
            player.forceTeleport(player.physics.position + Vec3d(0.0, 3.0, 0.0))
            val position = player.physics.position
            tick(ticker)
            assertEquals(session.state, PlaySessionStates.PLAYING)
            assertTrue(player.physics.position != position)
            val network = session.connection as TestNetwork
            val packets = generateSequence { network.take() }.toList()
            assertTrue(packets.first() is PlayerLoadedC2SP)
            assertTrue(packets.last() is ClientTickEndC2SP)
            assertTrue(packets.size > 2)
        } finally {
            session.load.stop()
            TickTimer.GAME.paused = previous
        }
    }

    fun `the player waits through a reconfiguration during the load`() {
        val player = create(floor = true)
        val session = player.session
        session::util.forceSet(SessionUtil(session))
        session.world.loaded = true
        player.physics().sendMovement()
        val previous = TickTimer.GAME.paused
        try {
            session.load.start(WorldLoadReasons.OTHER)
            session.load.chunksLoadStart()
            session.load.tracker!!.compiled()
            read(session, "", ::ReconfigureS2CP).handle(session)
            session.packets()
            val ticker = SessionTicker(session).apply { init() }
            TickTimer.GAME.paused = false
            player.forceTeleport(player.physics.position + Vec3d(0.0, 3.0, 0.0))
            val position = player.physics.position
            tick(ticker)
            player.tick()
            player.physics().sendMovement()
            assertEquals(player.physics.position, position)
            val network = session.connection as TestNetwork
            assertEquals(generateSequence { network.take() }.toList(), emptyList<Any>())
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

    /** During reconfiguration only its screen ticks the connection, so a dialog over it keeps deferred packets waiting. */
    fun `reconfiguration does not flush deferred packets`() {
        val session = createSession()
        val connection = NetworkConnection(ServerAddress("test"), false).apply { state = ProtocolStates.CONFIGURATION }
        session::connection.forceSet(connection)
        var stalled = true
        val deferred = DeferredPackets({ stalled }) {}
        setDeferred(session, deferred)
        deferred.send(PongC2SP(1), now = 0L)
        stalled = false
        val ticker = SessionTicker(session).apply { init() }
        val previous = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = false
            tick(ticker)
            assertEquals(deferred.size, 1)
            connection.state = ProtocolStates.PLAY
            tick(ticker)
            assertEquals(deferred.size, 0)
        } finally {
            TickTimer.GAME.paused = previous
        }
    }

    fun `a frame steps atlases before its ticks and waits for no packet holding the tick lock`() {
        val session = createSession()
        session.world.loaded = false
        val ticker = SessionTicker(session)
        val timer = TickTimer.GAME
        timer.advance(1000L, TickTimer.BASE)
        val expected = (timer.residual + 2.4f).toInt()
        val start = ClientCrashes.ticks
        var due = -1
        var before = -1L
        assertEquals(ticker.frame(1120L) { due = it; before = ClientCrashes.ticks }, expected)
        assertEquals(due, expected)
        assertEquals(before, start)
        assertEquals(ClientCrashes.ticks - start, expected.toLong())
        assertEquals(timer.unfrozen(), timer.residual)

        val held = CountDownLatch(1)
        val release = CountDownLatch(1)
        val packet = Thread { ticker.exclusive { held.countDown(); release.await(10, TimeUnit.SECONDS) } }.apply { start() }
        try {
            assertTrue(held.await(10, TimeUnit.SECONDS))
            val residual = timer.residual
            var called = false
            assertNull(ticker.frame(1170L) { called = true })
            assertFalse(called)
            assertEquals(timer.residual, residual)
        } finally {
            release.countDown()
            packet.join(10_000L)
        }
        assertEquals(ticker.frame(1170L), 1)
    }

    fun `reconfiguration loses the stored keep alive answers`() {
        val session = createSession()
        session::util.forceSet(SessionUtil(session))
        val sent = ArrayList<C2SPacket>()
        var stalled = true
        val deferred = DeferredPackets({ stalled }) { sent += it }
        setDeferred(session, deferred)
        deferred.send(PongC2SP(1), now = 0L)
        read(session, "", ::ReconfigureS2CP).handle(session)
        stalled = false
        deferred.tick(1L)
        assertEquals(sent.size, 0)
    }
}
