/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.time.WorldClock
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readError
import org.libreblock.protocol.packets.s2c.play.tick.TickRateS2CP
import org.libreblock.protocol.packets.s2c.play.tick.TickStepS2CP
import org.libreblock.protocol.packets.s2c.play.world.TimeS2CP
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*

/** Packet test vectors of world/time-weather-sync. */
@Test(groups = ["protocol"])
class TimeWeatherPacketsTest {
    private val overworld = minecraft("overworld")
    private val end = minecraft("the_end")

    private fun session(loaded: Boolean = true): PlaySession {
        val session = PlayPacketTestUtil.session()
        session.registries.worldClock.addItem(overworld, 0)
        session.registries.worldClock.addItem(end, 1)
        for ((id, name) in mapOf(1 to "rain_stop", 2 to "rain_start", 7 to "rain_gradient_set", 8 to "thunder_gradient_set")) session.registries.gameEvent.addItem(minecraft(name), id)
        session.world.dimension = DimensionProperties(skyLight = true, defaultClock = overworld)
        session.world.name = overworld
        if (loaded) session.world.create()
        return session
    }

    private fun assertClock(clock: WorldClock, total: Long, partial: Float, rate: Float) {
        assertEquals(clock.total, total)
        assertEquals(clock.partial, partial)
        assertEquals(clock.rate, rate)
    }

    fun `set time advances omitted clocks and overwrites listed ones`() {
        val session = session()
        session.clocks.advance(100L)
        session.clocks[overworld].set(0L, 0.0f, 1.0f)
        session.clocks[end].set(10L, 0.0f, 1.0f)
        read(session, "00 00 00 00 00 00 00 78 01 00 F0 2E 00 00 00 00 3F 80 00 00", ::TimeS2CP).handle(session)
        assertClock(session.clocks[overworld], 6000L, 0.0f, 1.0f)
        assertClock(session.clocks[end], 30L, 0.0f, 1.0f)
        assertEquals(session.clocks.last, 120L)
        assertEquals(session.world.time.age, 120L)
        assertEquals(session.world.time.clock, 6000L)
    }

    fun `set time saturates the whole ticks`() {
        val session = session()
        session.clocks[overworld].set(0L, 0.0f, 1.0f)
        read(session, "00 00 00 00 80 00 00 01 00", ::TimeS2CP).handle(session)
        assertClock(session.clocks[overworld], 2147483647L, 2.0f, 1.0f)
    }

    fun `set time map keeps the last duplicate and writes values verbatim`() {
        val session = session()
        val packet = read(session, "00 00 00 00 00 00 00 00 02 00 01 3F C0 00 00 00 00 00 00 00 05 7F C0 00 00 80 00 00 00", ::TimeS2CP)
        assertEquals(packet.clocks.size, 1)
        packet.handle(session)
        assertEquals(session.clocks[overworld].total, 5L)
        assertTrue(session.clocks[overworld].partial.isNaN())
        assertTrue(session.clocks[overworld].paused)
    }

    fun `set time keeps all 64 bits of the clock varlong`() {
        val clocks = read(session(), "00 00 00 00 00 00 00 00 02 00 80 80 80 80 80 20 00 00 00 00 3F 80 00 00 01 FF FF FF FF FF FF FF FF FF 01 00 00 00 00 3F 80 00 00", ::TimeS2CP).clocks
        assertEquals(clocks[overworld]!!.total, 1L shl 40)
        assertEquals(clocks[end]!!.total, -1L)
    }

    fun `set time decode errors`() {
        val session = session()
        readError(session, "00 00 00 00 00 00 00 00 01 05 00 00 00 00 00 00 00 00 00", ::TimeS2CP)
        readError(session, "00 00 00 00 00 00 00 00 FF FF FF FF 0F", ::TimeS2CP)
    }

    fun `set time without a level is a packet error`() {
        val session = session(loaded = false)
        val packet = read(session, "00 00 00 00 00 00 00 01 00", ::TimeS2CP)
        assertThrows(IllegalStateException::class.java) { packet.handle(session) }
    }

    fun `level tick advances the world age and clocks`() {
        val session = session()
        val ticker = SessionTicker(session).apply { init() }
        val tick = SessionTicker::class.java.getDeclaredMethod("tick").apply { isAccessible = true }
        val previous = TickTimer.GAME.paused
        try {
            TickTimer.GAME.paused = false
            tick.invoke(ticker)
            assertEquals(session.world.time.age, 1L)
            assertClock(session.clocks[overworld], 1L, 0.0f, 1.0f)
            session.world.ticks.state(20.0f, true)
            tick.invoke(ticker)
            assertEquals(session.world.time.age, 1L)
        } finally {
            TickTimer.GAME.paused = previous
        }
    }

