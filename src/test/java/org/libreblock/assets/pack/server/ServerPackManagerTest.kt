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

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.pack.TestPacks
import org.libreblock.assets.pack.server.PackResponse.ACCEPTED
import org.libreblock.assets.pack.server.PackResponse.ACTIVATION_FAILED
import org.libreblock.assets.pack.server.PackResponse.APPLIED
import org.libreblock.assets.pack.server.PackResponse.DECLINED
import org.libreblock.assets.pack.server.PackResponse.DISCARDED
import org.libreblock.assets.pack.server.PackResponse.DOWNLOADED
import org.libreblock.assets.pack.server.PackResponse.DOWNLOAD_FAILED
import org.libreblock.assets.pack.server.PackResponse.INVALID_URL
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.io.path.div

class ServerPackManagerTest {
    private val root: Path = Files.createTempDirectory("libreblock-server-manager")
    private val a = UUID(0, 1)
    private val b = UUID(0, 2)
    private val c = UUID(0, 3)
    private val tasks = ArrayDeque<() -> Unit>()
    private val replies = mutableListOf<Pair<UUID, PackResponse>>()
    private val failing = mutableSetOf<UUID>()
    private val broken = mutableSetOf<UUID>()
    private val source = ServerPackSource()
    private lateinit var manager: ServerPackManager
    private val downloads = object : ServerPackDownloads {
        override fun download(requests: List<DownloadRequest>, current: () -> Boolean, callback: (BatchResult) -> Unit) {
            val files = requests.filter { it.id !in failing }.associate { request ->
                val content = if (request.id in broken) mapOf("x" to "") else mapOf("pack.mcmeta" to TestPacks.META)
                request.id to TestPacks.zip(root / "${request.id}.zip", content)
            }
            callback(BatchResult(files, requests.map { it.id }.filter { it in failing }.toSet()))
        }
    }
    private val ui = object : ServerPackUi {
        var prompt: PackPrompt? = null
        var disconnect: String? = null
        var saved = mutableListOf<ServerPackStatus?>()
        var entry = true
        override fun prompt(prompt: PackPrompt) {
            this.prompt = prompt
        }

        override fun closePrompt() {
            prompt = null
        }

        override fun disconnect(reason: String) {
            disconnect = reason
            handler.manager.replies = { _, _ -> }
        }

        override fun saveStatus(status: ServerPackStatus?): Boolean {
            saved += status
            return entry
        }
    }
    private lateinit var handler: ServerPackHandler

    private fun setup(status: ServerPackStatus) {
        manager = ServerPackManager(downloads, ServerPackReloads(source) { tasks += { manager.reloadSucceeded() } }) { tasks += it }
        handler = ServerPackHandler(manager, ui)
        handler.connect({ id, response -> replies += Pair(id, response) }, status)
    }

    private fun drain() {
        while (tasks.isNotEmpty()) tasks.removeFirst()()
    }

    private fun push(id: UUID, required: Boolean = false, url: String = "https://example.invalid/$id.zip") {
        handler.push(id, url, "", required, null)
        drain()
    }

    private fun replies(vararg expected: Pair<UUID, PackResponse>) {
        assertEquals(expected.toList(), replies)
        replies.clear()
    }

    @AfterEach
    fun teardown() {
        root.toFile().deleteRecursively()
    }

