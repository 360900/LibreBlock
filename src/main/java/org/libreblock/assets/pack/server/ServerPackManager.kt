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

package org.libreblock.assets.pack.server

import java.net.URL
import java.nio.file.Path
import java.util.UUID

enum class PackResponse {
    APPLIED,
    DECLINED,
    DOWNLOAD_FAILED,
    ACCEPTED,
    DOWNLOADED,
    INVALID_URL,
    ACTIVATION_FAILED,
    DISCARDED,
    ;
}

enum class PromptState { PENDING, ALLOWED, DECLINED }

enum class RemovalReason(val response: PackResponse?) {
    DOWNLOAD_FAILED(PackResponse.DOWNLOAD_FAILED),
    ACTIVATION_FAILED(PackResponse.ACTIVATION_FAILED),
    DECLINED(PackResponse.DECLINED),
    DISCARDED(PackResponse.DISCARDED),
    REMOVED(null),
    REPLACED(null),
    ;
}

enum class DownloadState { REQUESTED, PENDING, DONE }

enum class ActivationState { INACTIVE, PENDING, ACTIVE }

class ServerPackEntry(val id: UUID, val url: URL?, val hash: String?) {
    var path: Path? = null
    internal var phase: Long = 0
    var removal: RemovalReason? = null
        private set
    var download = DownloadState.REQUESTED
    var activation = ActivationState.INACTIVE
    var accepted = false

    val removed get() = removal != null
    val shouldBeActive get() = accepted && download == DownloadState.DONE && !removed

    fun remove(reason: RemovalReason) {
        if (removal == null) removal = reason
    }

    override fun toString() = "$id($download, $activation, removal=$removal)"
}

class DownloadRequest(val id: UUID, val url: URL, val hash: String?)

class BatchResult(val files: Map<UUID, Path>, val failed: Set<UUID>)

interface ServerPackDownloads {
    /** Downloads one batch in the background while [current]; [callback] may run on any thread */
    fun download(requests: List<DownloadRequest>, current: () -> Boolean, callback: (BatchResult) -> Unit)

    /** Ends the running batch if it is no longer current, also while its server sends nothing: the next batch waits for it */
    fun cancel() = Unit
}

interface ServerPackActivator {
    /** Builds the server packs from [load] (manager order) */
    fun activate(manager: ServerPackManager, load: List<ServerPackEntry>)

    /** Requests the client reload of an activation, after the update that started it replied */
    fun reload()

    /** Rebuilds the server packs after a failed client reload */
    fun rebuild(load: List<ServerPackEntry>)
}

