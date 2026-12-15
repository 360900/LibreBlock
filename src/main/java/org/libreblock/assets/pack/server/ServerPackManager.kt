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
import java.util.concurrent.atomic.AtomicLong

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
    /** Downloads one batch in the background; [callback] may run on any thread */
    fun download(requests: List<DownloadRequest>, callback: (BatchResult) -> Unit)
}

interface ServerPackActivator {
    /** Builds the server packs from [load] (manager order) and requests a client reload */
    fun activate(manager: ServerPackManager, load: List<ServerPackEntry>)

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
    private var scheduledGeneration = 0L
    private val generation = AtomicLong(0)

    val activationPending get() = activation != null

    /** Fences callbacks of all outstanding batches without touching entries (safe during client teardown). */
    fun fence() {
        generation.incrementAndGet()
    }

    /** A new connection owns replies and batches; downloads not yet finished by the previous binding are cancelled silently. */
    fun rebind() {
        fence()
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.download != DownloadState.DONE) iterator.remove()
        }
    }

    private fun reply(entry: ServerPackEntry, response: PackResponse) = replies(entry.id, response)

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

    fun push(id: UUID, url: URL?, hash: String?) = push(ServerPackEntry(id, url, hash))

    fun pushLocal(id: UUID, path: Path) = push(ServerPackEntry(id, null, null).apply { this.path = path; download = DownloadState.DONE })

    private fun push(entry: ServerPackEntry) {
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
        val currentGeneration = generation.get()
        if (scheduled && scheduledGeneration == currentGeneration) return
        scheduled = true
        scheduledGeneration = currentGeneration
        executor {
            if (scheduledGeneration != currentGeneration) return@executor
            scheduled = false
            if (currentGeneration != generation.get()) return@executor
            update()
        }
    }

    fun update() {
        var downloading = false
        val batch = ArrayList<ServerPackEntry>()
        for (entry in entries) {
            if (entry.removed || !entry.accepted || entry.download == DownloadState.DONE) continue
            downloading = true
            if (entry.download == DownloadState.REQUESTED) {
                entry.download = DownloadState.PENDING
                batch += entry
            }
        }
        if (batch.isNotEmpty()) {
            val requests = batch.map { DownloadRequest(it.id, it.url!!, it.hash) }
            val batchGeneration = generation.get()
            downloads.download(requests) { result -> executor { onBatch(batch, result, batchGeneration) } }
        }
        if (!downloading) checkActivation()
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.activation != ActivationState.INACTIVE) continue
            val reason = entry.removal ?: continue
            iterator.remove()
            reason.response?.let { reply(entry, it) }
        }
    }

    private fun onBatch(batch: List<ServerPackEntry>, result: BatchResult, batchGeneration: Long) {
        if (batchGeneration != generation.get()) return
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

    private fun checkActivation() {
        if (entries.any { it.activation == ActivationState.PENDING }) return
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
        if (!needed) return
        for (entry in load) if (entry.activation != ActivationState.ACTIVE) entry.activation = ActivationState.PENDING
        for (entry in unload) entry.activation = ActivationState.PENDING
        activation = Activation(load, unload)
        activator.activate(this, load)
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