    @Test
    fun `push, download and apply`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        assertEquals(1, source.packs.size)
    }

    @Test
    fun `prompt and accept`() {
        setup(ServerPackStatus.PROMPT)
        push(a)
        replies()
        handler.accept()
        drain()
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        assertEquals(listOf<ServerPackStatus?>(ServerPackStatus.ENABLED), ui.saved)
    }

    @Test
    fun `prompt and decline`() {
        setup(ServerPackStatus.PROMPT)
        push(a)
        handler.decline()
        drain()
        replies(a to DECLINED)
        assertEquals(listOf<ServerPackStatus?>(ServerPackStatus.DISABLED), ui.saved)
    }

    @Test
    fun `without a server entry the next push prompts again`() {
        setup(ServerPackStatus.PROMPT)
        ui.entry = false
        push(a)
        handler.accept()
        drain()
        push(b)
        assertEquals(listOf(b), ui.prompt?.requests?.map { it.id })
        handler.decline()
        drain()
        replies.clear()
        push(c)
        assertEquals(listOf(c), ui.prompt?.requests?.map { it.id })
        replies()
        assertEquals(ServerPackStatus.PROMPT, handler.status)
    }

    @Test
    fun `disabled declines at once`() {
        setup(ServerPackStatus.DISABLED)
        push(a)
        replies(a to DECLINED)
        assertNull(ui.prompt)
    }

    @Test
    fun `declining a required pack disconnects`() {
        setup(ServerPackStatus.PROMPT)
        push(a, required = true)
        handler.decline()
        drain()
        assertEquals(ServerPackHandler.REQUIRED_DISCONNECT, ui.disconnect)
        assertEquals(listOf<ServerPackStatus?>(null), ui.saved)
        replies()
    }

    @Test
    fun `declining a required pack pushes pending requests without replying over the closed connection`() {
        val wire = mutableListOf<Pair<UUID, PackResponse>>()
        val logged = mutableListOf<Pair<UUID, PackResponse>>()
        val saved = mutableListOf<ServerPackStatus?>()
        var disconnected: String? = null
        val recording = object : ServerPackUi {
            override fun prompt(prompt: PackPrompt) = Unit
            override fun closePrompt() = Unit
            override fun disconnect(reason: String) {
                disconnected = reason
                val previous = manager.replies
                manager.replies = { id, response ->
                    logged += id to response
                    previous(id, response)
                }
            }
            override fun saveStatus(status: ServerPackStatus?): Boolean {
                saved += status
                return true
            }
        }
        manager = ServerPackManager(downloads, ServerPackReloads(source) { tasks += { manager.reloadSucceeded() } }) { tasks += it }
        handler = ServerPackHandler(manager, recording)
        handler.connect({ id, response -> wire += id to response }, ServerPackStatus.PROMPT)
        handler.push(a, "https://example.invalid/a.zip", "", false, null)
        handler.push(b, "https://example.invalid/b.zip", "", true, null)
        handler.decline()
        drain()
        assertEquals(ServerPackHandler.REQUIRED_DISCONNECT, disconnected)
        assertEquals(PromptState.DECLINED, manager.promptState)
        assertEquals(listOf(a to DECLINED, b to DECLINED), logged)
        assertEquals(emptyList<Pair<UUID, PackResponse>>(), wire)
        assertEquals(listOf<ServerPackStatus?>(null), saved)
    }

    @Test
    fun `declining optional pending requests answers each declined`() {
        setup(ServerPackStatus.PROMPT)
        push(a)
        push(b)
        handler.decline()
        drain()
        replies(a to DECLINED, b to DECLINED)
        assertEquals(listOf<ServerPackStatus?>(ServerPackStatus.DISABLED), ui.saved)
        assertEquals(PromptState.DECLINED, manager.promptState)
    }

    @Test
    fun `prompts collect pending requests`() {
        setup(ServerPackStatus.PROMPT)
        push(a)
        push(b, required = true)
        assertEquals(listOf(a, b), ui.prompt!!.requests.map { it.id })
        assertEquals(true, ui.prompt!!.required)
    }

    @Test
    fun `invalid urls`() {
        setup(ServerPackStatus.ENABLED)
        push(a, url = "ftp://h/p.zip")
        push(b, url = "not a url")
        replies(a to INVALID_URL, b to INVALID_URL)
    }

    @Test
    fun `a failed download discards the batch`() {
        setup(ServerPackStatus.PROMPT)
        push(a)
        push(b)
        failing += a
        handler.accept()
        drain()
        replies(a to ACCEPTED, b to ACCEPTED, a to DOWNLOAD_FAILED, b to DISCARDED)
    }

    private fun pushAll(vararg ids: UUID) {
        for (id in ids) handler.push(id, "https://example.invalid/$id.zip", "", false, null)
        drain()
    }

    @Test
    fun `packs pushed together answer step by step in push order`() {
        setup(ServerPackStatus.ENABLED)
        pushAll(a, b, c)
        replies(a to ACCEPTED, b to ACCEPTED, c to ACCEPTED, a to DOWNLOADED, b to DOWNLOADED, c to DOWNLOADED, a to APPLIED, b to APPLIED, c to APPLIED)
    }

    @Test
    fun `one failed download of a batch answers in push order`() {
        setup(ServerPackStatus.ENABLED)
        failing += b
        pushAll(a, b, c)
        replies(a to ACCEPTED, b to ACCEPTED, c to ACCEPTED, a to DISCARDED, b to DOWNLOAD_FAILED, c to DISCARDED)
    }

    /** Batches end by [finish], reloads by [reload]. */
    private inner class Steps {
        val batches = ArrayDeque<Pair<List<UUID>, (BatchResult) -> Unit>>()
        var reloads = 0
        val stored = object : ServerPackDownloads {
            override fun download(requests: List<DownloadRequest>, current: () -> Boolean, callback: (BatchResult) -> Unit) {
                batches += requests.map { it.id } to callback
            }
        }

        init {
            manager = ServerPackManager(stored, ServerPackReloads(source) { reloads++ }) { tasks += it }
            handler = ServerPackHandler(manager, ui)
            handler.connect({ id, response -> replies += Pair(id, response) }, ServerPackStatus.ENABLED)
        }

        fun finish(vararg failed: UUID) {
            val (ids, callback) = batches.removeFirst()
            callback(BatchResult(ids.filter { it !in failed }.associateWith { TestPacks.zip(root / "$it.zip", mapOf("pack.mcmeta" to TestPacks.META)) }, failed.toSet()))
            drain()
        }

        fun reload(expected: Int) {
            assertEquals(expected, reloads)
            manager.reloadSucceeded()
            drain()
        }
    }

    @Test
    fun `a pack pushed during a download joins the next batch and the reload waits for both`() {
        val steps = Steps()
        pushAll(a)
        pushAll(b)
        replies(a to ACCEPTED, b to ACCEPTED)
        steps.finish()
        replies(a to DOWNLOADED)
        assertEquals(0, steps.reloads)
        steps.finish()
        replies(b to DOWNLOADED)
        steps.reload(1)
        replies(a to APPLIED, b to APPLIED)
    }

    @Test
    fun `a pack pushed during a reload is loaded by a second one`() {
        val steps = Steps()
        pushAll(a)
        steps.finish()
        replies(a to ACCEPTED, a to DOWNLOADED)
        pushAll(b)
        steps.finish()
        replies(b to ACCEPTED, b to DOWNLOADED)
        steps.reload(1)
        replies(a to APPLIED)
        steps.reload(2)
        replies(a to APPLIED, b to APPLIED)
    }

    @Test
    fun `a failed later batch discards a pack that was already downloaded`() {
        val steps = Steps()
        pushAll(a)
        pushAll(b)
        steps.finish()
        steps.finish(b)
        replies(a to ACCEPTED, b to ACCEPTED, a to DOWNLOADED, a to DISCARDED, b to DOWNLOAD_FAILED)
    }

    @Test
    fun `a failed reload keeps the active packs and answers for the others`() {
        val steps = Steps()
        pushAll(a)
        steps.finish()
        steps.reload(1)
        pushAll(b)
        steps.finish()
        pushAll(c)
        replies.clear()
        manager.recover()
        drain()
        replies(b to ACTIVATION_FAILED, c to DISCARDED)
        manager.reloadSucceeded()
        drain()
        replies(a to APPLIED)
    }

    @Test
    fun `a removed or replaced pack sends nothing more`() {
        val steps = Steps()
        pushAll(a, b)
        handler.pop(b)
        pushAll(a)
        replies(a to ACCEPTED, b to ACCEPTED, a to ACCEPTED)
        steps.finish()
        replies()
        steps.finish()
        steps.reload(1)
        replies(a to DOWNLOADED, a to APPLIED)
    }

    @Test
    fun `a pack without pack mcmeta fails activation`() {
        setup(ServerPackStatus.PROMPT)
        manager.push(b, ServerPackDownload.validUrl("https://example.invalid/b.zip"), null)
        manager.promptState = PromptState.ALLOWED
        broken += a
        manager.push(a, ServerPackDownload.validUrl("https://example.invalid/a.zip"), null)
        drain()
        replies(a to ACCEPTED, a to DOWNLOADED, b to DISCARDED, a to ACTIVATION_FAILED)
        assertEquals(emptyList<Any>(), source.packs)
    }

    @Test
    fun `prompt replies go out before a reload in the same update reports applied`() {
        manager = ServerPackManager(downloads, ServerPackReloads(source) { manager.reloadSucceeded() }) { tasks += it }
        manager.replies = { id, response -> replies += Pair(id, response) }
        manager.push(b, ServerPackDownload.validUrl("https://example.invalid/b.zip"), null)
        manager.promptState = PromptState.ALLOWED
        manager.pushLocal(a, TestPacks.zip(root / "a.zip", mapOf("pack.mcmeta" to TestPacks.META)))
        manager.decline()
        drain()
        replies(a to ACCEPTED, b to DECLINED, a to APPLIED)
    }

    @Test
    fun `activation failed and discarded replies go out before a reload in the same update reports applied`() {
        manager = ServerPackManager(downloads, ServerPackReloads(source) { manager.reloadSucceeded() }) { tasks += it }
        manager.replies = { id, response -> replies += Pair(id, response) }
        manager.promptState = PromptState.ALLOWED
        manager.pushLocal(a, TestPacks.zip(root / "a.zip", mapOf("pack.mcmeta" to TestPacks.META)))
        drain()
        replies(a to ACCEPTED, a to APPLIED)
        manager.promptState = PromptState.PENDING
        manager.pushLocal(b, TestPacks.zip(root / "b.zip", mapOf("pack.mcmeta" to TestPacks.META)))
        manager.promptState = PromptState.ALLOWED
        manager.pushLocal(c, TestPacks.zip(root / "c.zip", mapOf("x" to "")))
        drain()
        replies(c to ACCEPTED, b to DISCARDED, c to ACTIVATION_FAILED, a to APPLIED)
        assertEquals(1, source.packs.size)
    }

    @Test
    fun `pushing a pack again replaces it`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies.clear()
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        assertEquals(1, source.packs.size)
        assertEquals(1, manager.entries.size)
    }

    @Test
    fun `pop unloads silently`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies.clear()
        handler.pop(a)
        drain()
        replies()
        assertEquals(emptyList<Any>(), source.packs)
        assertEquals(emptyList<Any>(), manager.entries)
    }

    @Test
    fun `every applied pack is reported again`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        push(b)
        replies.clear()
        push(c)
        replies(c to ACCEPTED, c to DOWNLOADED, a to APPLIED, b to APPLIED, c to APPLIED)
        assertEquals(3, source.packs.size)
    }

    @Test
    fun `leaving unloads without replies`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies.clear()
        handler.leave(false)
        drain()
        replies()
        assertEquals(emptyList<Any>(), source.packs)
        assertEquals(PromptState.PENDING, manager.promptState)
    }

    @Test
    fun `the progress toast goes after its batch ended, so no later step shows it again`() {
        val current = ArrayList<() -> Boolean>()
        val downloads = object : ServerPackDownloads {
            override fun download(requests: List<DownloadRequest>, live: () -> Boolean, callback: (BatchResult) -> Unit) {
                current += live
            }
        }
        val dismissed = ArrayList<Boolean>()
        val dismissing = object : ServerPackUi by ui {
            override fun dismissProgress() {
                current.lastOrNull()?.let { dismissed += it() }
            }
        }
        manager = ServerPackManager(downloads, ServerPackReloads(source) {}) { tasks += it }
        handler = ServerPackHandler(manager, dismissing)
        handler.connect({ _, _ -> }, ServerPackStatus.ENABLED)
        push(a)
        assertTrue(current.single()())
        handler.leave(false)
        assertEquals(listOf(false), dismissed)
    }

    @Test
    fun `leaving with a reload that completes at once deletes the packs before it returns`() {
        manager = ServerPackManager(downloads, ServerPackReloads(source) { manager.reloadSucceeded() }) { tasks += it }
        handler = ServerPackHandler(manager, ui)
        handler.connect({ id, response -> replies += Pair(id, response) }, ServerPackStatus.ENABLED)
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        handler.leave(false)
        assertEquals(emptyList<Any>(), manager.entries)
        assertEquals(emptyList<Any>(), source.packs)
        assertFalse(manager.activationPending)
        drain()
        replies()
        assertEquals(emptyList<Any>(), manager.entries)
    }


    @Test
    fun `an old download batch cannot affect a replacement connection`() {
        val callbacks = mutableListOf<(BatchResult) -> Unit>()
        val currents = mutableListOf<() -> Boolean>()
        val queued = ArrayDeque<() -> Unit>()
        val stored = object : ServerPackDownloads {
            override fun download(requests: List<DownloadRequest>, current: () -> Boolean, callback: (BatchResult) -> Unit) {
                callbacks += callback
                currents += current
            }
        }
        val ref = arrayOfNulls<ServerPackManager>(1)
        val mgr = ServerPackManager(stored, ServerPackReloads(source) { queued += { ref[0]!!.reloadSucceeded() } }) { queued += it }
        ref[0] = mgr
        val h = ServerPackHandler(mgr, ui)
        val repliesA = mutableListOf<Pair<UUID, PackResponse>>()
        h.connect({ id, response -> repliesA += id to response }, ServerPackStatus.ENABLED)
        h.push(a, "https://example.invalid/a.zip", "", false, null)
        while (queued.isNotEmpty()) queued.removeFirst()()
        assertEquals(1, callbacks.size)
        assertTrue(currents[0]())

        val repliesB = mutableListOf<Pair<UUID, PackResponse>>()
        h.connect({ id, response -> repliesB += id to response }, ServerPackStatus.ENABLED)
        h.push(c, "https://example.invalid/c.zip", "", false, null)
        while (queued.isNotEmpty()) queued.removeFirst()()
        assertEquals(2, callbacks.size)
        assertFalse(currents[0]())
        callbacks[1](BatchResult(listOf(a, c).associateWith { TestPacks.zip(root / "$it.zip", mapOf("pack.mcmeta" to TestPacks.META)) }, emptySet()))
        while (queued.isNotEmpty()) queued.removeFirst()()
        assertEquals(ActivationState.ACTIVE, mgr.entries.single { it.id == c }.activation)
        val before = repliesB.toList()

        callbacks[0](BatchResult(emptyMap(), setOf(a)))
        while (queued.isNotEmpty()) queued.removeFirst()()
        assertEquals(before, repliesB)
        assertEquals(ActivationState.ACTIVE, mgr.entries.single { it.id == c }.activation)
    }

    @Test
    fun `a play transfer keeps active and downloading packs but fences old batches from new replies`() {
        val callbacks = mutableListOf<(BatchResult) -> Unit>()
        val queued = ArrayDeque<() -> Unit>()
        val stored = object : ServerPackDownloads {
            override fun download(requests: List<DownloadRequest>, current: () -> Boolean, callback: (BatchResult) -> Unit) {
                callbacks += callback
            }
        }
        val ref = arrayOfNulls<ServerPackManager>(1)
        val mgr = ServerPackManager(stored, ServerPackReloads(source) { queued += { ref[0]!!.reloadSucceeded() } }) { queued += it }
        ref[0] = mgr
        val h = ServerPackHandler(mgr, ui)
        val repliesA = mutableListOf<Pair<UUID, PackResponse>>()
        h.connect({ id, response -> repliesA += id to response }, ServerPackStatus.ENABLED)
        mgr.pushLocal(b, TestPacks.zip(root / "b.zip", mapOf("pack.mcmeta" to TestPacks.META)))
        while (queued.isNotEmpty()) queued.removeFirst()()
        assertEquals(ActivationState.ACTIVE, mgr.entries.single { it.id == b }.activation)

        h.push(a, "https://example.invalid/a.zip", "", false, null)
        while (queued.isNotEmpty()) queued.removeFirst()()
        assertEquals(1, callbacks.size)
        h.leave(keep = true)
        val repliesB = mutableListOf<Pair<UUID, PackResponse>>()
        h.connect({ id, response -> repliesB += id to response }, ServerPackStatus.ENABLED)
        while (queued.isNotEmpty()) queued.removeFirst()()

        assertEquals(2, callbacks.size)

        callbacks[0](BatchResult(emptyMap(), setOf(a)))
        while (queued.isNotEmpty()) queued.removeFirst()()
        assertEquals(emptyList<Pair<UUID, PackResponse>>(), repliesB)
        assertEquals(listOf(b, a), mgr.entries.map { it.id })
        assertEquals(ActivationState.ACTIVE, mgr.entries.first().activation)
    }

    @Test
    fun `an open question is lost at a transfer and asked anew when the pack comes again`() {
        setup(ServerPackStatus.PROMPT)
        push(a)
        assertEquals(listOf(a), ui.prompt!!.requests.map { it.id })
        handler.leave(keep = true)
        handler.connect({ id, response -> replies += Pair(id, response) }, ServerPackStatus.PROMPT)
        drain()
        replies()
        assertEquals(null, ui.prompt)
        assertEquals(emptyList<ServerPackStatus?>(), ui.saved)
        assertEquals(0, source.packs.size)
        assertEquals(ServerPackStatus.PROMPT, handler.status)
        push(a)
        assertEquals(listOf(a), ui.prompt!!.requests.map { it.id })
        handler.accept()
        drain()
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
    }

    @Test
    fun `a required question of a declined server is lost the same way`() {
        setup(ServerPackStatus.DISABLED)
        push(a, required = true)
        handler.leave(keep = true)
        handler.connect({ id, response -> replies += Pair(id, response) }, ServerPackStatus.DISABLED)
        drain()
        replies()
        assertEquals(null, ui.prompt)
        assertEquals(null, ui.disconnect)
        assertEquals(ServerPackStatus.DISABLED, handler.status)
    }

    @Test
    fun `an open question is lost at a reconfiguration`() {
        setup(ServerPackStatus.PROMPT)
        push(a)
        reconfigure()
        drain()
        replies()
        assertEquals(null, ui.prompt)
        push(b)
        assertEquals(listOf(b), ui.prompt!!.requests.map { it.id })
    }

    private fun reconfigure() {
        manager.beginPhase()
        handler.dropPrompt()
    }

    @Test
    fun `a reconfiguration stops reporting packs that stay loaded`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        reconfigure()
        drain()
        replies()
        push(b)
        replies(b to ACCEPTED, b to DOWNLOADED, b to APPLIED)
        assertEquals(listOf(a, b), manager.entries.map { it.id })
        assertTrue(manager.entries.all { it.activation == ActivationState.ACTIVE })
        assertEquals(2, source.packs.size)
    }

    @Test
    fun `a reconfiguration while a pack downloads keeps it loaded without later replies`() {
        setup(ServerPackStatus.ENABLED)
        handler.push(a, "https://example.invalid/$a.zip", "", false, null)
        replies(a to ACCEPTED)
        reconfigure()
        drain()
        replies()
        assertEquals(ActivationState.ACTIVE, manager.entries.single().activation)
        assertEquals(1, source.packs.size)
    }

    @Test
    fun `a reconfiguration while a pack waits for its reload sends nothing more`() {
        setup(ServerPackStatus.ENABLED)
        handler.push(a, "https://example.invalid/$a.zip", "", false, null)
        while (!manager.activationPending) {
            assertTrue(tasks.isNotEmpty())
            tasks.removeFirst()()
        }
        replies(a to ACCEPTED, a to DOWNLOADED)
        reconfigure()
        drain()
        replies()
        assertEquals(ActivationState.ACTIVE, manager.entries.single().activation)
        assertEquals(1, source.packs.size)
    }

    @Test
    fun `a reconfiguration while a pack waits for reload and sends it again gets answers`() {
        setup(ServerPackStatus.ENABLED)
        handler.push(a, "https://example.invalid/$a.zip", "", false, null)
        while (!manager.activationPending) {
            assertTrue(tasks.isNotEmpty())
            tasks.removeFirst()()
        }
        replies(a to ACCEPTED, a to DOWNLOADED)
        reconfigure()
        handler.push(a, "https://example.invalid/$a.zip", "", false, null)
        drain()
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        assertEquals(1, source.packs.size)
        assertEquals(1, manager.entries.size)
        assertEquals(ActivationState.ACTIVE, manager.entries.single().activation)
    }

    @Test
    fun `a reconfiguration with the same pack again answers for it`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        reconfigure()
        drain()
        replies()
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        assertEquals(1, source.packs.size)
        assertEquals(1, manager.entries.size)
        assertEquals(ActivationState.ACTIVE, manager.entries.single().activation)
    }

    @Test
    fun `a reconfiguration with the same pack under another id answers only for the new id`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        reconfigure()
        drain()
        replies()
        handler.push(b, "https://example.invalid/$a.zip", "", false, null)
        drain()
        replies(b to ACCEPTED, b to DOWNLOADED, b to APPLIED)
        assertEquals(listOf(a, b), manager.entries.map { it.id })
        assertTrue(manager.entries.all { it.activation == ActivationState.ACTIVE })
        assertEquals(2, source.packs.size)
    }

    @Test
    fun `a failed new pack after a reconfiguration does not report the old pack`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        reconfigure()
        drain()
        replies()
        broken += b
        push(b)
        replies(b to ACCEPTED, b to DOWNLOADED, b to ACTIVATION_FAILED)
        assertEquals(a, manager.entries.single().id)
        assertEquals(ActivationState.ACTIVE, manager.entries.single().activation)
        assertEquals(1, source.packs.size)
    }

    @Test
    fun `a new pack failing to download after a reconfiguration does not report the old pack`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        reconfigure()
        drain()
        replies()
        failing += b
        push(b)
        replies(b to ACCEPTED, b to DOWNLOAD_FAILED)
        assertEquals(a, manager.entries.single().id)
        assertEquals(ActivationState.ACTIVE, manager.entries.single().activation)
        assertEquals(1, source.packs.size)
    }

    @Test
    fun `popping a kept pack after a reconfiguration unloads it silently`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        reconfigure()
        handler.pop(a)
        drain()
        replies()
        assertEquals(emptyList<Any>(), manager.entries)
        assertEquals(emptyList<Any>(), source.packs)
    }

    @Test
    fun `a transfer does not report kept packs applied again`() {
        setup(ServerPackStatus.ENABLED)
        push(a)
        replies(a to ACCEPTED, a to DOWNLOADED, a to APPLIED)
        handler.leave(keep = true)
        drain()
        val next = mutableListOf<Pair<UUID, PackResponse>>()
        handler.connect({ id, response -> next += id to response }, ServerPackStatus.ENABLED)
        drain()
        push(b)
        drain()
        assertEquals(listOf(b to ACCEPTED, b to DOWNLOADED, b to APPLIED), next)
        assertEquals(listOf(a, b), manager.entries.map { it.id })
        assertTrue(manager.entries.all { it.activation == ActivationState.ACTIVE })
        assertEquals(2, source.packs.size)
    }

    @Test
    fun `a kept download completing after a transfer stays loaded without replies`() {
        val callbacks = mutableListOf<(BatchResult) -> Unit>()
        val queued = ArrayDeque<() -> Unit>()
        val stored = object : ServerPackDownloads {
            override fun download(requests: List<DownloadRequest>, current: () -> Boolean, callback: (BatchResult) -> Unit) {
                callbacks += callback
            }
        }
        val ref = arrayOfNulls<ServerPackManager>(1)
        val mgr = ServerPackManager(stored, ServerPackReloads(source) { queued += { ref[0]!!.reloadSucceeded() } }) { queued += it }
        ref[0] = mgr
        val h = ServerPackHandler(mgr, ui)
        val old = mutableListOf<Pair<UUID, PackResponse>>()
        h.connect({ id, response -> old += id to response }, ServerPackStatus.ENABLED)
        h.push(a, "https://example.invalid/$a.zip", "", false, null)
        assertEquals(listOf(a to ACCEPTED), old)
        h.leave(keep = true)
        val next = mutableListOf<Pair<UUID, PackResponse>>()
        h.connect({ id, response -> next += id to response }, ServerPackStatus.ENABLED)
        while (queued.isNotEmpty()) queued.removeFirst()()
        assertEquals(1, callbacks.size)
        callbacks[0](BatchResult(mapOf(a to TestPacks.zip(root / "$a.zip", mapOf("pack.mcmeta" to TestPacks.META))), emptySet()))
        while (queued.isNotEmpty()) queued.removeFirst()()
        assertEquals(emptyList<Pair<UUID, PackResponse>>(), next)
        assertEquals(ActivationState.ACTIVE, mgr.entries.single().activation)
        assertEquals(1, source.packs.size)
    }

    @Test
    fun `an accepted pack stays active over a transfer without a reload under every policy`() {
        for (status in ServerPackStatus.entries) {
            var reloads = 0
            source.packs = emptyList()
            manager = ServerPackManager(downloads, ServerPackReloads(source) { reloads++; tasks += { manager.reloadSucceeded() } }) { tasks += it }
            handler = ServerPackHandler(manager, ui)
            handler.connect({ _, _ -> }, ServerPackStatus.ENABLED)
            push(a)
            assertEquals(1, reloads)
            handler.leave(keep = true)
            handler.connect({ id, response -> replies += Pair(id, response) }, status)
            drain()
            assertEquals(1, reloads)
            assertEquals(ActivationState.ACTIVE, manager.entries.single().activation)
            replies()
        }
    }

    @Test
    fun `an unstarted pack kept across a transfer downloads for the replacement connection`() {
        val downloadsStarted = mutableListOf<List<UUID>>()
        val callbacks = mutableListOf<(BatchResult) -> Unit>()
        val queued = ArrayDeque<() -> Unit>()
        val stored = object : ServerPackDownloads {
            override fun download(requests: List<DownloadRequest>, current: () -> Boolean, callback: (BatchResult) -> Unit) {
                downloadsStarted += requests.map { it.id }
                callbacks += callback
            }
        }
        val ref = arrayOfNulls<ServerPackManager>(1)
        val mgr = ServerPackManager(stored, ServerPackReloads(source) { queued += { ref[0]!!.reloadSucceeded() } }) { queued += it }
        ref[0] = mgr
        val h = ServerPackHandler(mgr, ui)
        val repliesA = mutableListOf<Pair<UUID, PackResponse>>()
        h.connect({ id, response -> repliesA += id to response }, ServerPackStatus.ENABLED)
        h.push(a, "https://example.invalid/a.zip", "", false, null)
        assertTrue(queued.isNotEmpty())
        h.leave(keep = true)
        val repliesB = mutableListOf<Pair<UUID, PackResponse>>()
        h.connect({ id, response -> repliesB += id to response }, ServerPackStatus.ENABLED)
        while (queued.isNotEmpty()) queued.removeFirst()()
        assertEquals(listOf(listOf(a)), downloadsStarted)
        assertEquals(listOf(a), mgr.entries.map { it.id })
        assertEquals(emptyList<Pair<UUID, PackResponse>>(), repliesB)
        assertEquals(emptyList<Pair<UUID, PackResponse>>(), repliesA.drop(1))
    }

    @Test
    fun `world pack`() {
        setup(ServerPackStatus.PROMPT)
        handler.pushWorld(TestPacks.zip(root / "resources.zip", mapOf("pack.mcmeta" to TestPacks.META)))
        drain()
        assertEquals(1, source.packs.size)
        assertEquals("server/", source.packs.single().id.substring(0, 7))
    }

    @Test
    fun `the world pack reports once whether it was applied`() {
        setup(ServerPackStatus.PROMPT)
        val results = mutableListOf<Boolean>()
        handler.pushWorld(TestPacks.zip(root / "resources.zip", mapOf("pack.mcmeta" to TestPacks.META))) { results += it }
        drain()
        manager.pushLocal(b, TestPacks.zip(root / "b.zip", mapOf("pack.mcmeta" to TestPacks.META)))
        drain()
        assertEquals(listOf(true), results)

        setup(ServerPackStatus.PROMPT)
        results.clear()
        handler.pushWorld(TestPacks.zip(root / "broken.zip", mapOf("x" to ""))) { results += it }
        drain()
        assertEquals(listOf(false), results)
        assertEquals(emptyList<Any>(), source.packs)
    }

    @Test
    fun `a fenced manager starts no batch until the next connection`() {
        val current = mutableListOf<() -> Boolean>()
        var cancels = 0
        val stored = object : ServerPackDownloads {
            override fun download(requests: List<DownloadRequest>, live: () -> Boolean, callback: (BatchResult) -> Unit) {
                current += live
            }

            override fun cancel() {
                cancels++
            }
        }
        manager = ServerPackManager(stored, ServerPackReloads(source) { tasks += { manager.reloadSucceeded() } }) { tasks += it }
        handler = ServerPackHandler(manager, ui)
        handler.connect({ id, response -> replies += Pair(id, response) }, ServerPackStatus.ENABLED)
        drain()
        push(a)
        assertTrue(current.single()())
        val before = cancels

        manager.fence()
        assertFalse(current.single()())
        assertEquals(before + 1, cancels)
        push(b)
        assertEquals(1, current.size)

        handler.leave(true)
        handler.connect({ id, response -> replies += Pair(id, response) }, ServerPackStatus.ENABLED)
        drain()
        assertTrue(current.last()())
        assertEquals(listOf(a, b), manager.entries.map { it.id })
    }
}
