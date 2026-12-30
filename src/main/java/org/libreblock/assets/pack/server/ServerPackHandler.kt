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

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.net.URL
import java.nio.file.Path
import java.util.UUID

/** The server list setting, stored as `acceptTextures` true, false or absent */
enum class ServerPackStatus(val accept: Boolean?) {
    ENABLED(true),
    DISABLED(false),
    PROMPT(null),
    ;

    companion object {
        fun of(accept: Boolean?) = when (accept) {
            true -> ENABLED
            false -> DISABLED
            null -> PROMPT
        }
    }
}

class PackPushRequest(val id: UUID, val url: URL, val hash: String?, val phase: Long)

class PackPrompt(val requests: List<PackPushRequest>, val required: Boolean, val text: Any?)

interface ServerPackUi {
    /** Opens (or replaces) the prompt */
    fun prompt(prompt: PackPrompt)

    /** Returns to the screen before the prompt */
    fun closePrompt()

    /** The connection is gone: its question and progress go although they are still the open ones. Never waits for the renderer, which may wait for the caller. */
    fun dropConnection() = Unit

    /** Closes the connection synchronously with the given reason key */
    fun disconnect(reason: String)

    /** Changes the server entry (if any; null keeps it), saves the server list and returns whether there was an entry */
    fun saveStatus(status: ServerPackStatus?) = false

    /** Removes the download progress toast of the previous connection */
    fun dismissProgress() = Unit
}

/** Handles the push and pop packets of one client */
class ServerPackHandler(val manager: ServerPackManager, var ui: ServerPackUi) {
    var status = ServerPackStatus.PROMPT
        private set
    @Volatile
    var prompt: PackPrompt? = null
        private set

    /** On connect: binds replies to the connection and sets the prompt state from the server entry */
    fun connect(replies: (UUID, PackResponse) -> Unit, status: ServerPackStatus, realms: Boolean = false) {
        reset()
        this.status = status
        manager.replies = replies
        manager.promptState = when {
            realms -> PromptState.ALLOWED
            status == ServerPackStatus.ENABLED -> PromptState.ALLOWED
            status == ServerPackStatus.DISABLED -> PromptState.DECLINED
            else -> PromptState.PENDING
        }
    }

    fun push(id: UUID, url: String, hash: String, required: Boolean, text: Any?, phase: Long = manager.currentPhase) {
        val parsed = ServerPackDownload.validUrl(url)
        if (parsed == null) {
            manager.reply(phase, id, PackResponse.INVALID_URL)
            return
        }
        val request = PackPushRequest(id, parsed, ServerPackDownload.hash(hash), phase)
        if (status == ServerPackStatus.ENABLED || (status == ServerPackStatus.DISABLED && !required)) {
            manager.push(request.id, request.url, request.hash, phase)
            return
        }
        val prompt = PackPrompt((this.prompt?.requests ?: emptyList()) + request, required, text)
        this.prompt = prompt
        ui.prompt(prompt)
    }

    fun accept() {
        val prompt = this.prompt ?: return
        this.prompt = null
        ui.closePrompt()
        manager.allow()
        pushAll(prompt.requests)
        if (ui.saveStatus(ServerPackStatus.ENABLED)) status = ServerPackStatus.ENABLED
    }

    fun decline() {
        val prompt = this.prompt ?: return
        this.prompt = null
        ui.closePrompt()
        manager.decline()
        if (prompt.required) {
            manager.replies = logOnlyReplies()
            ui.disconnect(REQUIRED_DISCONNECT)
            pushAll(prompt.requests)
            ui.saveStatus(null)
            return
        }
        pushAll(prompt.requests)
        if (ui.saveStatus(ServerPackStatus.DISABLED)) status = ServerPackStatus.DISABLED
    }

    /** The open question goes with its screen, unanswered. */
    fun dropPrompt() {
        if (prompt == null) return
        prompt = null
        ui.closePrompt()
    }

    fun pop(id: UUID?) {
        if (id == null) manager.popAll() else manager.pop(id)
    }

    /** Leaving a server: [keep] when the disconnect is a transfer during play */
    fun leave(keep: Boolean) {
        reset()
        if (keep) return
        manager.popAll()
        manager.replies = logOnlyReplies()
        manager.promptState = PromptState.PENDING
        manager.update()
        // A reload that already finished scheduled the update deleting the unloaded packs: leaving ends with it, not after the next connection bound.
        manager.flush()
    }

    private fun pushAll(requests: List<PackPushRequest>) {
        for (request in requests) manager.push(request.id, request.url, request.hash, request.phase)
    }

    private fun logOnlyReplies(): (UUID, PackResponse) -> Unit = { id, response ->
        Log.log(LogMessageType.NETWORK, LogLevels.VERBOSE) { "Server pack $id: $response (not sent)" }
    }

    /** The prompt, progress toast and batches of the previous connection end */
    private fun reset() {
        prompt = null
        ui.closePrompt()
        manager.rebind()
        ui.dismissProgress() // after its batch ended: a step in between would show the toast again
    }

    /** Singleplayer: pushes the world's `resourcepacks/resources.zip` as already downloaded; [done] gets once whether it was applied (data/resource-packs 70) */
    fun pushWorld(file: Path, done: (Boolean) -> Unit = {}) {
        var answered = false
        manager.replies = { id, response ->
            Log.log(LogMessageType.NETWORK, LogLevels.VERBOSE) { "World pack $id: $response" }
            if (id == WORLD_PACK && !answered && response in FINAL) {
                answered = true
                done(response == PackResponse.APPLIED)
            }
        }
        manager.allow()
        manager.pushLocal(WORLD_PACK, file)
    }

    companion object {
        const val REQUIRED_DISCONNECT = "multiplayer.requiredTexturePrompt.disconnect"
        val WORLD_PACK: UUID = UUID.fromString("640a6a92-b6cb-48a0-b391-831586500359")
        private val FINAL = PackResponse.entries - PackResponse.ACCEPTED - PackResponse.DOWNLOADED
    }
}
