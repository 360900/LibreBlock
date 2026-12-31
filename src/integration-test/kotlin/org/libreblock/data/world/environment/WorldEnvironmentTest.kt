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

package org.libreblock.data.world.environment

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.biome.source.BiomeSource
import org.libreblock.data.world.biome.source.BiomeSourceFlags
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.ReconfigureS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Sky and environment behaviour of the world environment on a test session (rendering/sky). */
@Test(groups = ["environment"])
class WorldEnvironmentTest {
    private val end = minecraft("the_end")

    private class Audio : AbstractAudioPlayer {
        val delayed = mutableListOf<Pair<ResourceLocation, Int>>()
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = Unit
        override fun playDelayed(sound: SoundInstance, delay: Int) {
            delayed += sound.sound to delay
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    /** An End level whose next environment tick starts an end flash. */
    private fun flashing(): Pair<PlaySession, Audio> {
        val session = createSession()
        session.registries.worldClock.addItem(end, 0)
        session.world.dimension = DimensionProperties(skyLight = false, defaultClock = end, environment = DimensionEnvironment(skybox = SkyBox.END))
        session.world.name = end
        session.world.create()
        val audio = Audio()
        session.world.audio = audio
        session.world.environment.camera = { Vec3d.EMPTY }
        val probe = EndFlash()
        val start = (EndFlash.PERIOD.toLong() until 3L * EndFlash.PERIOD).first { probe.tick(it) }
        session.clocks[end].set(start - 1, 0.0f, 1.0f)
        session.world.updateTime()
        session.world.tickTime()
        return session to audio
    }

    fun `end flash schedules its sound 30 ticks later`() {
        val (session, audio) = flashing()
        session.world.environment.tick()
        assertEquals(audio.delayed, listOf(minecraft("weather.end_flash") to 30))
    }

    fun `end flash plays no sound on the win screen`() {
        val (session, audio) = flashing()
        session.world.environment.winScreen = { true }
        session.world.environment.tick()
        assertTrue(session.world.environment.endFlash.intensity > 0.0f)
        assertEquals(audio.delayed, emptyList<Any>())
    }

    fun `a new level starts with fresh end flash, sky darkening and splash state, and the boss darkening falls on`() {
        val (session, _) = flashing()
        val environment = session.world.environment
        environment.tick()
        environment.boss.tick(runsNormally = true, darken = true)
        assertTrue(environment.endFlash.duration > 0)
        session.world.clear()
        assertEquals(environment.endFlash.offset, 0)
        assertEquals(environment.endFlash.duration, 0)
        assertEquals(environment.endFlash.intensity, 0.0f)
        assertEquals(environment.boss.amount, 0.05f)
        environment.boss.tick(runsNormally = true, darken = false)
        assertEquals(environment.boss.previous, 0.05f)
        assertEquals(environment.boss.amount, 0.0375f, 1.0E-6f)
        assertEquals(environment.skyDarkening, 0)
        assertEquals(environment.splashes.counter, 0)
    }

    fun `a switched off layer is on again in a new level`() {
        val session = createSession()
        val environment = session.world.environment
        val attribute = EnvironmentAttributes.FOG_START
        fun value() = environment.trace(attribute).result
        session.world.dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(attribute to AttributeModifier.Override(10.0f))))
        assertEquals(value(), 10.0f)
        environment.setLayer(attribute, 0, false)
        assertFalse(environment.isLayerEnabled(attribute, 0))
        assertEquals(value(), 0.0f)
        environment.setLayer(attribute, 0, true)
        assertEquals(value(), 10.0f)
        environment.setLayer(attribute, 0, false)
        session.world.clear()
        assertTrue(environment.isLayerEnabled(attribute, 0))
    }

    fun `a camera far above or below the world samples its top or bottom biome`() {
        val session = createSession()
        val fogStart = EnvironmentAttributes.FOG_START
        fun biome(name: String, value: Float) = Biome(minecraft(name), 0.5f, 0.5f, attributes = mapOf(fogStart to AttributeModifier.Override(value)), hasPrecipitation = value > 0.0f)
        val top = biome("desert", 10.0f)
        val bottom = biome("plains", -10.0f)
        session.registries.biome.clear()
        session.registries.biome.add(0, bottom)
        session.registries.biome.add(1, top)
        val dimension = session.world.dimension
        session.world.initialize(1) {
            object : BiomeSource {
                override val flags get() = IntInlineEnumSet<BiomeSourceFlags>()
                override fun get(position: InChunkPosition) = if (position.y >= (dimension.minY + dimension.maxY) / 2) top else bottom
            }
        }
        val environment = session.world.environment
        for ((y, expected) in mapOf(2000.0 to top, 2046.0 to top, 2200.0 to top, 6000.0 to top, -2000.0 to bottom, -2050.0 to bottom, -2300.0 to bottom)) {
            environment.camera = { Vec3d(8.0, y, 8.0) }
            environment.reset()
            environment.tick()
            assertEquals(environment[fogStart, 1.0f], if (expected === top) 10.0f else -10.0f, "fog at $y")
            assertEquals(Precipitation.at(session.world, 8, y.toInt(), 8) != null, expected === top, "precipitation at $y")
        }
    }

