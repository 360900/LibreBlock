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

import java.util.concurrent.CyclicBarrier
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.test.FailingDisk
import org.libreblock.test.LogCapture
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.util.logging.Log
import org.testng.SkipException
import java.util.concurrent.TimeUnit
import org.libreblock.config.KeptFiles
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.config.profile.storage.ProfileIOManager
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.singleplayer.process.ManagedProcess
import org.libreblock.singleplayer.process.ProcessTestChild
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.singleplayer.server.ServerFiles
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterMethod
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.time.LocalDateTime
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipFile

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
        assertEquals(listOf("Default.json"), FailingDisk.names(profileFile().parent) - "selected")

        val node = Jackson.MAPPER.readTree(Files.readString(profileFile()))
        assertEquals(1, node["version"].asInt())
        assertEquals(1, node["worlds"].size())

        val reloaded = store(TestWorldProfileManager())
        val loaded = requireNotNull(reloaded.get(world.id))
        assertEquals("Test World", loaded.name)
        assertEquals("42", loaded.seed)
        assertEquals(12, loaded.viewDistance)

        val directory = reloaded.directory(loaded)
        reloaded.access(loaded).use { it.rename("Renamed") }
        assertEquals("Renamed", loaded.name)
        assertEquals(directory, reloaded.directory(loaded))
        assertEquals("Renamed", store(TestWorldProfileManager()).get(world.id)?.name)

        reloaded.delete(loaded)
        assertNull(reloaded.get(world.id))
        assertFalse(Files.exists(directory))
        assertTrue(store(TestWorldProfileManager()).worlds.isEmpty())
    }

    /** Reads what another client with the same folders saved, as its file watcher makes it do. */
    private fun reload(manager: TestWorldProfileManager) {
        ProfileIOManager.reload(manager.selected.storage as FileStorage)
        ProfileIOManager::class.java.getDeclaredMethod("reload").apply { isAccessible = true }.invoke(ProfileIOManager)
    }

    fun `a running world is saved and deleted after another client changed the list`() {
        val manager = TestWorldProfileManager()
        val store = store(manager)
        val world = store.create(SingleplayerWorld(name = "Running", creation = CreationSettings(gameRules = mapOf("minecraft:keep_inventory" to true))))
        store(TestWorldProfileManager()).create(SingleplayerWorld(name = "Other"))
        reload(manager)

        world.creation = null
        world.allowCommands = true
        store.markPlayed(world)
        world.lastExit = ExitRecord(0, true)
        store.save(world)
        val entry = store(TestWorldProfileManager()).get(world.id)!!
        assertNull(entry.creation)
        assertTrue(entry.allowCommands)
        assertNotNull(entry.lastPlayed)
        assertEquals(0, entry.lastExit?.code)

        reload(manager)
        world.name = "Changed"
        assertTrue(store.delete(world))
        assertEquals(store.worlds.map { it.name }, listOf("Other"))
        assertEquals(store(TestWorldProfileManager()).worlds.map { it.name }, listOf("Other"))
    }

    fun `a stale delete leaves the world that has the folder now`() {
        val manager = TestWorldProfileManager()
        val store = store(manager)
        val old = store.create(SingleplayerWorld(name = "Same"))
        val other = store(TestWorldProfileManager())
        assertTrue(other.delete(other.get(old.id)!!))
        val fresh = other.create(SingleplayerWorld(name = "Same"))
        val level = Files.writeString(Files.createDirectories(other.saveFolder(fresh)).resolve(WorldFiles.LEVEL), "new world")
        reload(manager)

        assertEquals(store.directory(old), other.directory(fresh))
        assertFalse(store.delete(old))
        assertEquals(Files.readString(level), "new world")
        assertTrue(store.delete(fresh))
    }

    fun `a world without its folder leaves the list but keeps its entry`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Gone", seed = "42"))
        store.create(SingleplayerWorld(name = "Here"))
        val moved = data.resolve("elsewhere")
        Files.move(store.directory(world), moved)
        assertEquals(listOf("Here"), store.summaries().map { it.displayName })

        val reloaded = store(TestWorldProfileManager())
        assertEquals("42", reloaded.get(world.id)?.seed)
        Files.move(moved, reloaded.directory(world))
        assertEquals(setOf("Gone", "Here"), reloaded.summaries().map { it.displayName }.toSet())
    }

    fun `worlds survive a damaged profile`() {
        val first = store()
        val world = first.create(SingleplayerWorld(name = "Castle", directory = "Folder"))
        writeLevel(Files.createDirectories(first.saveFolder(world)), "Castle")
        Files.createDirectories(first.saves.resolve("Not a world"))
        Files.writeString(profileFile(), "{")

        val store = store(TestWorldProfileManager())
        store.adopt()
        store.adopt()
        val summary = store.summaries().single()
        assertEquals("Folder", summary.folder)
        assertEquals("Castle", summary.displayName)
        assertTrue(summary.editable)
        assertEquals(listOf("Castle"), store(TestWorldProfileManager()).worlds.map { it.name })
    }

    fun `a copied save is adopted in place and backed up without server files`() {
        val store = store()
        val save = Files.createDirectories(store.saves.resolve("Copied"))
        writeLevel(save, "Copy", commands = true)
        val level = Files.readAllBytes(save.resolve(WorldFiles.LEVEL))
        val region = Files.writeString(Files.createDirectories(save.resolve("region")).resolve("r.0.0.mca"), "region contents")
        val properties = Files.writeString(save.resolve("server.properties"), "original properties")
        val extra = Files.writeString(Files.createDirectories(save.resolve("world")).resolve("notes.txt"), "original notes")

        store.adopt()
        val summary = store.summaries().single { it.folder == "Copied" }
        val world = checkNotNull(summary.world)
        assertEquals(summary.displayName, "Copy")
        assertTrue(summary.allowCommands)
        assertEquals(summary.save, save)
        assertEquals(Files.list(save).use { it.count() }, 4L)

        val reloaded = store(TestWorldProfileManager())
        assertEquals(reloaded.saveFolder(checkNotNull(reloaded.get(world.id))), save)
        reloaded.access(world).use {
            assertTrue(reloaded.summary(world)!!.locked)
            Files.writeString(reloaded.serverDirectory(world).resolve("server.properties"), "hosted properties")
            it.backup()
        }
        assertEquals(Files.readAllBytes(save.resolve(WorldFiles.LEVEL)), level)
        assertEquals(Files.readString(region), "region contents")
        assertEquals(Files.readString(properties), "original properties")
        assertEquals(Files.readString(extra), "original notes")
        val backup = Files.list(store.backups).use { it.findFirst().orElseThrow() }
        java.util.zip.ZipFile(backup.toFile()).use { zip ->
            assertEquals(zip.entries().toList().map { it.name }.toSet(), setOf("Copied/level.dat", "Copied/region/r.0.0.mca", "Copied/server.properties", "Copied/world/notes.txt"))
        }
        assertTrue(reloaded.delete(world))
        assertFalse(Files.exists(save))
    }

    fun `a copied save replaces a stale entry in either layout`() {
        val store = store()
        for (wasDirect in listOf(true, false)) {
            val world = store.create(SingleplayerWorld(name = "Gone $wasDirect", allowCommands = wasDirect, directSave = wasDirect))
            val folder = store.directory(world)
            Files.move(folder, data.resolve("removed-$wasDirect"))
            val copied = if (wasDirect) folder.resolve("world") else folder
            writeLevel(Files.createDirectories(copied), "Replacement $wasDirect", commands = !wasDirect)

            store.adopt()
            val replacement = store(TestWorldProfileManager()).get(world.id)!!
            assertEquals(replacement.directSave, !wasDirect)
            assertEquals(replacement.name, "Replacement $wasDirect")
            assertEquals(replacement.allowCommands, !wasDirect)
            assertEquals(store.saveFolder(replacement), copied)
            assertFalse(store.summary(replacement)!!.fresh)
            assertFalse(store.delete(world))
        }
    }

    fun `unpacking a LibreBlock backup in the old folder opens the unpacked save`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Castle"))
        val nested = Files.createDirectories(store.saveFolder(world))
        writeLevel(nested, "Restored Castle", commands = true)
        store.access(world).use { it.backup() }
        Files.move(store.directory(world), data.resolve("removed"))
        val backup = Files.list(store.backups).use { it.toList().single() }
        ZipFile(backup.toFile()).use { zip ->
            for (entry in zip.entries()) {
                val path = store.saves.resolve(entry.name)
                Files.createDirectories(path.parent)
                zip.getInputStream(entry).use { Files.copy(it, path) }
            }
        }

        store.adopt()
        val result = store.summaries().single()
        assertEquals(result.world?.id, world.id)
        assertEquals(result.save, store.directory(world))
        assertEquals(result.displayName, "Restored Castle")
        assertTrue(result.allowCommands)
        assertFalse(result.fresh)
        assertFalse(Files.exists(nested))
    }

    fun `both layouts are independent in the list, edit, backup and delete`() {
        val store = store()
        for (deleteDirect in listOf(true, false)) {
            val directory = Files.createDirectories(store.saves.resolve("Castle $deleteDirect"))
            val nested = Files.createDirectories(directory.resolve("world"))
            writeLevel(directory, "Direct", commands = true)
            writeLevel(nested, "Nested")
            val before = listOf(directory, nested).associateWith { Files.readAllBytes(it.resolve(WorldFiles.LEVEL)) }

            store.adopt()
            val rows = store.summaries().filter { it.directory == directory }
            val (direct, inside) = rows.sortedBy { it.save.nameCount }
            assertEquals(rows.size, 2)
            assertEquals(direct.displayName, "Direct")
            assertEquals(inside.displayName, "Nested")
            assertEquals(rows.map { store.label(it.world!!) }, rows.map { it.folder })
            assertEquals(inside.folder, "Castle $deleteDirect/world")
            assertTrue(direct.allowCommands)
            assertFalse(inside.allowCommands)
            assertEquals(rows.map { it.world!!.id }.toSet().size, 2)
            val chosen = (if (deleteDirect) direct else inside).world!!
            val other = (if (deleteDirect) inside else direct).world!!
            val own = store.saveFolder(chosen)
            val untouched = store.saveFolder(other)
            store.access(chosen).use { access ->
                assertTrue(store.summary(chosen)!!.locked)
                assertFalse(store.summary(other)!!.locked)
                assertEquals(access.rename("Edited"), WorldFiles.NameResult.WRITTEN)
                access.backup()
            }
            assertEquals(store.summary(chosen)!!.displayName, "Edited")
            assertEquals(Files.readAllBytes(untouched.resolve(WorldFiles.LEVEL)), before.getValue(untouched))
            val archive = Files.list(store.backups).use { files -> files.toList().single { chosen.directoryName in it.fileName.toString() } }
            ZipFile(archive.toFile()).use { zip ->
                assertEquals(zip.entries().toList().map { it.name }.toSet(), setOf("${chosen.directoryName}/level.dat", "${chosen.directoryName}/level.dat_old"))
            }
            assertTrue(store.delete(chosen))
            assertFalse(WorldFiles.candidate(own))
            assertEquals(Files.readAllBytes(untouched.resolve(WorldFiles.LEVEL)), before.getValue(untouched))
            store.adopt()
            assertEquals(store.summaries().single { it.directory == directory }.world?.id, other.id)
        }
    }

    fun `link checking and verified backup skip excluded directories even when unreadable`() {
        val store = store()
        val save = Files.createDirectories(store.saves.resolve("Copied"))
        val nested = Files.createDirectory(save.resolve("world"))
        writeLevel(save, "Direct")
        writeLevel(nested, "Nested")
        store.adopt()
        val direct = store.worlds.single { it.directSave }

        store.access(direct).use {
            val excluded = setOf(nested, store.serverDirectory(direct))
            assertEquals(store.exclusions(direct), excluded)
            try {
                for (folder in excluded) folder.toFile().setReadable(false, false)
                if (excluded.any { Files.isReadable(it) }) throw SkipException("Folder permissions are not enforced")
                assertNull(store.rejectedLink(direct))
                WorldFiles.backup(save, "Copied", store.backups, LocalDateTime.now(), complete = true, exclude = store.exclusions(direct))
                val archive = Files.list(store.backups).use { it.toList().single() }
                ZipFile(archive.toFile()).use { zip ->
                    assertEquals(zip.entries().toList().map { it.name }, listOf("Copied/level.dat"))
                }
            } finally {
                for (folder in excluded) folder.toFile().setReadable(true, false)
            }
        }
    }

    fun `a foreign server folder is untouched and the managed alternative is reused`() {
        val store = store()
        val save = Files.createDirectories(store.saves.resolve("Copied"))
        writeLevel(save, "Copy")
        val foreign = Files.createDirectory(save.resolve(".libreblock-server"))
        val notes = Files.writeString(foreign.resolve("notes"), "not LibreBlock's")
        Files.writeString(foreign.resolve(".managed"), "another program")
        store.adopt()
        val world = store.worlds.single()

        val chosen = store.lock(world).use { it.path.parent }
        assertEquals(chosen, save.resolve(".libreblock-server-1"))
        assertEquals(Files.readString(notes), "not LibreBlock's")
        Files.move(foreign, data.resolve("moved"))
        val reopened = store(TestWorldProfileManager())
        reopened.lock(world).use { assertEquals(it.path.parent, chosen) }
    }

    fun `level data nested too deeply never hides the other worlds`() {
        val store = store()
        writeLevel(Files.createDirectories(store.saves.resolve("Good").resolve("world")), "Good")
        val deep = ByteArray(300_003).also { it[0] = 10 }
        for (index in 3 until deep.size step 3) deep[index] = 10 // compounds without a name
        val save = Files.createDirectories(store.saves.resolve("Deep").resolve("world"))
        java.util.zip.GZIPOutputStream(Files.newOutputStream(save.resolve("level.dat"))).use { it.write(deep) }

        store.adopt()
        assertEquals(store.summaries().map { it.folder }.toSet(), setOf("Good", "Deep"))
    }

    fun `an entry whose folder is not one of the worlds is left out`() {
        val first = store()
        val world = first.create(SingleplayerWorld(name = "Castle", directory = "Castle"))
        writeLevel(Files.createDirectories(first.saveFolder(world)), "Castle")
        val healthy = Files.readString(profileFile())
        for (name in listOf("", ".", "..", "../worlds", "Castle/world", "/", "a\\u0000")) {
            val damaged = healthy.replaceFirst(Regex("\"directory\"\\s*:\\s*\"Castle\""), Regex.escapeReplacement("\"directory\" : \"$name\""))
            assertTrue(damaged != healthy)
            Files.writeString(profileFile(), damaged)
            val store = store(TestWorldProfileManager())
            assertTrue(store.worlds.isEmpty(), "\"$name\" is taken")
            assertTrue(Files.list(profileFile().parent).use { it.toList() }.any { ".corrupt" in "$it" && Files.readString(it) == damaged }, name)
            store.adopt()
            assertEquals(store.summaries().map { it.folder }, listOf("Castle"))
        }
    }

    fun `only the name of one folder can belong to a world`() {
        for (windows in listOf(false, true)) {
            for (name in listOf("", ".", "..", "/", "a/b", "/tmp", "../a", "a\u0000")) assertFalse(SingleplayerWorld.isFolderName(name, windows), name)
            for (name in listOf("Castle", "K\u00F6ln", "\u4E16\u754C", " a", "..a", "a.")) assertTrue(SingleplayerWorld.isFolderName(name, windows), name)
        }
        for (name in listOf("D:foo", "D:", "a\\b", "..\\a", "\\", "a:stream", "...", ".. ")) {
            assertFalse(SingleplayerWorld.isFolderName(name, windows = true), name)
            assertTrue(SingleplayerWorld.isFolderName(name, windows = false), name)
        }
    }

    fun `a world is only looked for and deleted directly in the worlds folder`() {
        val store = store()
        assertEquals(store.folder("Castle"), store.saves.resolve("Castle"))
        for (name in listOf("..", ".", "", "a/b", "/")) assertNull(store.folder(name), name)
        val world = store.create(SingleplayerWorld(name = "Castle"))
        val outside = Files.createDirectories(data.resolve("mine"))
        world.directory = "../mine"
        assertFalse(store.delete(world))
        assertTrue(Files.isDirectory(outside))
        assertEquals(store.worlds, listOf(world))
    }

    fun `a name the encoding does not have keeps its entry`() {
        val store = store()
        store.create(SingleplayerWorld(name = "Plain"))
        val world = SingleplayerWorld(name = "Half", directory = "K\uD800ln") // half a character: no encoding has it
        profile(store) += world
        val warnings = LogCapture.warnings("Skipping worlds") { assertEquals(store.summaries().map { it.folder }, listOf("Plain")) }
        assertEquals(warnings.size, 1)
        assertFalse(store.delete(world))
        assertTrue(world in store.worlds)
    }

    private fun profile(store: WorldStore) = (WorldStore::class.java.getDeclaredMethod("getProfile").apply { isAccessible = true }.invoke(store) as SingleplayerProfile).worlds

    /** As from cron or a bare session, where the encoding of file names is ASCII. */
    fun `a start without a UTF-8 locale keeps the worlds it can not name`() {
        if (PlatformInfo.OS != OSTypes.LINUX) throw SkipException("Only here the locale decides")
        val first = store()
        for (name in listOf("K\u00F6ln", "Plain")) {
            val world = first.create(SingleplayerWorld(name = name, seed = "42", directory = name, lastExit = ExitRecord(code = 3)))
            writeLevel(Files.createDirectories(first.saveFolder(world)), name)
        }
        val output = data.resolve("child.log").toFile()
        val process = ProcessBuilder(FabricServer.java().toString(), "-Xmx512M", "-cp", System.getProperty("java.class.path"), WorldLocaleChild::class.java.name, config.toString(), data.toString()).apply {
            environment().keys.removeAll { it == "LANG" || it.startsWith("LC_") }
            environment()["LC_ALL"] = "C"
        }.redirectErrorStream(true).redirectOutput(output).start()
        try {
            assertTrue(process.waitFor(120, TimeUnit.SECONDS), output.readText())
        } finally {
            process.destroyForcibly()
        }
        val log = output.readText()
        assertEquals(process.exitValue(), 0, log)
        assertTrue("listed: [Plain], created: [Plain, K_ln]" in log, log)

        val store = store(TestWorldProfileManager())
        val world = store.worlds.single { it.directory == "K\u00F6ln" }
        assertEquals(world.seed, "42")
        assertEquals(world.lastExit?.code, 3)
        assertEquals(store.worlds.size, 3)
        assertEquals(FailingDisk.names(profileFile().parent).filter { ".corrupt" in it }, emptyList<String>())
    }

    fun `a folder that gets a new entry keeps whether commands are allowed`() {
        val store = store()
        for (folder in listOf("Operator", "Guest", "Copied", "Plain")) {
            writeLevel(Files.createDirectories(store.saves.resolve(folder).resolve("world")), folder, commands = folder == "Copied" || folder == "Guest")
        }
        ServerFiles.operators(store.saves.resolve("Operator"), "Player", true)
        ServerFiles.operators(store.saves.resolve("Guest"), "Player", false)
        store.adopt()
        assertEquals(store.worlds.filter { it.allowCommands }.map { it.name }.toSet(), setOf("Operator", "Copied"))
    }

    fun `scans of two screens at once add each folder once`() {
        val saves = store().saves
        repeat(40) { writeLevel(Files.createDirectories(saves.resolve("World $it/world")), "World $it") }
        repeat(10) {
            val manager = TestWorldProfileManager().also { it.load() }
            manager.selected.worlds.clear()
            val start = CyclicBarrier(4)
            val scans = List(4) { Thread { val store = WorldStore(data, manager); start.await(); store.adopt() }.apply { start() } }
            scans.forEach(Thread::join)
            assertEquals(manager.selected.worlds.map { it.directoryName }.sorted(), List(40) { "World $it" }.sorted())
        }
    }

    fun `a folder listed twice keeps its first entry`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Castle", directory = "Folder"))
        writeLevel(Files.createDirectories(store.saveFolder(world)), "Castle")
        val file = profileFile()
        val node = Jackson.MAPPER.readTree(Files.readString(file)) as ObjectNode
        val worlds = node["worlds"] as ArrayNode
        worlds.add((worlds[0] as ObjectNode).deepCopy().put("id", "00000000-0000-0000-0000-000000000001"))
        Files.writeString(file, node.toString())

        val again = store(TestWorldProfileManager())
        assertEquals(again.worlds.size, 2)
        again.adopt()
        assertEquals(again.worlds.map { it.id }, listOf(world.id))
        assertTrue(Files.isDirectory(again.saveFolder(world)))
        assertEquals(store(TestWorldProfileManager()).worlds.map { it.id }, listOf(world.id))
    }

    fun `a created world replaces the entry a scan gave its folder`() {
        val store = store()
        val world = SingleplayerWorld(name = "Castle", directory = "Folder", seed = "42")
        writeLevel(Files.createDirectories(store.saveFolder(world)), "Castle")
        store.adopt()
        store.create(world)
        assertEquals(store.worlds.map { it.id }, listOf(world.id))
    }

    fun `level names keep characters above U+0020`() {
        assertEquals(" Castle ", store().create(SingleplayerWorld(name = "  Castle \t", directory = "Castle")).name)
    }

    private fun writeLevel(save: Path, name: String, commands: Boolean = false) {
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to mapOf("version" to 19133, "DataVersion" to 5136, "LevelName" to name, "allowCommands" to (if (commands) 1 else 0).toByte())), false, true)
        GZIPOutputStream(Files.newOutputStream(save.resolve(WorldFiles.LEVEL))).use { it.write(buffer.toArray()) }
    }

    fun `access is refused while another holder has the save lock`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Held"))
        val save = Files.createDirectories(store.saveFolder(world))
        val sessionLock = Files.writeString(save.resolve(WorldFiles.SESSION_LOCK), "\u2603")
        FileChannel.open(sessionLock, WRITE).use { channel ->
            channel.lock().use {
                assertThrows(WorldLockedException::class.java) { store.access(world) }
                assertFalse(WorldLock.held(store.directory(world).resolve(WorldLock.FILE)))
            }
        }
        store.access(world).use { assertTrue(WorldLock.held(sessionLock)) }
        assertFalse(WorldLock.held(sessionLock))
    }

    fun `a world whose locks are held by this process is listed as locked`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Held"))
        val save = Files.createDirectories(store.saveFolder(world))
        writeLevel(save, "Held")
        store.access(world).use {
            val summary = store.summaries().single()
            assertTrue(summary.locked)
            assertEquals(WorldSummary.State.LOCKED, summary.state)
            assertFalse(summary.primaryAction)
            assertFalse(summary.editable)
        }
        val summary = store.summaries().single()
        assertFalse(summary.locked)
        assertEquals(WorldSummary.State.NORMAL, summary.state)
    }

    fun `a rename keeps a profile persistence failure after writing the save and releases the locks`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Old"))
        val save = Files.createDirectories(store.saveFolder(world))
        writeLevel(save, "Old")
        FailingDisk(config).use {
            it.left = 3
            store.access(world).use { access -> assertThrows(IOException::class.java) { access.rename("New") } }
        }
        assertEquals(WorldFiles.parse(WorldFiles.read(save.resolve(WorldFiles.LEVEL)), WorldSummary(world, world.directoryName, store.directory(world), save)).levelName, "New")
        assertEquals(world.name, "New")
        assertFalse(WorldLock.held(store.directory(world).resolve(WorldLock.FILE)))
        assertFalse(WorldLock.held(save.resolve(WorldFiles.SESSION_LOCK)))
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

    private fun hashes(files: List<Path>) = files.filter { Files.isRegularFile(it, NOFOLLOW_LINKS) }.associateWith {
        MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(it)).toHexString()
    }

    fun `delete store shares one retry budget across save content and the final client marker`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Shared budget"))
        val directory = store.directory(world)
        val marker = directory.resolve(WorldLock.FILE)
        val save = Files.createDirectories(store.saveFolder(world))
        val level = Files.writeString(save.resolve(WorldFiles.LEVEL), "save data")
        var contentFailures = 0
        var markerFailures = 0
        val waits = ArrayList<Long>()
        val deleted = store.delete(world, remove = { path ->
            if (path == level && contentFailures < 3) {
                contentFailures++
                throw IOException("busy")
            }
            if (path == marker && markerFailures < 1) {
                markerFailures++
                throw IOException("busy")
            }
            Files.deleteIfExists(path)
        }) { waits.add(it) }
        // ui/world-list 31: four failures total, four 500 ms waits, then success.
        assertTrue(deleted)
        assertEquals(3, contentFailures)
        assertEquals(1, markerFailures)
        assertEquals(listOf(500L, 500L, 500L, 500L), waits)
        assertFalse(Files.exists(directory, NOFOLLOW_LINKS))
        assertNull(store.get(world.id))
        assertTrue(TestWorldProfileManager().let { store(it).worlds.isEmpty() })
    }

    fun `delete store treats the fifth shared retry failure as terminal`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Shared failure"))
        val directory = store.directory(world)
        val marker = directory.resolve(WorldLock.FILE)
        val save = Files.createDirectories(store.saveFolder(world))
        val level = Files.writeString(save.resolve(WorldFiles.LEVEL), "save data")
        var contentFailures = 0
        var markerFailures = 0
        val waits = ArrayList<Long>()
        val deleted = store.delete(world, remove = { path ->
            if (path == level && contentFailures < 4) {
                contentFailures++
                throw IOException("busy")
            }
            if (path == marker && markerFailures < 1) {
                markerFailures++
                throw IOException("busy")
            }
            Files.deleteIfExists(path)
        }) { waits.add(it) }
        // ui/world-list 31: the fifth failure is terminal, leaving the marker and directory intact with exactly four waits.
        assertFalse(deleted)
        assertEquals(4, contentFailures)
        assertEquals(1, markerFailures)
        assertEquals(listOf(500L, 500L, 500L, 500L), waits)
        assertTrue(Files.exists(marker, NOFOLLOW_LINKS))
        assertTrue(Files.isDirectory(directory, NOFOLLOW_LINKS))
        assertEquals(store.get(world.id), world)
        assertEquals(store(TestWorldProfileManager()).worlds.single().id, world.id)
    }

    fun `delete retry preserves a save created while deleting an unrelated entry`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Fresh"))
        assertFalse(Files.exists(store.saveFolder(world)))
        checkEnclosingRetry(store, world)
    }

    fun `delete retry preserves a save created after the old save was removed`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Replaced"))
        val save = Files.createDirectories(store.saveFolder(world))
        Files.writeString(save.resolve(WorldFiles.LEVEL), "old save")
        checkEnclosingRetry(store, world)
    }

    private fun checkEnclosingRetry(store: WorldStore, world: SingleplayerWorld) {
        val busy = Files.createDirectory(store.directory(world).resolve("logs"))
        Files.writeString(busy.resolve("server.log"), "busy")
        checkSaveDuringRetry(store, world, busy)
    }

    fun `delete retry preserves a save locked after releasing the session lock`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Relocked"))
        val save = Files.createDirectories(store.saveFolder(world))
        Files.writeString(save.resolve(WorldFiles.SESSION_LOCK), "\u2603")
        checkSaveDuringRetry(store, world, save)
    }

    fun `delete retry refuses a replacement session lock while still holding the old file`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Replaced lock"))
        val busy = Files.createDirectories(store.saveFolder(world).resolve("region"))
        Files.writeString(busy.resolve("old"), "busy")
        checkSaveDuringRetry(store, world, busy, replaceLock = true)
    }

    /** ui/world-list 31: fail one unlink, then let another process take session.lock before the next pass. */
    private fun checkSaveDuringRetry(store: WorldStore, world: SingleplayerWorld, busy: Path, replaceLock: Boolean = false) {
        val save = store.saveFolder(world)
        val session = save.resolve(WorldFiles.SESSION_LOCK)
        val client = store.directory(world).resolve(WorldLock.FILE)
        val files = listOf(profileFile(), session, save.resolve(WorldFiles.LEVEL), save.resolve("region/data"))
        val command = listOf(FabricServer.java().toString(), "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, "save", save.toString())
        ManagedProcess("holder", command, data, data.resolve("holder.log")).use { holder ->
            var before = emptyMap<Path, String>()
            var failed = false
            var waits = 0
            val deleted = store.delete(world, remove = { path ->
                if (path == busy && !failed) {
                    failed = true
                    throw IOException("busy")
                }
                Files.deleteIfExists(path)
            }) { delay ->
                waits++
                assertEquals(delay, 500L)
                assertTrue(WorldLock.held(client))
                assertEquals(WorldLock.held(session), replaceLock)
                if (replaceLock) {
                    Files.move(session, data.resolve("old.lock"))
                } else {
                    assertEquals(Files.exists(save, NOFOLLOW_LINKS), busy == save)
                }
                holder.start()
                assertNotNull(holder.awaitLine { it.endsWith(" locked") })
                if (!replaceLock) assertEquals(WorldFiles.probe(session), true)
                assertEquals(Files.readString(session), "\u2603")
                before = hashes(files)
                assertEquals(before.size, files.size)
            }
            assertEquals(1, waits)
            assertTrue(failed)
            assertEquals(hashes(files), before, "delete=$deleted, profile=${store.get(world.id) != null}")
            assertFalse(deleted)
            assertEquals(WorldFiles.probe(session), true)
            assertFalse(WorldLock.held(client))
            assertEquals(store.get(world.id), world)
            assertEquals(store(TestWorldProfileManager()).worlds.single().id, world.id)
            holder.stop("stop")
        }
    }

    private fun ownerCommand(marker: Path, data: Path, markerContent: String, dataContent: String) = listOf(
        FabricServer.java().toString(), "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name,
        "own", marker.toString(), data.toString(), markerContent, dataContent,
    )

    fun `delete keeps a session lock marker held by another process at its first removal`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Session owner"))
        val save = Files.createDirectories(store.saveFolder(world))
        val level = Files.writeString(save.resolve(WorldFiles.LEVEL), "old save")
        val session = save.resolve(WorldFiles.SESSION_LOCK)
        Files.writeString(session, "\u2603")
        val channel = FileChannel.open(session, WRITE)
        val lock = channel.tryLock()!!
        val command = ownerCommand(session, level, "snowman", "child save")
        var holder: ManagedProcess? = null
        val waits = ArrayList<Long>()
        try {
            assertFalse(WorldFiles.delete(save, WorldFiles.SESSION_LOCK, release = {
                lock.release()
                channel.close()
                holder = ManagedProcess("owner", command, data, data.resolve("owner.log")).start()
                assertNotNull(holder.awaitLine { it.endsWith(" owned") })
            }, sleep = { waits.add(it) }, remove = { Files.deleteIfExists(it) }))
            assertTrue(waits.isEmpty())
            assertTrue(Files.exists(session, NOFOLLOW_LINKS))
            assertEquals(Files.readString(session), "\u2603")
            assertEquals(true, WorldFiles.probe(session))
            assertEquals("child save", Files.readString(level))
            assertFalse(WorldLock.held(session))
            assertEquals(store.get(world.id), world)
            assertEquals(store(TestWorldProfileManager()).worlds.single().id, world.id)
        } finally {
            holder?.stop("stop")
            channel.close()
        }
    }

    fun `delete keeps a client lock marker held by another process at its first removal`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Client owner"))
        val directory = store.directory(world)
        val properties = Files.writeString(directory.resolve("server.properties"), "old settings")
        val marker = directory.resolve(WorldLock.FILE)
        val lock = WorldLock.acquire(directory)
        val owner = "pid=4242\nstarted=1\n"
        val command = ownerCommand(marker, properties, owner, "fresh settings")
        var holder: ManagedProcess? = null
        val waits = ArrayList<Long>()
        try {
            assertFalse(WorldFiles.delete(directory, WorldLock.FILE, release = {
                lock.close()
                holder = ManagedProcess("owner", command, data, data.resolve("owner.log")).start()
                assertNotNull(holder.awaitLine { it.endsWith(" owned") })
            }, sleep = { waits.add(it) }, remove = { Files.deleteIfExists(it) }))
            assertTrue(waits.isEmpty())
            assertTrue(Files.exists(marker, NOFOLLOW_LINKS))
            assertEquals(owner, Files.readString(marker))
            assertEquals(true, WorldFiles.probe(marker))
            assertEquals("fresh settings", Files.readString(properties))
            assertFalse(WorldLock.held(marker))
            assertEquals(store.get(world.id), world)
            assertEquals(store(TestWorldProfileManager()).worlds.single().id, world.id)
        } finally {
            holder?.stop("stop")
        }
    }

    fun `delete store keeps a session lock marker another process holds after release`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Session store owner"))
        val save = Files.createDirectories(store.saveFolder(world))
        val session = save.resolve(WorldFiles.SESSION_LOCK)
        val level = Files.writeString(save.resolve(WorldFiles.LEVEL), "old save")
        val command = listOf(FabricServer.java().toString(), "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, "save", save.toString())
        var holder: ManagedProcess? = null
        var markerKey: Any? = null
        var failed = false
        val waits = ArrayList<Long>()
        try {
            val deleted = store.delete(world, remove = { path ->
                if (path == session && !failed) {
                    failed = true
                    throw IOException("busy")
                }
                Files.deleteIfExists(path)
            }) { delay ->
                waits.add(delay)
                assertEquals(delay, 500L)
                assertTrue(Files.exists(session, NOFOLLOW_LINKS))
                holder = ManagedProcess("owner", command, data, data.resolve("owner.log")).start()
                assertNotNull(holder.awaitLine { it.endsWith(" locked") })
                markerKey = Files.readAttributes(session, BasicFileAttributes::class.java, NOFOLLOW_LINKS).fileKey()
            }
            assertEquals(listOf(500L), waits)
            assertTrue(failed)
            assertFalse(deleted)
            assertEquals(Files.readAttributes(session, BasicFileAttributes::class.java, NOFOLLOW_LINKS).fileKey(), markerKey)
            assertEquals(Files.readString(session), "\u2603")
            assertEquals(true, WorldFiles.probe(session))
            assertEquals("new save", Files.readString(level))
            assertFalse(WorldLock.held(store.directory(world).resolve(WorldLock.FILE)))
            assertEquals(store.get(world.id), world)
            assertEquals(store(TestWorldProfileManager()).worlds.single().id, world.id)
        } finally {
            holder?.stop("stop")
        }
    }

    fun `delete store keeps a client lock marker another process holds after release`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Client store owner"))
        val directory = store.directory(world)
        val marker = directory.resolve(WorldLock.FILE)
        val properties = Files.writeString(directory.resolve("server.properties"), "old settings")
        val owner = "pid=4242\nstarted=1\n"
        val command = ownerCommand(marker, properties, owner, "fresh settings")
        var holder: ManagedProcess? = null
        var markerKey: Any? = null
        var failed = false
        val waits = ArrayList<Long>()
        try {
            val deleted = store.delete(world, remove = { path ->
                if (path == marker && !failed) {
                    failed = true
                    throw IOException("busy")
                }
                Files.deleteIfExists(path)
            }) { delay ->
                waits.add(delay)
                assertEquals(delay, 500L)
                assertTrue(Files.exists(marker, NOFOLLOW_LINKS))
                holder = ManagedProcess("owner", command, data, data.resolve("owner.log")).start()
                assertNotNull(holder.awaitLine { it.endsWith(" owned") })
                markerKey = Files.readAttributes(marker, BasicFileAttributes::class.java, NOFOLLOW_LINKS).fileKey()
            }
            assertEquals(listOf(500L), waits)
            assertTrue(failed)
            assertFalse(deleted)
            assertEquals(Files.readAttributes(marker, BasicFileAttributes::class.java, NOFOLLOW_LINKS).fileKey(), markerKey)
            assertEquals(Files.readString(marker), owner)
            assertEquals(true, WorldFiles.probe(marker))
            assertEquals("fresh settings", Files.readString(properties))
            assertFalse(WorldLock.held(marker))
            assertEquals(store.get(world.id), world)
            assertEquals(store(TestWorldProfileManager()).worlds.single().id, world.id)
        } finally {
            holder?.stop("stop")
        }
    }

    fun `delete keeps a recreated session lock and fresh save after release`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Session recreated"))
        val save = Files.createDirectories(store.saveFolder(world))
        val session = save.resolve(WorldFiles.SESSION_LOCK)
        val level = Files.writeString(save.resolve(WorldFiles.LEVEL), "old save")
        val region = save.resolve("region/data")
        val files = listOf(profileFile(), session, level, region)
        val command = listOf(FabricServer.java().toString(), "-cp", System.getProperty("java.class.path"), ProcessTestChild::class.java.name, "save", save.toString())
        var holder: ManagedProcess? = null
        var markerKey: Any? = null
        var before = emptyMap<Path, String>()
        var failed = false
        val deleted = store.delete(world, remove = { path ->
            if (path == save && !failed) {
                failed = true
                throw IOException("busy")
            }
            Files.deleteIfExists(path)
        }) { delay ->
            assertEquals(delay, 500L)
            assertFalse(Files.exists(session, NOFOLLOW_LINKS))
            holder = ManagedProcess("owner", command, data, data.resolve("owner.log")).start()
            assertNotNull(holder.awaitLine { it.endsWith(" locked") })
            markerKey = Files.readAttributes(session, BasicFileAttributes::class.java, NOFOLLOW_LINKS).fileKey()
            holder.stop("stop")
            assertTrue(Files.exists(session, NOFOLLOW_LINKS))
            before = hashes(files)
            assertEquals(before.size, files.size)
        }
        holder?.stop("stop")
        assertTrue(failed)
        assertFalse(deleted)
        assertTrue(Files.exists(save, NOFOLLOW_LINKS))
        assertEquals(Files.readAttributes(session, BasicFileAttributes::class.java, NOFOLLOW_LINKS).fileKey(), markerKey)
        assertEquals(Files.readString(session), "\u2603")
        assertEquals("new save", Files.readString(level))
        assertEquals("new region", Files.readString(region))
        assertEquals(hashes(files), before)
        assertFalse(WorldLock.held(store.directory(world).resolve(WorldLock.FILE)))
        assertEquals(store.get(world.id), world)
        assertEquals(store(TestWorldProfileManager()).worlds.single().id, world.id)
    }

    fun `delete keeps a recreated client lock and fresh files after release`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Client recreated"))
        val directory = store.directory(world)
        val marker = directory.resolve(WorldLock.FILE)
        val properties = Files.writeString(directory.resolve("server.properties"), "old settings")
        val owner = "pid=4242\nstarted=1\n"
        val files = listOf(profileFile(), marker, properties)
        val command = ownerCommand(marker, properties, owner, "fresh settings")
        var holder: ManagedProcess? = null
        var markerKey: Any? = null
        var before = emptyMap<Path, String>()
        var failed = false
        val deleted = store.delete(world, remove = { path ->
            if (path == directory && !failed) {
                failed = true
                throw IOException("busy")
            }
            Files.deleteIfExists(path)
        }) { delay ->
            assertEquals(delay, 500L)
            assertFalse(Files.exists(marker, NOFOLLOW_LINKS))
            holder = ManagedProcess("owner", command, data, data.resolve("owner.log")).start()
            assertNotNull(holder.awaitLine { it.endsWith(" owned") })
            markerKey = Files.readAttributes(marker, BasicFileAttributes::class.java, NOFOLLOW_LINKS).fileKey()
            holder.stop("stop")
            assertTrue(Files.exists(marker, NOFOLLOW_LINKS))
            before = hashes(files)
            assertEquals(before.size, files.size)
        }
        holder?.stop("stop")
        assertTrue(failed)
        assertFalse(deleted)
        assertTrue(Files.exists(directory, NOFOLLOW_LINKS))
        assertEquals(Files.readAttributes(marker, BasicFileAttributes::class.java, NOFOLLOW_LINKS).fileKey(), markerKey)
        assertEquals(owner, Files.readString(marker))
        assertEquals("fresh settings", Files.readString(properties))
        assertEquals(hashes(files), before)
        assertFalse(WorldLock.held(marker))
        assertEquals(store.get(world.id), world)
        assertEquals(store(TestWorldProfileManager()).worlds.single().id, world.id)
    }

    fun `delete of a nested save keeps a listed direct save that lost its level data`() {
        val store = store()
        val directory = Files.createDirectories(store.saves.resolve("Castle"))
        val nested = Files.createDirectories(directory.resolve("world"))
        writeLevel(directory, "Direct")
        writeLevel(nested, "Nested")
        store.adopt()
        val inside = store.summaries().single { it.save == nested }.world!!
        val region = Files.writeString(Files.createDirectories(directory.resolve("region")).resolve("r.0.0.mca"), "chunks")
        for (level in listOf(WorldFiles.LEVEL, WorldFiles.LEVEL_OLD)) Files.deleteIfExists(directory.resolve(level))
        assertTrue(store.delete(inside))
        assertFalse(Files.exists(nested))
        assertEquals(Files.readString(region), "chunks")
    }

    fun `delete refuses a link that shows both layouts`() {
        val store = store()
        val target = Files.createDirectories(data.resolve("target"))
        val files = listOf(target, Files.createDirectories(target.resolve("world"))).map { writeLevel(it, "Linked"); it.resolve(WorldFiles.LEVEL) }
        val before = hashes(files)
        val link = Files.createSymbolicLink(Files.createDirectories(store.saves).resolve("Maps"), target)
        for (direct in listOf(true, false)) {
            val world = store.create(SingleplayerWorld(name = "Maps", directory = "Maps", directSave = direct))
            assertFalse(store.delete(world))
            assertTrue(Files.isSymbolicLink(link))
            assertEquals(hashes(files), before)
        }
    }

    fun `delete unlinks symbolic links without touching their targets`() {
        val store = store()
        val other = Files.createDirectory(data.resolve("other"))
        val files = listOf(WorldLock.FILE, WorldFiles.SESSION_LOCK, WorldFiles.LEVEL).map { Files.writeString(other.resolve(it), "outside $it") }
        val before = hashes(files)
        for (relative in listOf("world/region", "world", "")) {
            val world = store.create(SingleplayerWorld(name = "Linked"))
            val directory = store.directory(world)
            val link = directory.resolve(relative)
            Files.createDirectories(link.parent)
            Files.deleteIfExists(link)
            Files.createSymbolicLink(link, other)
            assertTrue(store.delete(world))
            assertFalse(Files.exists(directory, NOFOLLOW_LINKS))
            assertNull(store.get(world.id))
            assertEquals(hashes(files), before)
        }
    }

    fun `delete refuses linked lock files`() {
        val store = store()
        val world = store.create(SingleplayerWorld(name = "Linked lock"))
        val save = Files.createDirectory(store.saveFolder(world))
        val level = Files.writeString(save.resolve(WorldFiles.LEVEL), "save data")
        val target = Files.writeString(data.resolve("target"), "outside")
        val files = listOf(profileFile(), target, level)
        val before = hashes(files)
        for (lock in listOf(store.directory(world).resolve(WorldLock.FILE), save.resolve(WorldFiles.SESSION_LOCK))) {
            Files.createSymbolicLink(lock, target)
            assertFalse(store.delete(world))
            assertTrue(Files.isSymbolicLink(lock))
            assertEquals(hashes(files), before)
            Files.delete(lock)
        }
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

/** A busy disk can take many seconds for each flush, and nothing here has to survive a power cut. */
private object UnflushedDisk : KeptFiles.Disk() {
    override fun force(file: Path, channel: FileChannel) = Unit

    override fun forceFolder(folder: Path) = Unit
}

/** Lists the worlds, saves one and creates one in the locale it is started with. */
internal object WorldLocaleChild {
    @JvmStatic
    fun main(args: Array<String>) {
        var status = 1
        try {
            KeptFiles.disk = UnflushedDisk
            list(args)
            status = 0
        } catch (error: Throwable) {
            error.printStackTrace()
        }
        Log.await() // the log prints standard output on its own thread, which would keep a failed child running
        Runtime.getRuntime().halt(status)
    }

    private fun list(args: Array<String>) {
        ProfileOptions.path = Path.of(args[0])
        ProfileOptions.hotReloading = false
        val store = WorldStore(Path.of(args[1]), TestWorldProfileManager(), { SymlinkAllowList.NONE })
        store.load()
        store.adopt()
        val listed = store.summaries().map { it.folder }
        store.markPlayed(store.worlds.single { it.name == "Plain" })
        val created = store.create(SingleplayerWorld(name = "K\u00F6ln"))
        System.out.println("listed: $listed, created: ${listed + created.directoryName}")
    }
}