class ServerPackManager(
    private val downloads: ServerPackDownloads,
    private val activator: ServerPackActivator,
    /** Runs a task on the main thread */
    private val executor: (() -> Unit) -> Unit,
) {
    private class Activation(var load: List<ServerPackEntry>, val unload: List<ServerPackEntry>)

    val entries = ArrayList<ServerPackEntry>()
    var promptState = PromptState.PENDING
    var replies: (UUID, PackResponse) -> Unit = { _, _ -> }
    @Volatile
    private var activation: Activation? = null
    private var scheduled = false
    private val phaseLock = Any()
    private var phase = 0L

    val currentPhase: Long get() = synchronized(phaseLock) { phase }

    fun beginPhase() {
        synchronized(phaseLock) { phase++ }
    }

    /** Replaced on every connect and leave: batches of an older binding are dropped */
    @Volatile
    var binding = Any()
        private set

    /** The connection of [binding] is gone, the next one did not [rebind] yet */
    @Volatile
    private var fenced = false

    val activationPending get() = activation != null

    /** Ends the batches of the connection that is gone, on any thread: the main thread may be busy with a reload. New ones wait for [rebind]: the main thread leaving, or the next connection. */
    fun fence() {
        beginPhase()
        fenced = true
        binding = Any()
        downloads.cancel()
    }

    /** A new connection owns replies and batches; kept packs whose download the previous one had not finished download again */
    fun rebind() {
        beginPhase()
        binding = Any()
        fenced = false
        downloads.cancel()
        for (entry in entries) if (entry.download == DownloadState.PENDING) entry.download = DownloadState.REQUESTED
        scheduleUpdate()
    }

    private fun reply(entry: ServerPackEntry, response: PackResponse) = reply(entry.phase, entry.id, response)

    internal fun reply(phase: Long, id: UUID, response: PackResponse) {
        synchronized(phaseLock) {
            if (phase == this.phase) replies(id, response)
        }
    }

    private fun accept(entry: ServerPackEntry) {
        entry.accepted = true
        reply(entry, PackResponse.ACCEPTED)
    }

    fun allow() {
        promptState = PromptState.ALLOWED
        for (entry in entries) if (!entry.accepted && !entry.removed) accept(entry)
        scheduleUpdate()
    }

    fun decline() {
        promptState = PromptState.DECLINED
        for (entry in entries) if (!entry.accepted) entry.remove(RemovalReason.DECLINED)
        scheduleUpdate()
    }

    fun push(id: UUID, url: URL?, hash: String?, phase: Long = currentPhase) = push(ServerPackEntry(id, url, hash), phase)

    internal fun pushLocal(id: UUID, path: Path) = push(ServerPackEntry(id, null, null).apply { this.path = path; download = DownloadState.DONE }, currentPhase)

    private fun push(entry: ServerPackEntry, phase: Long) {
        entry.phase = phase
        if (promptState == PromptState.DECLINED) {
            reply(entry, PackResponse.DECLINED)
            return
        }
        for (other in entries) if (other.id == entry.id) other.remove(RemovalReason.REPLACED)
        entries += entry
        if (promptState == PromptState.ALLOWED) accept(entry)
        scheduleUpdate()
    }

    fun pop(id: UUID) {
        entries.firstOrNull { it.id == id && !it.removed }?.let {
            it.remove(RemovalReason.REMOVED)
            scheduleUpdate()
        }
    }

    fun popAll() {
        for (entry in entries) entry.remove(RemovalReason.REMOVED)
        scheduleUpdate()
    }

    fun scheduleUpdate() {
        if (scheduled) return
        scheduled = true
        executor {
            scheduled = false
            update()
        }
    }

    /** Runs the scheduled updates now instead of on their tasks, while no activation is pending (its reload finishes it) */
    fun flush() {
        while (scheduled && activation == null) {
            scheduled = false
            update()
        }
    }

    fun update() {
        val binding = binding // before [fenced]: a batch of the connection that is gone never gets the next binding
        var downloading = false
        val batch = ArrayList<ServerPackEntry>()
        for (entry in entries) {
            if (entry.removed || !entry.accepted || entry.download == DownloadState.DONE) continue
            downloading = true
            if (entry.download == DownloadState.REQUESTED && !fenced) {
                entry.download = DownloadState.PENDING
                batch += entry
            }
        }
        if (batch.isNotEmpty()) {
            val requests = batch.map { DownloadRequest(it.id, it.url!!, it.hash) }
            downloads.download(requests, { this.binding === binding }) { result -> executor { if (this.binding === binding) onBatch(batch, result) } }
        }
        val activated = !downloading && checkActivation()
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.activation != ActivationState.INACTIVE) continue
            val reason = entry.removal ?: continue
            iterator.remove()
            reason.response?.let { reply(entry, it) }
        }
        if (activated) activator.reload()
    }

    private fun onBatch(batch: List<ServerPackEntry>, result: BatchResult) {
        if (result.failed.isNotEmpty()) {
            for (entry in entries) {
                if (entry.activation == ActivationState.ACTIVE) continue
                entry.remove(if (entry.id in result.failed) RemovalReason.DOWNLOAD_FAILED else RemovalReason.DISCARDED)
            }
        }
        for (entry in batch) {
            val file = result.files[entry.id] ?: continue
            entry.path = file
            entry.download = DownloadState.DONE
            if (!entry.removed) reply(entry, PackResponse.DOWNLOADED)
        }
        scheduleUpdate()
    }

    private fun checkActivation(): Boolean {
        if (entries.any { it.activation == ActivationState.PENDING }) return false
        val load = ArrayList<ServerPackEntry>()
        val unload = ArrayList<ServerPackEntry>()
        var needed = false
        for (entry in entries) {
            val should = entry.shouldBeActive
            when {
                entry.activation == ActivationState.INACTIVE && should -> {
                    load += entry
                    needed = true
                }

                entry.activation == ActivationState.ACTIVE && !should -> {
                    unload += entry
                    needed = true
                }

                entry.activation == ActivationState.ACTIVE -> load += entry
            }
        }
        if (!needed) return false
        for (entry in load) if (entry.activation != ActivationState.ACTIVE) entry.activation = ActivationState.PENDING
        for (entry in unload) entry.activation = ActivationState.PENDING
        activation = Activation(load, unload)
        activator.activate(this, load)
        return true
    }

    /** A successful client reload completed */
    fun reloadSucceeded() {
        val activation = this.activation ?: return
        this.activation = null
        for (entry in activation.load) {
            entry.activation = ActivationState.ACTIVE
            if (!entry.removed) reply(entry, PackResponse.APPLIED)
        }
        for (entry in activation.unload) entry.activation = ActivationState.INACTIVE
        scheduleUpdate()
    }

    /** Activation failed (not recovery): returns the new load list */
    fun activationFailed(): List<ServerPackEntry> {
        val activation = this.activation
        for (entry in entries) {
            when (entry.activation) {
                ActivationState.INACTIVE -> entry.remove(RemovalReason.DISCARDED)
                ActivationState.PENDING -> {
                    entry.activation = ActivationState.INACTIVE
                    entry.remove(RemovalReason.ACTIVATION_FAILED)
                }

                ActivationState.ACTIVE -> Unit
            }
        }
        val load = entries.filter { it.activation == ActivationState.ACTIVE }
        activation?.load = load
        scheduleUpdate()
        return load
    }

    /** The client reload failed and recovery starts */
    fun recover() {
        if (activation == null) return
        activator.rebuild(activationFailed())
    }

    /** The recovery reload failed too */
    fun recoveryFailed() {
        for (entry in entries) if (entry.activation == ActivationState.PENDING) entry.activation = ActivationState.INACTIVE
        activation = null
        activator.rebuild(emptyList())
    }
}