    fun `a new level moves on from the values of the old one within its first tick`() {
        val session = createSession()
        val environment = session.world.environment
        environment.camera = { Vec3d.EMPTY }
        fun fogStart(value: Float) {
            session.world.dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.FOG_START to AttributeModifier.Override(value))))
        }
        fogStart(10.0f)
        environment.tick()
        assertEquals(environment[EnvironmentAttributes.FOG_START, 0.5f], 10.0f)
        session.world.clear()
        fogStart(20.0f)
        assertEquals(environment[EnvironmentAttributes.FOG_START, 0.5f], 10.0f)
        environment.tick()
        assertEquals(environment[EnvironmentAttributes.FOG_START, 0.5f], 15.0f)
        assertEquals(environment[EnvironmentAttributes.FOG_START, 1.0f], 20.0f)
        environment.tick()
        assertEquals(environment[EnvironmentAttributes.FOG_START, 0.5f], 20.0f)
        environment.tick()
        fogStart(30.0f)
        assertEquals(environment[EnvironmentAttributes.FOG_START, 0.5f], 25.0f)
        environment.tick()
        environment.tick()
        fogStart(40.0f)
        assertEquals(environment[EnvironmentAttributes.FOG_START, 0.5f], 40.0f)
    }

    fun `a new configuration resets the attributes to their defaults until the next tick`() {
        val session = createSession()
        val environment = session.world.environment
        session::util.forceSet(SessionUtil(session))
        environment.camera = { Vec3d.EMPTY }
        session.world.dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.FOG_START to AttributeModifier.Override(10.0f))))
        environment.tick()
        assertEquals(environment[EnvironmentAttributes.FOG_START, 0.5f], 10.0f)
        ReconfigureS2CP(PlayInByteBuffer(byteArrayOf(), session)).handle(session)
        assertEquals(environment[EnvironmentAttributes.FOG_START, 0.5f], EnvironmentAttributes.FOG_START.default)
        environment.tick()
        assertEquals(environment[EnvironmentAttributes.FOG_START, 0.5f], 10.0f)
    }

    fun `biome supplied attributes refresh on a reconfiguration with the same biome count`() {
        val session = createSession()
        val environment = session.world.environment
        val registry = session.registries.biome
        environment.camera = { Vec3d.EMPTY }
        session.world.dimension = DimensionProperties(environment = DimensionEnvironment())
        fun biome(attributes: AttributeMap) = Biome(minecraft("plains"), 0.0f, 0.0f, attributes = attributes)

        registry.clear()
        registry.add(0, biome(mapOf(EnvironmentAttributes.FOG_START to AttributeModifier.Override(10.0f))))
        environment.tick()
        assertEquals(10.0f, environment[EnvironmentAttributes.FOG_START, 0.0f])

        session.world.clear()
        registry.clear()
        registry.add(0, biome(mapOf(EnvironmentAttributes.FOG_END to AttributeModifier.Override(123.0f))))
        environment.tick()
        assertEquals(123.0f, environment[EnvironmentAttributes.FOG_END, 0.0f])
    }

    fun `the biome registry is not read while the server reconfigures`() {
        val session = createSession()
        val connection = NetworkConnection(ServerAddress("127.0.0.1"), native = true)
        session::connection.forceSet(connection)
        val environment = session.world.environment
        val registry = session.registries.biome
        fun supply(attribute: EnvironmentAttribute<Float>) {
            registry.clear()
            registry.add(0, Biome(minecraft("plains"), 0.0f, 0.0f, attributes = mapOf(attribute to AttributeModifier.Override(10.0f))))
        }
        connection.state = ProtocolStates.PLAY
        supply(EnvironmentAttributes.FOG_START)
        assertEquals(environment.input().supplied, setOf(EnvironmentAttributes.FOG_START))

        session.world.clear()
        connection.state = ProtocolStates.CONFIGURATION
        supply(EnvironmentAttributes.FOG_END)
        assertEquals(environment.input().supplied, emptySet<Any>())
        connection.state = ProtocolStates.PLAY
        assertEquals(environment.input().supplied, setOf(EnvironmentAttributes.FOG_END))
    }

    fun `hide lightning flash applies as soon as the option changes`() {
        val session = createSession()
        val sky = session.profiles.rendering.sky
        val environment = session.world.environment
        environment.flash = 2
        try {
            sky.hideLightningFlash = true
            assertTrue(environment.hideFlash)
            assertFalse(environment.input().flash)
            sky.hideLightningFlash = false
            assertTrue(environment.input().flash)
        } finally {
            sky.hideLightningFlash = false
        }
    }
}
