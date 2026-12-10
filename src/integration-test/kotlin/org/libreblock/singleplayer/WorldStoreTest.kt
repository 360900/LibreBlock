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

package org.libreblock.singleplayer

import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path

@Test(groups = ["singleplayer"])
class WorldStoreTest {
    private lateinit var previousPath: Path
    private var previousHotReloading = false
    private var previousSaving = true
    private lateinit var config: Path
    private lateinit var data: Path

    @BeforeMethod
    fun setup() {
        previousPath = ProfileOptions.path
        previousHotReloading = ProfileOptions.hotReloading
        previousSaving = ProfileOptions.saving
        ProfileOptions.hotReloading = false
        ProfileOptions.saving = false
        config = Files.createTempDirectory("libreblock-world-config")
        data = Files.createTempDirectory("libreblock-world-data")
        ProfileOptions.path = config
    }

    @AfterMethod
    fun teardown() {
        ProfileOptions.path = previousPath
        ProfileOptions.hotReloading = previousHotReloading
        ProfileOptions.saving = previousSaving
        config.toFile().deleteRecursively()
        data.toFile().deleteRecursively()
    }

    private fun profileFile(): Path = config.resolve("libreblock").resolve("singleplayer").resolve("Default.json")

    private fun store(manager: StorageProfileManager<SingleplayerProfile> = TestWorldProfileManager()): WorldStore {
        return WorldStore(data, manager).also { it.load() }
    }

    fun `manager is registered`() {
        assertTrue(ProfileManagers.any { it === SingleplayerProfileManager.INSTANCE })
    }

    fun `creates, reloads, renames and deletes a world`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "  Test World  ", seed = "42", viewDistance = 12))

        assertEquals("Test World", world.name)
        assertTrue(Files.isDirectory(store.directory(world)))
        assertEquals(world, store.get(world.id))
        assertTrue(Files.isRegularFile(profileFile()))
        assertFalse(Files.exists(profileFile().resolveSibling("Default.json.tmp")))

        val node = Jackson.MAPPER.readTree(Files.readString(profileFile()))
        assertEquals(1, node["version"].asInt())
        assertEquals(1, node["worlds"].size())

        val reloaded = store(TestWorldProfileManager())
        val loaded = requireNotNull(reloaded.get(world.id))
        assertEquals("Test World", loaded.name)
        assertEquals("42", loaded.seed)
        assertEquals(12, loaded.viewDistance)

        val directory = reloaded.directory(loaded)
        reloaded.rename(loaded, "Renamed")
        assertEquals("Renamed", loaded.name)
        assertEquals(directory, reloaded.directory(loaded))
        assertEquals("Renamed", store(TestWorldProfileManager()).get(world.id)?.name)

        reloaded.delete(loaded)
        assertNull(reloaded.get(world.id))
        assertFalse(Files.exists(directory))
        assertTrue(store(TestWorldProfileManager()).worlds.isEmpty())
    }

    fun `recreates a world with the same settings and a fresh directory`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Old", seed = "42", gameMode = "Creative", difficulty = "Hard", allowCommands = true))
        world.lastPlayed = kotlin.time.Clock.System.now()
        val oldDirectory = store.directory(world)
        Files.writeString(oldDirectory.resolve("marker"), "old")

        val fresh = store.recreate(world)

        assertEquals("Old", fresh.name)
        assertEquals("42", fresh.seed)
        assertEquals("Creative", fresh.gameMode)
        assertEquals("Hard", fresh.difficulty)
        assertTrue(fresh.allowCommands)
        assertFalse(fresh.id == world.id)
        assertNull(fresh.lastPlayed)
        assertFalse(Files.exists(oldDirectory))
        assertNull(store.get(world.id))
        assertEquals(fresh, store.get(fresh.id))
        assertTrue(Files.isDirectory(store.directory(fresh)))
    }

    fun `allocates the world directory from the id`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Folder"))

        assertEquals(data.resolve("worlds").resolve(world.id.toString()), store.directory(world))
        assertFalse(store.directory(world).fileName.toString().contains("Folder"))
    }

    fun `world lock follows the world directory`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Locked"))

        store.lock(world).use {
            val error = try {
                store.lock(world)
                throw AssertionError("Second lock succeeded")
            } catch (error: WorldLockedException) {
                error
            }
            assertEquals(ProcessHandle.current().pid(), error.owner?.pid)
        }

        store.lock(world).close()
    }

    fun `recovers from corrupt metadata`() {
        val directory = config.resolve("libreblock").resolve("singleplayer")
        Files.createDirectories(directory)
        Files.writeString(directory.resolve("Default.json"), "{not json")

        val manager = SingleplayerProfileManager()
        manager.load()

        assertTrue(manager.selected.worlds.isEmpty())
        assertTrue(Files.isRegularFile(directory.resolve("Default.json.corrupt")))

        val store = WorldStore(data, manager)
        store.create(SingleplayerWorld(name = "Recovered"))
        assertTrue(Files.isRegularFile(directory.resolve("Default.json")))
    }
}

private class TestWorldProfileManager : StorageProfileManager<SingleplayerProfile>() {
    override val type get() = SingleplayerProfile
    override val latestVersion get() = 1
}
