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

package org.libreblock.config

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.config.SharedHomeChild.SHARED
import org.libreblock.config.SharedHomeChild.awaitEnd
import org.libreblock.config.SharedHomeChild.stopChild
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.data.container.creative.SavedHotbars
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.div
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** Two clients that save into one home in the background, as fast as they can. */
class SharedQueueTest {
    @TempDir
    lateinit var home: Path
    private val previous = ProfileOptions.path
    private val hotReloading = ProfileOptions.hotReloading

    @BeforeEach
    fun use() {
        ProfileOptions.path = home / "profiles"
        ProfileOptions.hotReloading = false
        SharedHomeChild.options(home).save()
        ServerList(home).apply { add(ServerData(SHARED, SHARED), false) }.save()
        SharedHomeChild.Accounts().apply { load() }.run { save(selected) }
    }

    @AfterEach
    fun reset() {
        ProfileOptions.path = previous
        ProfileOptions.hotReloading = hotReloading
    }

    private fun log(name: String) = home / "${SharedHomeChild.QUEUED}$name.log"

    /** The last number that [name] knows to be on the disk. */
    private fun saved(name: String) = log(name).readLines().lastOrNull { it.startsWith("saved ") }?.substringAfter(' ')?.toInt() ?: 0

    private fun run(times: Int, pauseFirstAfter: Int? = null, action: (Map<String, Process>) -> Unit) {
        val clients = listOf("a", "b").associateWith {
            SharedHomeChild.start(home, SharedHomeChild.QUEUED + it, times, if (it == "a") pauseFirstAfter else null)
        }
        try {
            for ((name, client) in clients) SharedHomeChild.awaitReady(home, SharedHomeChild.QUEUED + name, client)
            Files.createFile(home / SharedHomeChild.START)
            action(clients)
        } finally {
            for (client in clients.values) client.stopChild()
        }
    }

    /** Everything [name] saved up to some number is there, and nothing after it; returns the number. */
    private fun all(name: String, names: Collection<String>, kind: String): Int {
        val numbers = names.filter { it.startsWith(name) }.map { it.removePrefix(name).toInt() }.sorted()
        assertEquals((1..numbers.size).toList(), numbers, "$kind of $name")
        assertTrue(numbers.size >= saved(name), "$kind of $name: ${numbers.size} instead of ${saved(name)}")
        return numbers.size
    }

    private fun check(complete: Map<String, Int>) {
        val servers = ServerList(home).apply { load() }
        val accounts = SharedHomeChild.Accounts().apply { load() }.selected.entries.keys
        val options = SharedHomeChild.options(home)
        assertTrue(options.load())
        val hotbars = SavedHotbars(home / "hotbar.nbt")
        for (name in listOf("a", "b")) {
            val server = all(name, servers.visible.map { it.name }.filter { it != SHARED }, "servers")
            val account = all(name, accounts, "accounts")
            val number = complete[name] ?: continue
            assertEquals(number, server)
            assertEquals(number, account)
            assertEquals(5 + number % 5, (if (name == "a") options.renderDistance else options.simulationDistance).value)
            assertEquals(1.0 + number % 40 / 10.0, (if (name == "a") options.chatDelay else options.notificationDisplayTime).value, 0.001)
            assertEquals(SharedHomeChild.hotbar(number), hotbars.raw(if (name == "a") 1 else 2))
            assertEquals(number, servers[SHARED]!!.let { if (name == "a") it.acceptedCodeOfConduct else it.icon!!.single().toInt() })
        }
        // changed by both: the whole value of one of them
        if (complete.size == 2) {
            assertTrue(options.fov.value in complete.map { (name, number) -> (if (name == "a") 30 else 70) + number % 40 }, "${options.fov.value}")
            assertTrue(hotbars.raw(0) in complete.map { (name, number) -> SharedHomeChild.hotbar(number + if (name == "a") 1000 else 2000) })
        }
        val files = Files.walk(home).use { files -> files.map { it.fileName.toString() }.toList() }
        assertEquals(emptyList<String>(), files.filter { ".corrupt" in it || ".unsaved" in it || ".bak" in it }, "$files")
        if (complete.size == 2) assertEquals(emptyList<String>(), files.filter { it.endsWith(".tmp") })
        for (folder in listOf(home, ProfileOptions.path / "libreblock" / "account")) assertTrue(measureTime { FolderLock.hold(folder) {} } < 1.seconds, "a lock is left in $folder")
    }

    @Test
    fun `clients that are closed lose nothing`() {
        run(TIMES) { clients -> for ((name, client) in clients) assertEquals(0, client.awaitEnd(), log(name).readText()) }
        check(mapOf("a" to TIMES, "b" to TIMES))
    }

    @Test
    fun `a client that is killed in the middle costs the other one nothing`() {
        val pausedAt = 40
        run(TIMES, pauseFirstAfter = pausedAt) { clients ->
            val client = clients.getValue("a")
            SharedHomeChild.await(client, "client a to queue saves behind a held disk") {
                saved("a") == pausedAt && SharedHomeChild.PAUSED in log("a").readText()
            }
            assertTrue(client.isAlive)
            client.stopChild()
            assertEquals(0, clients.getValue("b").awaitEnd(), log("b").readText())
        }
        check(mapOf("b" to TIMES))
        assertEquals(pausedAt, ServerList(home).apply { load() }.visible.count { it.name.startsWith("a") })
        assertEquals(pausedAt, SharedHomeChild.Accounts().apply { load() }.selected.entries.keys.count { it.startsWith("a") })
    }

    @Test
    fun `clients that are killed again and again leave whole files`() {
        for (round in 1..ROUNDS) {
            Files.deleteIfExists(home / SharedHomeChild.START)
            run(100_000) { clients ->
                TimeUnit.MILLISECONDS.sleep(100L + 37 * round)
                for (client in clients.values) client.destroyForcibly()
            }
            check(emptyMap())
            // the next ones count from the start again
            ServerList(home).apply { load(); visible.filter { it.name != SHARED }.forEach(::remove) }.save()
            SharedHomeChild.Accounts().apply { load() }.run { selected.entries.clear(); save(selected) }
        }
    }

    private companion object {
        const val TIMES = 100
        const val ROUNDS = 6
    }
}
