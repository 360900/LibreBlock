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

package org.libreblock.gui.rendering.reload

import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReport
import org.libreblock.client.crash.ReportedException
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.language.LanguageUtil.languages
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.ResourcepackC2SP.ResourcePackStates
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CompletableFuture

class ResourceReloadManager(
    private val getSelectedPacks: () -> List<String> = { listOf(VANILLA_PACK_ID) },
    private val clearNonRequiredPacks: () -> Boolean = { false },
    private val onStartReload: (ReloadReason) -> Unit = {},
    private val onMarkTerrainDirty: () -> Unit = {},
    private val onServerPackStatus: (UUID, ResourcePackStates) -> Unit = { _, _ -> },
    private val onToast: (String) -> Unit = {},
    private val onAbortRecovery: () -> Unit = {},
    private val onScreenReinit: () -> Unit = {},
) {
    enum class ReloadReason {
        INITIAL,
        MANUAL,
        PACKS,
        LANGUAGE,
        VIDEO,
        SERVER_PACK,
        RECOVERY,
    }

    enum class ServerPackState {
        INACTIVE,
        PENDING,
        ACTIVE,
    }

    data class ServerPackEntry(
        val id: UUID,
        var state: ServerPackState = ServerPackState.INACTIVE,
        var removalReason: ResourcePackStates? = null,
    )

    private data class PendingRequest(
        val reason: ReloadReason,
        val serverPackInitiated: Boolean,
        val loadedServerPackIds: Set<UUID>,
        val handle: CompletableFuture<Unit>,
    )

    var overlay: LoadingOverlayState? = null
        private set
    private var activeReason: ReloadReason? = null
    private var activeServerPackInitiated = false
    private var activeLoadedServerPacks: Set<UUID> = emptySet()
    private var activeHandle: CompletableFuture<Unit>? = null
    private var pendingToast: String? = null
    private var pendingRequest: PendingRequest? = null
    private var runtimeRecoveryTriggered = false
    private var failure: Throwable? = null

    val serverPacks: MutableList<ServerPackEntry> = mutableListOf()
    var serverPackReloadPending = false

    fun requestReload(
        reason: ReloadReason,
        serverPackInitiated: Boolean = reason == ReloadReason.SERVER_PACK,
        loadedServerPackIds: Set<UUID> = emptySet(),
    ): CompletableFuture<Unit> {
        if (pendingRequest != null && reason != ReloadReason.RECOVERY) {
            return pendingRequest!!.handle
        }
        if (overlay != null && reason != ReloadReason.RECOVERY) {
            val handle = CompletableFuture<Unit>()
            pendingRequest = PendingRequest(reason, serverPackInitiated, loadedServerPackIds, handle)
            return handle
        }
        val handle = CompletableFuture<Unit>()
        startReload(reason, serverPackInitiated, loadedServerPackIds, handle)
        return handle
    }

    private fun startReload(
        reason: ReloadReason,
        serverPackInitiated: Boolean,
        loadedServerPackIds: Set<UUID>,
        handle: CompletableFuture<Unit>,
    ) {
        activeReason = reason
        activeServerPackInitiated = serverPackInitiated
        activeLoadedServerPacks = loadedServerPackIds
        activeHandle = handle
        runtimeRecoveryTriggered = false
        if (serverPackInitiated) serverPackReloadPending = true
        ClientCrashes.reloadStarted(crashReason(reason), getSelectedPacks(), if (reason == ReloadReason.RECOVERY) failure else null)

        overlay = LoadingOverlayState(
            fadeIn = fadesIn(reason),
            onComplete = { error -> handleCompletion(error) },
            onScreenReinit = onScreenReinit,
        )
        onStartReload(reason)
    }

    fun tick(nowMs: Long, actualProgress: Double, realtimeDelta: Float, done: Boolean, error: Throwable? = null) {
        val current = overlay
        if (current != null) {
            if (!current.update(nowMs, actualProgress, realtimeDelta, done, error)) {
                overlay = null
            }
        }
        if (overlay == null && pendingRequest != null) {
            val next = pendingRequest!!
            pendingRequest = null
            startReload(next.reason, next.serverPackInitiated, next.loadedServerPackIds, next.handle)
        }
    }

    private fun handleCompletion(error: Throwable?) {
        val reason = activeReason ?: return
        val handle = activeHandle
        val serverInitiated = activeServerPackInitiated
        val loadedServerIds = activeLoadedServerPacks

        if (error == null) {
            ClientCrashes.reloadFinished()
            if (reason != ReloadReason.INITIAL) {
                onMarkTerrainDirty()
                if (serverInitiated) {
                    for (entry in serverPacks) {
                        if (entry.id in loadedServerIds) {
                            entry.state = ServerPackState.ACTIVE
                            if (entry.removalReason == null) {
                                onServerPackStatus(entry.id, ResourcePackStates.SUCCESSFULLY)
                            }
                        } else {
                            entry.state = ServerPackState.INACTIVE
                        }
                    }
                    serverPackReloadPending = false
                }
            }
            val toast = pendingToast
            pendingToast = null
            if (toast != null) onToast(toast)
            handle?.complete(Unit)
            return
        }

        if (reason == ReloadReason.RECOVERY) {
            if (serverPackReloadPending) {
                for (entry in serverPacks) {
                    if (entry.state == ServerPackState.PENDING) {
                        entry.state = ServerPackState.INACTIVE
                    }
                }
                serverPackReloadPending = false
                serverPacks.clear()
            }
            abortRecovery(handle, error)
            return
        }

        val selected = getSelectedPacks()
        if (selected.size <= 1) {
            handle?.completeExceptionally(error)
            throw fatal(error)
        }
        failure = error
        runErrorRecovery(TOAST_LOAD_FAIL, handle)
    }

    fun onRuntimeShaderFailure(error: Throwable) {
        if (runtimeRecoveryTriggered) return
        runtimeRecoveryTriggered = true

        if (clearNonRequiredPacks()) {
            runErrorRecovery(TOAST_RUNTIME_FAILURE, activeHandle, packsAlreadyCleared = true)
            return
        }
        if (getSelectedPacks().size <= 1) {
            throw fatal(error)
        }
        abortRecovery(activeHandle, error)
    }

    private fun runErrorRecovery(toastKey: String, handle: CompletableFuture<Unit>?, packsAlreadyCleared: Boolean = false) {
        if (serverPackReloadPending) {
            for (entry in serverPacks) {
                when (entry.state) {
                    ServerPackState.PENDING -> {
                        entry.state = ServerPackState.INACTIVE
                        entry.removalReason = ResourcePackStates.FAILED_RELOAD
                        onServerPackStatus(entry.id, ResourcePackStates.FAILED_RELOAD)
                    }
                    ServerPackState.INACTIVE -> {
                        entry.removalReason = ResourcePackStates.DISCARDED
                        onServerPackStatus(entry.id, ResourcePackStates.DISCARDED)
                    }
                    ServerPackState.ACTIVE -> Unit
                }
            }
            serverPackReloadPending = false
        }
        if (!packsAlreadyCleared) {
            clearNonRequiredPacks()
        }
        pendingToast = toastKey
        startReload(ReloadReason.RECOVERY, serverPackInitiated = false, loadedServerPackIds = emptySet(), handle = handle ?: CompletableFuture())
    }

    private fun abortRecovery(handle: CompletableFuture<Unit>?, error: Throwable) {
        overlay = null
        pendingToast = null
        serverPacks.clear()
        onAbortRecovery()
        onToast(TOAST_LOAD_FAIL)
        handle?.completeExceptionally(error)
    }

    companion object {
        const val VANILLA_PACK_ID = "vanilla"
        const val HIGH_CONTRAST_PACK_ID = "high_contrast"
        const val TOAST_LOAD_FAIL = "resourcePack.load_fail"
        const val TOAST_RUNTIME_FAILURE = "resourcePack.runtime_failure"
        const val PIRATE_LANG = "en_pt"

        /** Startup and recovery reloads show the loading overlay without fade-in (other/client-lifecycle-telemetry rule 39). */
        fun fadesIn(reason: ReloadReason) = reason != ReloadReason.INITIAL && reason != ReloadReason.RECOVERY

        /** A failure that cannot be recovered, titled with its message (spec other/gaps-9 statement 1.6). */
        fun fatal(error: Throwable) = ReportedException(CrashReport(error.message.toString(), error))

        /** The `Reload reason` of a crash report's `Last reload` section (spec other/gaps-9 statement 4.4). */
        fun crashReason(reason: ReloadReason) = when (reason) {
            ReloadReason.INITIAL -> "initial"
            ReloadReason.MANUAL -> "manual"
            else -> "unknown"
        }

        fun isPirateSpeakTrigger(query: String): Boolean = query.lowercase(Locale.ROOT) == "excitedze"

        /** Switches to [PIRATE_LANG] when [query] is the pirate-speak trigger, the language is available and not already selected. */
        fun applyPirateSpeak(session: PlaySession, query: String): Boolean {
            if (!isPirateSpeakTrigger(query)) return false
            val code = PIRATE_LANG
            val profile = session.profiles.eros.general
            if (profile.language.equals(code, ignoreCase = true)) return false
            val available = runCatching { session.assets.languages().keys }.getOrDefault(emptySet())
            if (code !in available) return false
            profile.language = code
            GameOptionsManager.save()
            PackService.run { PackService.reloads.reload() }
            return true
        }
    }
}
