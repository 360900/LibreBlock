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

import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.process.ManagedProcess
import org.libreblock.singleplayer.process.ProcessTestChild
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.WRITE
import java.util.zip.GZIPOutputStream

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

    fun `delete refuses an overlapping session lock in this process`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "In Use"))
        val save = Files.createDirectories(store.saveFolder(world))
        val level = Files.writeString(save.resolve(WorldFiles.LEVEL), "save data")
        val sessionLock = Files.writeString(save.resolve(WorldFiles.SESSION_LOCK), "\u2603")

        FileChannel.open(sessionLock, WRITE).use { channel ->
            channel.lock().use {
                assertFalse(store.delete(world))
                assertEquals("save data", Files.readString(level))
                assertTrue(Files.exists(sessionLock))
                assertEquals(world, store.get(world.id))
            }
        }

        assertTrue(store.delete(world))
        assertFalse(Files.exists(store.directory(world)))
        assertNull(store.get(world.id))
    }

    /** ui/world-list 31: another process may take the save lock between listing the world and confirming Delete. */
    fun `delete preserves the save and profile when another process takes the session lock after listing`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Listed"))
        val properties = Files.writeString(store.directory(world).resolve("server.properties"), "level-name=Listed")
        val save = Files.createDirectories(store.saveFolder(world))
        val level = save.resolve(WorldFiles.LEVEL)
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to mapOf("version" to 19133, "DataVersion" to 5136, "LevelName" to "Listed")), false, true)
        GZIPOutputStream(Files.newOutputStream(level)).use { it.write(buffer.toArray()) }
        val before = Files.readAllBytes(level)
        val sessionLock = Files.writeString(save.resolve(WorldFiles.SESSION_LOCK), "\u2603")
        assertEquals(store.summaries().single().state, WorldSummary.State.NORMAL)

        val command = listOf(FabricServer.java().toString(), "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, "lock", sessionLock.toString())
        ManagedProcess("holder", command, data, data.resolve("holder.log")).start().use { holder ->
            assertNotNull(holder.awaitLine { it.endsWith(" locked") })
            assertFalse(store.delete(world))
            assertEquals(store.summaries().single().state, WorldSummary.State.LOCKED)
            assertEquals(Files.readAllBytes(level), before)
            assertEquals(Files.readString(properties), "level-name=Listed")
            assertEquals(store(TestWorldProfileManager()).worlds.single().id, world.id)
            holder.stop("stop")
        }

        assertEquals(store.summaries().single().state, WorldSummary.State.NORMAL)
        assertTrue(store.delete(world))
        assertFalse(Files.exists(store.directory(world)))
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

    fun `names the world directory after the world`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Folder"))

        assertEquals(data.resolve("worlds").resolve("Folder"), store.directory(world))
        assertEquals("Folder", world.directoryName)
        assertTrue(Files.isDirectory(store.directory(world)))
    }

    fun `sanitizes invalid characters in world directory names`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "A/B\\C:D*E?F\"G<H>I|J"))

        assertEquals("A_B_C_D_E_F_G_H_I_J", world.directoryName)
        assertTrue(Files.isDirectory(store.directory(world)))
    }

    fun `appends suffixes to taken world directory names`() {
        val store = store()
        val first = store.create(SingleplayerWorld(name = "Same"))
        val second = store.create(SingleplayerWorld(name = "Same"))
        val third = store.create(SingleplayerWorld(name = "Same"))

        assertEquals("Same", first.directoryName)
        assertEquals("Same (1)", second.directoryName)
        assertEquals("Same (2)", third.directoryName)

        store.delete(second)
        assertEquals("Same (1)", store.create(SingleplayerWorld(name = "Same")).directoryName)

        Files.createDirectories(data.resolve("worlds").resolve("Orphan"))
        assertEquals("Orphan (1)", store.create(SingleplayerWorld(name = "Orphan")).directoryName)
    }

    fun `keeps legacy uuid folders`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Legacy"))
        val uuid = world.id.toString()
        Files.delete(store.directory(world))
        Files.createDirectories(data.resolve("worlds").resolve(uuid))
        world.directory = null
        store.save(world)

        val node = Jackson.MAPPER.readTree(Files.readString(profileFile()))
        (node["worlds"][0] as ObjectNode).remove("directory")
        Files.writeString(profileFile(), Jackson.MAPPER.writeValueAsString(node))

        val reloaded = store()
        val loaded = requireNotNull(reloaded.get(world.id))
        assertNull(loaded.directory)
        assertEquals(data.resolve("worlds").resolve(uuid), reloaded.directory(loaded))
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

    fun `resets values of a wrong type and skips broken entries`() {
        val store = store()
        val dated = store.create(SingleplayerWorld(name = "Dated"))
        store.markPlayed(dated)
        val far = store.create(SingleplayerWorld(name = "Far", viewDistance = 12))
        val intact = store.create(SingleplayerWorld(name = "Intact", seed = "7"))

        val node = Jackson.MAPPER.readTree(Files.readString(profileFile()))
        val worlds = node["worlds"] as ArrayNode
        (worlds[0] as ObjectNode).put("last_played", "2026-12-13 10:00")
        (worlds[1] as ObjectNode).put("view_distance", "far").put("created", "yesterday")
        worlds.insert(1, 5)
        Files.writeString(profileFile(), Jackson.MAPPER.writeValueAsString(node))

        val reloaded = store()
        assertEquals(listOf(dated.id, far.id, intact.id), reloaded.worlds.map { it.id })
        assertNull(reloaded.get(dated.id)!!.lastPlayed)
        assertEquals(dated.created.epochSeconds, reloaded.get(dated.id)!!.created.epochSeconds)
        assertEquals(8, reloaded.get(far.id)!!.viewDistance)
        assertEquals("Far", reloaded.get(far.id)!!.name)
        assertEquals("7", reloaded.get(intact.id)!!.seed)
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
