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

import org.junit.jupiter.api.Test
import org.libreblock.client.crash.ReportedException
import org.libreblock.gui.rendering.reload.ResourceReloadManager.ReloadReason
import org.libreblock.gui.rendering.reload.ResourceReloadManager.ServerPackEntry
import org.libreblock.gui.rendering.reload.ResourceReloadManager.ServerPackState
import org.libreblock.protocol.packets.c2s.common.ResourcepackC2SP.ResourcePackStates
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ResourceReloadTest {

    @Test
    fun `overlay progress smoothing follows 1 minus 0_85 to delta`() {
        val overlay = LoadingOverlayState(fadeIn = false)
        overlay.update(nowMs = 100L, actualProgress = 1.0, realtimeDelta = 2.0f, done = false)
        assertEquals(0.2775, overlay.displayedProgress, 1e-6)
    }

    @Test
    fun `only startup and recovery reloads show the overlay without fade in`() {
        assertEquals(listOf(ReloadReason.INITIAL, ReloadReason.RECOVERY), ReloadReason.entries.filter { !ResourceReloadManager.fadesIn(it) })
    }

    @Test
    fun `overlay fade in holds for 1000 ms then fades out over 2000 ms`() {
        var completed = 0
        var reinit = 0
        val overlay = LoadingOverlayState(
            fadeIn = true,
            onComplete = { completed++ },
            onScreenReinit = { reinit++ },
        )

        assertTrue(overlay.update(nowMs = 1000L, actualProgress = 0.2, realtimeDelta = 1.0f, done = false))
        assertEquals(1000L, overlay.fadeInStartMs)

        // Reload completes at 1400 ms, still holding at 1999 ms (< 1000 ms)
        assertTrue(overlay.update(nowMs = 1999L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true))
        assertEquals(0, completed)
        assertEquals(-1L, overlay.fadeOutStartMs)

        // At 2000 ms: callback runs, screen reinit runs, fade-out starts
        assertTrue(overlay.update(nowMs = 2000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true))
        assertEquals(1, completed)
        assertEquals(1, reinit)
        assertEquals(2000L, overlay.fadeOutStartMs)

        // At 3999 ms: fade-out is 1.999, still visible
        assertTrue(overlay.update(nowMs = 3999L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true))
        assertFalse(overlay.cleared)

        // At 4000 ms: fade-out is 2.0, overlay clears
        assertFalse(overlay.update(nowMs = 4000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true))
        assertTrue(overlay.cleared)
    }

    @Test
    fun `reload requests during fade out coalesce and start after overlay clears`() {
        val started = mutableListOf<ReloadReason>()
        val manager = ResourceReloadManager(onStartReload = { started += it })

        val first = manager.requestReload(ReloadReason.MANUAL)
        manager.tick(nowMs = 1000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        manager.tick(nowMs = 2000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        assertTrue(first.isDone)
        assertNotNull(manager.overlay)

        // Request while fading out -> queued and coalesced
        val second = manager.requestReload(ReloadReason.PACKS)
        val third = manager.requestReload(ReloadReason.LANGUAGE)
        assertSame(second, third)
        assertEquals(listOf(ReloadReason.MANUAL), started)

        // Overlay clears at 4000 ms -> queued reload starts immediately
        manager.tick(nowMs = 4000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        assertEquals(listOf(ReloadReason.MANUAL, ReloadReason.PACKS), started)
        assertNotNull(manager.overlay)
    }

    @Test
    fun `server pack reload sends status 0 only when server initiated`() {
        val activePack = UUID.randomUUID()
        val newPack = UUID.randomUUID()
        val unloadedPack = UUID.randomUUID()
        val statuses = mutableListOf<Pair<UUID, ResourcePackStates>>()
        var terrainDirty = 0

        val manager = ResourceReloadManager(
            onMarkTerrainDirty = { terrainDirty++ },
            onServerPackStatus = { id, status -> statuses += id to status },
        )
        manager.serverPacks += ServerPackEntry(activePack, ServerPackState.ACTIVE)
        manager.serverPacks += ServerPackEntry(newPack, ServerPackState.PENDING)
        manager.serverPacks += ServerPackEntry(unloadedPack, ServerPackState.ACTIVE)

        // Manual reload sends no server pack status
        manager.requestReload(ReloadReason.MANUAL)
        manager.tick(nowMs = 0L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        manager.tick(nowMs = 1000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        manager.tick(nowMs = 3000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        assertTrue(statuses.isEmpty())
        assertEquals(1, terrainDirty)

        // Server-initiated reload sends SUCCESSFULLY (0) for active + newly loaded packs without removal reason
        manager.requestReload(ReloadReason.SERVER_PACK, serverPackInitiated = true, loadedServerPackIds = setOf(activePack, newPack))
        manager.tick(nowMs = 4000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        manager.tick(nowMs = 5000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        assertEquals(
            listOf(activePack to ResourcePackStates.SUCCESSFULLY, newPack to ResourcePackStates.SUCCESSFULLY),
            statuses,
        )
        assertEquals(ServerPackState.ACTIVE, manager.serverPacks[0].state)
        assertEquals(ServerPackState.ACTIVE, manager.serverPacks[1].state)
        assertEquals(ServerPackState.INACTIVE, manager.serverPacks[2].state)
        assertFalse(manager.serverPackReloadPending)
    }

    @Test
    fun `failure recovery rolls back packs sends failed and discarded statuses and shows toast`() {
        val packs = mutableListOf("vanilla", "custom_pack")
        val pending = UUID.randomUUID()
        val inactive = UUID.randomUUID()
        val active = UUID.randomUUID()
        val statuses = mutableListOf<Pair<UUID, ResourcePackStates>>()
        val toasts = mutableListOf<String>()

        val manager = ResourceReloadManager(
            getSelectedPacks = { packs.toList() },
            clearNonRequiredPacks = {
                val had = packs.size > 1
                packs.retainAll(listOf("vanilla"))
                had
            },
            onServerPackStatus = { id, status -> statuses += id to status },
            onToast = { toasts += it },
        )
        manager.serverPacks += ServerPackEntry(pending, ServerPackState.PENDING)
        manager.serverPacks += ServerPackEntry(inactive, ServerPackState.INACTIVE)
        manager.serverPacks += ServerPackEntry(active, ServerPackState.ACTIVE)

        manager.requestReload(ReloadReason.SERVER_PACK, serverPackInitiated = true, loadedServerPackIds = setOf(pending, active))
        manager.tick(nowMs = 1000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        manager.tick(nowMs = 2000L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true, error = RuntimeException("broken pack"))

        assertEquals(listOf("vanilla"), packs)
        assertEquals(
            listOf(pending to ResourcePackStates.FAILED_RELOAD, inactive to ResourcePackStates.DISCARDED),
            statuses,
        )
        assertEquals(ServerPackState.ACTIVE, manager.serverPacks[2].state)
        assertNotNull(manager.overlay)
        assertFalse(manager.overlay!!.fadeIn)

        // Recovery succeeds -> shows load_fail toast
        manager.tick(nowMs = 2100L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        assertEquals(listOf(ResourceReloadManager.TOAST_LOAD_FAIL), toasts)
    }

    @Test
    fun `single pack failure rethrows and recovery failure aborts cleanly`() {
        val singleManager = ResourceReloadManager(getSelectedPacks = { listOf("vanilla") })
        singleManager.requestReload(ReloadReason.INITIAL)
        val fatal = assertFailsWith<ReportedException> {
            singleManager.tick(nowMs = 100L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true, error = IllegalStateException("fatal"))
        }
        assertEquals("fatal", fatal.report.title)
        assertTrue(fatal.report.error is IllegalStateException)

        val statuses = mutableListOf<Pair<UUID, ResourcePackStates>>()
        val toasts = mutableListOf<String>()
        var aborted = 0
        val recoveryManager = ResourceReloadManager(
            onServerPackStatus = { id, s -> statuses += id to s },
            onToast = { toasts += it },
            onAbortRecovery = { aborted++ },
        )
        recoveryManager.serverPacks += ServerPackEntry(UUID.randomUUID(), ServerPackState.PENDING)
        recoveryManager.serverPackReloadPending = true
        recoveryManager.requestReload(ReloadReason.RECOVERY)
        recoveryManager.tick(nowMs = 100L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true, error = RuntimeException("still broken"))

        assertTrue(statuses.isEmpty())
        assertTrue(recoveryManager.serverPacks.isEmpty())
        assertNull(recoveryManager.overlay)
        assertEquals(1, aborted)
        assertEquals(listOf(ResourceReloadManager.TOAST_LOAD_FAIL), toasts)
    }

    @Test
    fun `runtime shader failure recovers at most once per reload and pirate trigger is case insensitive`() {
        val packs = mutableListOf("vanilla", "shader_pack")
        val toasts = mutableListOf<String>()
        var starts = 0
        val manager = ResourceReloadManager(
            getSelectedPacks = { packs.toList() },
            clearNonRequiredPacks = {
                val had = packs.size > 1
                packs.retainAll(listOf("vanilla"))
                had
            },
            onStartReload = { starts++ },
            onToast = { toasts += it },
        )

        manager.onRuntimeShaderFailure(RuntimeException("compile error"))
        assertEquals(1, starts)
        // Second failure in same reload is ignored (already triggered once before new reload)
        manager.tick(nowMs = 100L, actualProgress = 1.0, realtimeDelta = 1.0f, done = true)
        assertEquals(listOf(ResourceReloadManager.TOAST_RUNTIME_FAILURE), toasts)

        assertTrue(ResourceReloadManager.isPirateSpeakTrigger("excitedze"))
        assertTrue(ResourceReloadManager.isPirateSpeakTrigger("ExCiTeDzE"))
        assertFalse(ResourceReloadManager.isPirateSpeakTrigger("excited"))
    }
}
