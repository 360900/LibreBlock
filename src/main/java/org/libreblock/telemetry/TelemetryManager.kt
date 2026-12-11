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

import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.json.Jackson
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.Clock
import java.time.Instant
import java.util.UUID

class TelemetryManager(
    val sessionUuid: UUID = UUID.randomUUID(),
    val gameVersion: String = "26.4",
    val modded: Boolean = true,
    val launcherName: String? = null,
    val telemetryAllowed: Boolean = false,
    val optionalTelemetryAllowed: Boolean = false,
    val isIdeRun: Boolean = false,
    val forceEnabled: Boolean = false,
    private val extraTelemetryOptIn: () -> Boolean = { false },
    private val logDirectory: Path = RunConfiguration.home.resolve("logs").resolve("telemetry"),
    private val utcClock: Clock = Clock.systemUTC(),
    private val sink: ((TelemetryEvent) -> Unit)? = null,
) {
    data class TelemetryEvent(
        val id: String,
        val optIn: Boolean,
        val properties: Map<String, Any>,
    )

    val enabled: Boolean get() = telemetryAllowed && (!isIdeRun || forceEnabled)
    val optionalEnabled: Boolean get() = enabled && optionalTelemetryAllowed && extraTelemetryOptIn()

    private var graphicsSent = false
    private var gameLoadTimesSent = false
    private val logFile: Path by lazy { logDirectory.resolve("telemetry-$sessionUuid.jsonl") }

    fun send(eventId: String, optIn: Boolean, payload: Map<String, Any>): Boolean {
        if (!enabled) return false
        if (optIn && !optionalEnabled) return false

        val props = LinkedHashMap<String, Any>()
        props["session_id"] = sessionUuid.toString()
        props["game_version"] = gameVersion
        props["operating_system"] = System.getProperty("os.name") ?: PlatformInfo.OS.name.lowercase()
        props["platform"] = System.getProperty("os.arch") ?: PlatformInfo.ARCHITECTURE.name.lowercase()
        props["client_modded"] = modded
        if (launcherName != null) props["launcher_name"] = launcherName
        props["event_timestamp_utc"] = Instant.now(utcClock).toString()
        props["opt_in"] = optIn
        props.putAll(payload)

        val event = TelemetryEvent(eventId, optIn, props)
        logEvent(event)
        sink?.invoke(event)
        return true
    }

    private fun logEvent(event: TelemetryEvent) {
        try {
            Files.createDirectories(logDirectory)
            val line = Jackson.MAPPER.writeValueAsString(mapOf("event" to event.id, "properties" to event.properties)) + "\n"
            Files.writeString(logFile, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND)
        } catch (_: Throwable) {
        }
    }

    fun sendGraphicsCapabilities(backend: String, failureDetails: String? = null): Boolean {
        if (graphicsSent) return false
        graphicsSent = true
        val payload = LinkedHashMap<String, Any>()
        payload["backend"] = backend
        if (failureDetails != null) payload["failure_details"] = failureDetails
        return send(EVENT_GRAPHICS_CAPABILITIES, optIn = false, payload = payload)
    }

    fun sendGameLoadTimes(totalMs: Long, preWindowMs: Long, bootstrapMs: Long, loadingOverlayMs: Long): Boolean {
        if (gameLoadTimesSent) return false
        gameLoadTimesSent = true
        return send(
            EVENT_GAME_LOAD_TIMES,
            optIn = true,
            payload = mapOf(
                "total_ms" to totalMs,
                "pre_window_ms" to preWindowMs,
                "bootstrap_ms" to bootstrapMs,
                "loading_overlay_ms" to loadingOverlayMs,
            ),
        )
    }

    companion object {
        const val EVENT_GRAPHICS_CAPABILITIES = "graphics_capabilities"
        const val EVENT_GAME_LOAD_TIMES = "game_load_times"
        const val EVENT_WORLD_LOADED = "world_loaded"
        const val EVENT_WORLD_LOAD_TIMES = "world_load_times"
        const val EVENT_PERFORMANCE_METRICS = "performance_metrics"
        const val EVENT_WORLD_UNLOADED = "world_unloaded"
        const val EVENT_ADVANCEMENT_MADE = "advancement_made"
    }
}