    fun `ticking packets`() {
        val session = session()
        read(session, "41 20 00 00 01", ::TickRateS2CP).handle(session)
        assertEquals(session.world.ticks.rate, 10.0f)
        assertTrue(session.world.ticks.frozen)
        assertTrue(session.world.ticks.runningNormally)
        read(session, "02", ::TickStepS2CP).handle(session)
        assertEquals(session.world.ticks.steps, 2)

        val unloaded = session(loaded = false)
        read(unloaded, "41 20 00 00 01", ::TickRateS2CP).handle(unloaded)
        read(unloaded, "02", ::TickStepS2CP).handle(unloaded)
        assertEquals(unloaded.world.ticks.rate, 20.0f)
        assertEquals(unloaded.world.ticks.steps, 0)
    }

    fun `frozen entities`() {
        val session = session()
        val player = createPlayer(session)
        val type = session.registries.entityType[Pig]!!
        val pig = Pig.build(session, type, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        val vehicle = Pig.build(session, type, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        val passenger = Pig.build(session, type, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        vehicle.attachment.passengers += player
        vehicle.attachment.passengers += passenger
        val ticks = session.world.ticks
        assertFalse(ticks.isFrozen(pig))
        ticks.state(20.0f, true)
        ticks.tick()
        assertTrue(ticks.isFrozen(pig))
        assertFalse(ticks.isFrozen(player))
        assertFalse(ticks.isFrozen(vehicle))
    }

    fun `entities tick on every client tick`() {
        val session = createSession(1)
        val player = createPlayer(session)
        val type = session.registries.entityType[Pig]!!
        val pig = Pig.build(session, type, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY).apply { init() }
        session.world.entities.add(1, UUID.randomUUID(), pig)
        repeat(3) { session.world.entities.tick() }
        assertEquals(pig.age, 3)
        session.world.ticks.state(20.0f, true)
        session.world.ticks.tick()
        val age = player.age
        repeat(2) { session.world.entities.tick() }
        assertEquals(pig.age, 3)
        assertEquals(player.age, age + 2)
    }

    private fun event(session: PlaySession, hex: String) = read(session, hex, ::GameEventS2CP).handle(session)

    fun `rain events are inverted`() {
        val session = session()
        event(session, "02 00 00 00 00")
        assertEquals(session.world.weather.rain, 1.0f)
        assertTrue(session.world.raining)
        event(session, "01 3F 80 00 00")
        assertEquals(session.world.weather.rain, 0.0f)
        assertFalse(session.world.raining)
    }

    fun `rain and thunder gradients`() {
        val session = session()
        event(session, "08 3F 4C CC CD")
        assertEquals(session.world.weather.thunder(0.5f), 0.0f)
        assertEquals(session.world.weather.thunder, 0.8f)
        event(session, "07 3F 00 00 00")
        assertEquals(session.world.weather.rain(0.5f), 0.5f)
        assertEquals(session.world.weather.thunder(0.5f), 0.4f)
    }

    fun `weather thresholds`() {
        val session = session()
        event(session, "07 3E 4C CC CD")
        assertTrue(session.world.raining)
        event(session, "07 3F 80 00 00")
        event(session, "08 3F 66 66 66")
        assertFalse(session.world.thundering)
        event(session, "08 3F 66 66 67")
        assertTrue(session.world.thundering)
        session.world.name = end
        assertFalse(session.world.raining)
        assertFalse(session.world.thundering)
        assertEquals(session.world.weather.rain, 1.0f)
    }

    fun `unknown events are ignored and need a level`() {
        val session = session()
        event(session, "0E 3F 80 00 00")
        event(session, "FF 3F 80 00 00")
        assertEquals(session.world.weather.rain, 0.0f)
        val unloaded = session(loaded = false)
        assertThrows(IllegalStateException::class.java) { event(unloaded, "02 00 00 00 00") }
    }

    fun `cross dimension respawn resets the level but keeps the clocks`() {
        val session = session()
        session.clocks.advance(500L)
        session.clocks[overworld].set(4000L, 0.25f, 1.0f)
        session.world.updateTime(500L)
        session.world.ticks.state(5.0f, true)
        event(session, "02 00 00 00 00")

        session.world.clear()
        session.world.dimension = DimensionProperties(skyLight = false)
        session.world.name = minecraft("the_nether")
        session.world.create()

        assertEquals(session.world.time.age, 0L)
        assertEquals(session.world.ticks.rate, 20.0f)
        assertFalse(session.world.ticks.frozen)
        assertEquals(session.world.weather.rain, 0.0f)
        assertEquals(session.world.weather.thunder, 0.0f)
        assertEquals(session.clocks.last, 500L)
        assertClock(session.clocks[overworld], 4000L, 0.25f, 1.0f)
    }
}
