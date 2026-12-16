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

package org.libreblock.telemetry

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClientTelemetryTest {

    private fun manager(
        dir: Path,
        events: MutableList<TelemetryManager.TelemetryEvent>,
        telemetryAllowed: Boolean = true,
        optionalAllowed: Boolean = true,
        optIn: Boolean = true,
        isIdeRun: Boolean = false,
        forceEnabled: Boolean = false,
    ) = TelemetryManager(
        sessionUuid = UUID.fromString("00000000-0000-0000-0000-000000000001"),
        gameVersion = "26.4",
        modded = false,
        launcherName = "test",
        telemetryAllowed = telemetryAllowed,
        optionalTelemetryAllowed = optionalAllowed,
        isIdeRun = isIdeRun,
        forceEnabled = forceEnabled,
        extraTelemetryOptIn = { optIn },
        logDirectory = dir.resolve("logs").resolve("telemetry"),
        utcClock = Clock.fixed(Instant.parse("2026-12-11T02:35:58Z"), ZoneOffset.UTC),
        sink = { events += it },
    )

    @Test
    fun `world unloaded accumulates non negative set_time deltas`(@TempDir dir: Path) {
        val events = mutableListOf<TelemetryManager.TelemetryEvent>()
        val session = WorldTelemetrySession(manager(dir, events))

        session.onPlayerInfo(Gamemodes.SURVIVAL, hardcore = false, nowMs = 1_000L)
        session.onServerBrand("vanilla", nowMs = 1_500L)
        assertEquals(listOf(TelemetryManager.EVENT_WORLD_LOADED), events.map { it.id })

        session.onTimeUpdate(100L)
        session.onTimeUpdate(150L)
        session.onTimeUpdate(140L)
        session.onTimeUpdate(200L)

        session.onDisconnect(nowMs = 6_500L)
        assertEquals(listOf(TelemetryManager.EVENT_WORLD_LOADED, TelemetryManager.EVENT_WORLD_UNLOADED), events.map { it.id })
        val unloaded = events[1]
        assertEquals(110L, unloaded.properties["ticks_since_load"])
        assertEquals(5L, unloaded.properties["seconds_since_load"])

        session.onDisconnect(nowMs = 7_000L)
        assertEquals(2, events.size)
    }

    @Test
    fun `world loaded fires on disconnect without brand and never emits world_load_times`(@TempDir dir: Path) {
        val events = mutableListOf<TelemetryManager.TelemetryEvent>()
        val session = WorldTelemetrySession(manager(dir, events), singleplayerLoadDurationMs = 450L)

        session.onPlayerInfo(Gamemodes.CREATIVE, hardcore = true, nowMs = 2_000L)
        assertTrue(events.isEmpty())

        session.onDisconnect(nowMs = 4_000L)
        assertEquals(listOf(TelemetryManager.EVENT_WORLD_LOADED, TelemetryManager.EVENT_WORLD_UNLOADED), events.map { it.id })
        assertFalse(events.any { it.id == TelemetryManager.EVENT_WORLD_LOAD_TIMES })
    }

    @Test
    fun `world load times emits only for singleplayer after world loaded`(@TempDir dir: Path) {
        val events = mutableListOf<TelemetryManager.TelemetryEvent>()
        val session = WorldTelemetrySession(manager(dir, events), singleplayerLoadDurationMs = 750L)

        session.onPlayerInfo(Gamemodes.SURVIVAL, hardcore = false, nowMs = 1_000L)
        session.onServerBrand("integrated", nowMs = 1_100L)

        assertEquals(listOf(TelemetryManager.EVENT_WORLD_LOADED, TelemetryManager.EVENT_WORLD_LOAD_TIMES), events.map { it.id })
        assertEquals(750L, events[1].properties["world_load_time_ms"])
    }

    @Test
    fun `performance metrics samples strictly past 60000 ms and emits every 10 samples`(@TempDir dir: Path) {
        val events = mutableListOf<TelemetryManager.TelemetryEvent>()
        val session = WorldTelemetrySession(manager(dir, events))
        session.onPlayerInfo(Gamemodes.SURVIVAL, hardcore = false, nowMs = 1_000L)
        session.onServerBrand("vanilla", nowMs = 1_000L)

        // Exactly 60000 ms does not sample
        session.tickPerformanceMetrics(61_000L, fps = 60, frameDurationNanos = 16_000_000L, totalMemoryBytes = 500_000L, freeMemoryBytes = 100_000L, maxMemoryBytes = 1_000_999L, renderDistance = 12)
        assertEquals(1, events.size)

        var now = 1_000L
        repeat(10) { i ->
            now += 60_001L
            session.tickPerformanceMetrics(
                nowMs = now,
                fps = 60 + i,
                frameDurationNanos = 10_000_000L + i,
                totalMemoryBytes = 500_500L,
                freeMemoryBytes = 100_000L,
                maxMemoryBytes = 2_000_999L,
                renderDistance = 12,
            )
        }

        val metrics = events.find { it.id == TelemetryManager.EVENT_PERFORMANCE_METRICS }!!
        assertEquals(12, metrics.properties["render_distance"])
        assertEquals(2_000L, metrics.properties["dedicated_memory_kb"])
        assertEquals(List(10) { 400L }, metrics.properties["used_memory_samples_kb"])
    }

    @Test
    fun `advancement made only emits for minecraft namespace with telemetry flag`(@TempDir dir: Path) {
        val events = mutableListOf<TelemetryManager.TelemetryEvent>()
        val session = WorldTelemetrySession(manager(dir, events))

        session.onAdvancementCompleted(ResourceLocation("custom", "root"), sendsTelemetryEvent = true, gameTime = 0L)
        session.onAdvancementCompleted(minecraft("story/root"), sendsTelemetryEvent = false, gameTime = 0L)
        assertTrue(events.isEmpty())

        session.onAdvancementCompleted(minecraft("story/mine_stone"), sendsTelemetryEvent = true, gameTime = 1234L)
        assertEquals(listOf(TelemetryManager.EVENT_ADVANCEMENT_MADE), events.map { it.id })
        assertEquals("minecraft:story/mine_stone", events[0].properties["advancement_id"])
        assertEquals(1234L, events[0].properties["advancement_game_time"])
    }

    @Test
    fun `permission gating ide guard global properties and jsonl log`(@TempDir dir: Path) {
        val ideEvents = mutableListOf<TelemetryManager.TelemetryEvent>()
        val ideManager = manager(dir, ideEvents, isIdeRun = true, forceEnabled = false)
        assertFalse(ideManager.sendGraphicsCapabilities("OpenGL"))
        assertTrue(ideEvents.isEmpty())

        val events = mutableListOf<TelemetryManager.TelemetryEvent>()
        val mgr = manager(dir, events, telemetryAllowed = true, optionalAllowed = true, optIn = false)
        assertTrue(mgr.sendGraphicsCapabilities("OpenGL"))
        assertFalse(mgr.sendGraphicsCapabilities("OpenGL")) // sent only once
        assertFalse(mgr.sendGameLoadTimes(1000, 100, 200, 700)) // opt-in disabled
        assertEquals(1, events.size)
        assertEquals("26.4", events[0].properties["game_version"])
        assertEquals("2026-12-11T02:35:58Z", events[0].properties["event_timestamp_utc"])
        assertEquals(false, events[0].properties["opt_in"])

        val logDir = dir.resolve("logs").resolve("telemetry")
        assertTrue(Files.isDirectory(logDir))
        assertTrue(Files.list(logDir).findFirst().isPresent)
    }
}
