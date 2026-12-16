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

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation

class WorldTelemetrySession(
    private val manager: TelemetryManager,
    var singleplayerLoadDurationMs: Long? = null,
) {
    private var hasPlayerInfo = false
    private var gamemode: Gamemodes? = null
    private var hardcore = false
    private var serverBrand: String? = null

    var worldLoadedSent = false
        private set
    private var worldLoadedAtMs = 0L

    private var previousGameTime: Long? = null
    var accumulatedTicks = 0L
        private set

    private var disconnected = false
    private var metricsActive = false
    private var lastSampleMs = 0L
    private val fpsSamples = mutableListOf<Int>()
    private val frameTimeSamples = mutableListOf<Long>()
    private val usedMemoryKbSamples = mutableListOf<Long>()

    @Synchronized
    fun onPlayerInfo(gamemode: Gamemodes, hardcore: Boolean, nowMs: Long) {
        this.gamemode = gamemode
        this.hardcore = hardcore
        this.hasPlayerInfo = true
        trySendWorldLoaded(nowMs, fromDisconnect = false)
    }

    @Synchronized
    fun onServerBrand(brand: String, nowMs: Long) {
        this.serverBrand = brand
        trySendWorldLoaded(nowMs, fromDisconnect = false)
    }

    private fun trySendWorldLoaded(nowMs: Long, fromDisconnect: Boolean) {
        if (worldLoadedSent) return
        if (!hasPlayerInfo) return
        if (serverBrand == null && !fromDisconnect) return

        worldLoadedSent = true
        worldLoadedAtMs = nowMs

        val payload = LinkedHashMap<String, Any>()
        payload["game_mode"] = (gamemode ?: Gamemodes.SURVIVAL).name.lowercase()
        payload["hardcore"] = hardcore
        serverBrand?.let { payload["server_brand"] = it }
        manager.send(TelemetryManager.EVENT_WORLD_LOADED, optIn = false, payload = payload)

        if (!fromDisconnect) {
            singleplayerLoadDurationMs?.let { duration ->
                manager.send(
                    TelemetryManager.EVENT_WORLD_LOAD_TIMES,
                    optIn = true,
                    payload = mapOf("world_load_time_ms" to duration),
                )
            }
            metricsActive = true
            lastSampleMs = nowMs
        }
    }

    @Synchronized
    fun onTimeUpdate(gameTime: Long) {
        val previous = previousGameTime
        if (previous != null) {
            accumulatedTicks += maxOf(0L, gameTime - previous)
        }
        previousGameTime = gameTime
    }

    @Synchronized
    fun tickPerformanceMetrics(
        nowMs: Long,
        fps: Int,
        frameDurationNanos: Long,
        totalMemoryBytes: Long,
        freeMemoryBytes: Long,
        maxMemoryBytes: Long,
        renderDistance: Int,
    ) {
        if (!metricsActive) return
        if (nowMs - lastSampleMs <= SAMPLE_INTERVAL_MS) return

        lastSampleMs = nowMs
        fpsSamples += fps
        frameTimeSamples += frameDurationNanos
        usedMemoryKbSamples += (totalMemoryBytes - freeMemoryBytes) / 1000L

        if (fpsSamples.size >= SAMPLES_PER_EVENT) {
            manager.send(
                TelemetryManager.EVENT_PERFORMANCE_METRICS,
                optIn = true,
                payload = mapOf(
                    "frame_rate_samples" to fpsSamples.toList(),
                    "render_time_samples_ns" to frameTimeSamples.toList(),
                    "used_memory_samples_kb" to usedMemoryKbSamples.toList(),
                    "render_distance" to renderDistance,
                    "dedicated_memory_kb" to (maxMemoryBytes / 1000L),
                ),
            )
            fpsSamples.clear()
            frameTimeSamples.clear()
            usedMemoryKbSamples.clear()
        }
    }

    @Synchronized
    fun onAdvancementCompleted(id: ResourceLocation, sendsTelemetryEvent: Boolean, gameTime: Long) {
        if (!sendsTelemetryEvent || id.namespace != Namespaces.MINECRAFT) return
        manager.send(
            TelemetryManager.EVENT_ADVANCEMENT_MADE,
            optIn = true,
            payload = mapOf("advancement_id" to id.toString(), "advancement_game_time" to gameTime),
        )
    }

    @Synchronized
    fun onDisconnect(nowMs: Long) {
        if (disconnected) return
        disconnected = true
        if (!worldLoadedSent && hasPlayerInfo) {
            trySendWorldLoaded(nowMs, fromDisconnect = true)
        }
        metricsActive = false
        if (!worldLoadedSent) return

        val seconds = maxOf(0L, (nowMs - worldLoadedAtMs) / 1000L)
        manager.send(
            TelemetryManager.EVENT_WORLD_UNLOADED,
            optIn = false,
            payload = mapOf(
                "seconds_since_load" to seconds,
                "ticks_since_load" to accumulatedTicks,
            ),
        )
    }

    companion object {
        const val SAMPLE_INTERVAL_MS = 60_000L
        const val SAMPLES_PER_EVENT = 10
    }
}
