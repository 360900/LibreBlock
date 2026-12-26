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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.server.ServerList
import org.libreblock.config.SharedHomeChild.awaitEnd
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.data.accounts.types.offline.OfflineAccount
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.div
import kotlin.io.path.readText

/** Clients that share a home keep what the others save. */
class SharedHomeTest {
    @TempDir
    lateinit var home: Path
    private val previous = ProfileOptions.path
    private val hotReloading = ProfileOptions.hotReloading

    @BeforeEach
    fun use() {
        ProfileOptions.path = home / "profiles"
        ProfileOptions.hotReloading = false
    }

    @AfterEach
    fun reset() {
        ProfileOptions.path = previous
        ProfileOptions.hotReloading = hotReloading
    }

    private fun accounts() = SharedHomeChild.Accounts().apply { load() }

    @Test
    fun `clients that save within the same milliseconds lose nothing`() {
        accounts().run { save(selected) }
        ServerList(home).save()
        val options = SharedHomeChild.options(home).apply { save() }
        val names = listOf("a", "b")
        val clients = names.associateWith { SharedHomeChild.start(home, it, SAVES) }
        try {
            while (clients.any { (name, client) -> client.isAlive && !SharedHomeChild.said(home, name, "ready") }) Thread.sleep(10)
            Files.createFile(home / SharedHomeChild.START)
            for ((name, client) in clients) assertEquals(0, client.awaitEnd(), (home / "$name.log").readText())
        } finally {
            for (client in clients.values) client.destroyForcibly()
        }
        val all = names.flatMap { name -> List(SAVES) { "$name$it" } }.toSet()
        assertEquals(emptySet<String>(), all - ServerList(home).apply { load() }.visible.map { it.name }.toSet(), "servers")
        assertEquals(emptySet<String>(), all - accounts().selected.entries.keys, "accounts")
        val saved = SharedHomeChild.options(home).apply { load() }
        assertEquals(options.glintSpeed.value + SAVES * 0.01, saved.glintSpeed.value, 0.001, "glintSpeed")
        assertEquals(options.gamma.value + SAVES * 0.01, saved.gamma.value, 0.001, "gamma")
    }

    @Test
    fun `an account removed here stays removed and one added there is kept`() {
        accounts().run {
            for (name in listOf("Old", "Kept")) selected.entries[name] = OfflineAccount(name, null)
            save(selected)
        }
        val first = accounts()
        val second = accounts()
        first.selected.entries["New"] = OfflineAccount("New", null)
        first.save(first.selected)
        second.selected.entries -= "Old"
        second.save(second.selected)
        second.selected.entries["Second"] = OfflineAccount("Second", null)
        second.save(second.selected)
        assertEquals(setOf("Kept", "New", "Second"), accounts().selected.entries.keys.toSet())
    }

    @Test
    fun `an option another client changed stays, one changed in both is the last one`() {
        val file = home / "options.txt"
        SharedHomeChild.options(home).save()
        val first = SharedHomeChild.options(home).apply { load() }
        val second = SharedHomeChild.options(home).apply { load() }
        first.renderDistance.set(7)
        first.mipmapLevels.set(1)
        first.save()
        second.mipmapLevels.set(2)
        repeat(2) { second.save() }
        val lines = Files.readAllLines(file)
        assertEquals(listOf("mipmapLevels:2", "renderDistance:7"), lines.filter { it.startsWith("mipmapLevels:") || it.startsWith("renderDistance:") }.sorted())
    }

    private companion object {
        const val SAVES = 25
    }
}
