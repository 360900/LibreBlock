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

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.pack.SymlinkAllowList
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import java.awt.image.BufferedImage
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.time.LocalDateTime
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.io.path.div
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Spec ui/world-list statements 2, 3, 31, 35, 36, 38, 41 step 10 and 43 to 50. */
class WorldFilesTest {
    private val root = Files.createTempDirectory("libreblock-world-files").toRealPath()
    private val directory = Files.createDirectories(root / "worlds" / "My.World")
    private val save = Files.createDirectories(directory / "world")
    private val backups = root / "backups"
    private val time = LocalDateTime.of(2026, 12, 12, 9, 5, 7)

    @AfterEach
    fun teardown() {
        save.toFile().setWritable(true)
        root.toFile().deleteRecursively()
    }

    private fun level(data: Map<String, Any> = mapOf("version" to 19133, "LevelName" to "Base"), file: Path = save / WorldFiles.LEVEL): Path {
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("Data" to data), false, true)
        GZIPOutputStream(Files.newOutputStream(file)).use { it.write(buffer.toArray()) }
        return file
    }

    private fun saved(file: String, data: Map<String, Any>) {
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("data" to data), false, true)
        GZIPOutputStream(Files.newOutputStream(save / file)).use { it.write(buffer.toArray()) }
    }

    private fun worldGen(seed: Long) = mapOf("seed" to seed, "dimensions" to mapOf("minecraft:overworld" to mapOf("type" to "minecraft:overworld", "generator" to mapOf("type" to "minecraft:noise"))))

    private fun name(file: Path = save / WorldFiles.LEVEL) = (WorldFiles.read(file)["Data"] as Map<*, *>)["LevelName"]

    private fun summary(allowList: SymlinkAllowList = SymlinkAllowList.NONE) = WorldFiles.summary(null, "My.World", directory, save, allowList)

    @Test
    fun `reads a world summary`() {
        level(mapOf("version" to 19133, "LevelName" to "Base", "LastPlayed" to 42L, "DataVersion" to 5136))
        val summary = assertNotNull(summary())
        assertEquals(WorldSummary.Kind.NORMAL, summary.kind)
        assertEquals("Base", summary.displayName)
        assertEquals(42L, summary.lastPlayed)
        assertFalse(summary.locked)
    }

    @Test
    fun `a store world shows the store's allow commands flag`() {
        level(mapOf("version" to 19133, "allowCommands" to 0.toByte()))
        assertFalse(assertNotNull(summary()).allowCommands)
        assertTrue(assertNotNull(WorldFiles.summary(SingleplayerWorld(allowCommands = true), "My.World", directory, save, SymlinkAllowList.NONE)).allowCommands)
    }

    @Test
    fun `folders without level data are not candidates`() {
        assertNull(summary())
        Files.createSymbolicLink(save / WorldFiles.LEVEL, root / "missing")
        assertNull(summary())
    }

    @Test
    fun `a dangling level dat link with an old file is a broken entry`() {
        Files.createSymbolicLink(save / WorldFiles.LEVEL, root / "missing")
        level(file = save / WorldFiles.LEVEL_OLD)
        val summary = assertNotNull(summary())
        assertEquals(WorldSummary.Kind.BROKEN, summary.kind)
        assertEquals(Files.getLastModifiedTime(save / WorldFiles.LEVEL_OLD).toMillis(), summary.lastPlayed)
    }

    @Test
    fun `unreadable level data and unknown storage versions are broken entries`() {
        Files.writeString(save / WorldFiles.LEVEL, "not gzip")
        assertEquals(WorldSummary.Kind.BROKEN, summary()?.kind)
        level(mapOf("LevelName" to "x"))
        assertEquals(WorldSummary.Kind.BROKEN, summary()?.kind)
        assertEquals("My.World", summary()?.displayName)
    }

    @Test
    fun `a level dat link the allow list rejects is a link entry`() {
        val target = level(file = root / "outside.dat")
        Files.createSymbolicLink(save / WorldFiles.LEVEL, target)
        assertEquals(WorldSummary.Kind.LINK, summary()?.kind)
        assertEquals(-1L, summary()?.lastPlayed)
        assertEquals(WorldSummary.Kind.NORMAL, summary(SymlinkAllowList.parse(listOf(root.toString())))?.kind)
    }

    @Test
    fun `a world locked by this process is dropped`() {
        level()
        WorldLock.acquire(directory).use { assertNull(summary()) }
        assertNotNull(summary())
    }

    @Test
    fun `the lock probe of a missing file is not locked`() {
        assertEquals(false, WorldFiles.probe(save / WorldFiles.SESSION_LOCK))
    }

    @Test
    fun `saving trims the name`() {
        level()
        assertEquals(WorldFiles.NameResult.WRITTEN, WorldFiles.writeName(save, "  New  "))
        assertEquals("New", name())
        assertEquals("Base", name(save / WorldFiles.LEVEL_OLD))
        assertEquals(listOf("level.dat", "level.dat_old"), Files.list(save).use { it.map { file -> file.fileName.toString() }.sorted().toList() })
    }

    @Test
    fun `blank names are written empty, a no-break space is kept`() {
        level()
        WorldFiles.writeName(save, "   ")
        assertEquals("", name())
        WorldFiles.writeName(save, " ")
        assertEquals(" ", name())
    }

    @Test
    fun `a read-only folder ignores the write`() {
        val file = level()
        val before = Files.readAllBytes(file)
        save.toFile().setWritable(false)
        assertEquals(WorldFiles.NameResult.IGNORED, WorldFiles.writeName(save, "New"))
        assertContentEquals(before, Files.readAllBytes(file))
    }

    @Test
    fun `a failing final rename moves the old file back and leaves the temporary file`() {
        level()
        var attempts = 0
        val steps = object : WorldFiles.FileSteps() {
            override fun move(from: Path, to: Path) {
                if (from.fileName.toString().matches(Regex("level\\d+\\.dat"))) {
                    attempts++
                    throw IOException("busy")
                }
                super.move(from, to)
            }
        }
        val data = WorldFiles.read(save / WorldFiles.LEVEL)
        assertFalse(WorldFiles.replace(save, data + ("x" to 1), steps))
        assertEquals(10, attempts)
        assertEquals("Base", name())
        assertFalse(Files.exists(save / WorldFiles.LEVEL_OLD))
        assertEquals(1, Files.list(save).use { it.filter { file -> file.fileName.toString().matches(Regex("level\\d+\\.dat")) }.count() })
    }

    @Test
    fun `unreadable level data is an access failure and nothing is written`() {
        Files.writeString(save / WorldFiles.LEVEL, "bad")
        assertEquals(WorldFiles.NameResult.ACCESS_FAILURE, WorldFiles.writeName(save, "New"))
        assertEquals("bad", Files.readString(save / WorldFiles.LEVEL))
        assertEquals(1L, Files.list(save).use { it.count() })
    }

    @Test
    fun `delete walks depth first and removes the root lock last`() {
        Files.createDirectories(directory / "region")
        Files.writeString(directory / "region" / "session.lock", "")
        Files.writeString(directory / WorldLock.FILE, "")
        val removed = ArrayList<String>()
        var releasedAt = -1
        assertTrue(WorldFiles.delete(directory, WorldLock.FILE, { releasedAt = removed.size }, remove = { removed.add(directory.relativize(it).toString()); Files.deleteIfExists(it) }))
        assertTrue(removed.indexOf("region/session.lock") < removed.indexOf("region"))
        assertEquals(listOf(WorldLock.FILE, ""), removed.takeLast(2))
        assertEquals(removed.size - 2, releasedAt)
        assertFalse(Files.exists(directory))
    }

    @Test
    fun `delete retries whole passes 500 ms apart`() {
        Files.writeString(directory / "a", "")
        var failures = 0
        val waits = ArrayList<Long>()
        assertTrue(WorldFiles.delete(directory, WorldLock.FILE, {}, { waits.add(it) }) {
            if (it.fileName.toString() == "a" && failures < 4) {
                failures++
                throw IOException("busy")
            }
            Files.deleteIfExists(it)
        })
        assertEquals(listOf(500L, 500L, 500L, 500L), waits)
        assertFalse(Files.exists(directory))
        assertFalse(WorldFiles.delete(Files.createDirectories(directory), WorldLock.FILE, {}, {}) { throw IOException("busy") })
    }

    @Test
    fun `backup names`() {
        assertEquals("2026-12-12_09-05-07_My_World.zip", WorldFiles.backupFile(backups, "My.World", time).fileName.toString())
        Files.createDirectories(backups)
        Files.writeString(backups / "2026-12-12_09-05-07_My_World.zip", "")
        assertEquals("2026-12-12_09-05-07_My_World (1).zip", WorldFiles.backupFile(backups, "My.World", time).fileName.toString())
        assertEquals("2026-12-12_09-05-07_a_b_c_d.zip", WorldFiles.backupFile(backups, "a/b:c*d", time).fileName.toString())
        assertEquals(251 + 4, WorldFiles.backupFile(backups, "x".repeat(300), time).fileName.toString().length)
    }

    @Test
    fun `backup sizes round up to mebibytes`() {
        assertEquals(listOf(1L, 1L, 2L, 1L), listOf(1L, 1048576L, 1048577L, 22L).map(WorldFiles::backupSize))
    }

    @Test
    fun `backups hold every file but session locks and follow allowed file links`() {
        level()
        Files.writeString(save / WorldFiles.SESSION_LOCK, "")
        Files.createDirectories(save / "region")
        Files.writeString(save / "region" / WorldFiles.SESSION_LOCK, "")
        Files.writeString(root / "outside.txt", "x")
        Files.createSymbolicLink(save / "a.txt", root / "outside.txt")
        val size = WorldFiles.backup(save, "My.World", backups, time)
        val file = backups / "2026-12-12_09-05-07_My_World.zip"
        assertEquals(Files.size(file), size)
        ZipFile(file.toFile()).use { zip ->
            assertEquals(setOf("My.World/level.dat", "My.World/a.txt"), zip.entries().asSequence().map { it.name }.toSet())
            assertEquals("x", zip.getInputStream(zip.getEntry("My.World/a.txt")).readAllBytes().decodeToString())
        }
    }

    @Test
    fun `a link to a directory fails the backup and leaves the partial zip`() {
        level()
        Files.createDirectories(root / "dir")
        Files.createSymbolicLink(save / "d", root / "dir")
        assertTrue(runCatching { WorldFiles.backup(save, "My.World", backups, time) }.isFailure)
        assertTrue(Files.exists(backups / "2026-12-12_09-05-07_My_World.zip"))
    }

    @Test
    fun `a world folder that is a link can not be backed up`() {
        level()
        val link = Files.createSymbolicLink(root / "linked", save)
        assertTrue(runCatching { WorldFiles.backup(link, "linked", backups, time) }.isFailure)
        assertTrue(Files.exists(backups / "2026-12-12_09-05-07_linked.zip"))
    }

    @Test
    fun `the backup failure text nests the inner error`() {
        assertEquals("java.lang.RuntimeException: java.io.IOException: boom", WorldFiles.backupFailure(IOException("boom")))
    }

    @Test
    fun `recovery offers a restore only with a good old file`() {
        Files.writeString(save / WorldFiles.LEVEL, "bad")
        level(file = save / WorldFiles.LEVEL_OLD)
        assertTrue(WorldFiles.restorable(save))
        level()
        assertFalse(WorldFiles.restorable(save))
        Files.writeString(save / WorldFiles.LEVEL, "bad")
        Files.writeString(save / WorldFiles.LEVEL_OLD, "bad")
        assertFalse(WorldFiles.restorable(save))
        Files.delete(save / WorldFiles.LEVEL_OLD)
        assertIs<NoSuchFileException>(WorldFiles.issue(save / WorldFiles.LEVEL_OLD))
        assertFalse(WorldFiles.restorable(save))
    }

    @Test
    fun `restoring swaps in the old file and keeps the damaged one`() {
        Files.writeString(save / WorldFiles.LEVEL, "bad")
        level(file = save / WorldFiles.LEVEL_OLD)
        assertTrue(WorldFiles.restore(save, time))
        assertEquals("bad", Files.readString(save / "level.dat_corrupted_2026-12-12_09-05-07"))
        assertEquals("Base", name())
        assertFalse(Files.exists(save / WorldFiles.LEVEL_OLD))
    }

    @Test
    fun `low disk space below 64 MiB`() {
        assertEquals(listOf(true, false, false), listOf(67108863L, 67108864L, null).map(WorldFiles::lowDiskSpace))
    }

    @Test
    fun `re-create maps the game mode and takes the saved name`() {
        assertEquals("survival", WorldRecreation.gameMode(false, 2))
        assertNull(WorldRecreation.gameMode(false, 3))
        assertEquals("hardcore", WorldRecreation.gameMode(true, 1))
        level(mapOf("version" to 19133))
        Files.createDirectories(save / "datapacks" / "pack")
        Files.writeString(save / "datapacks" / "pack" / "pack.mcmeta", "{}")
        Files.createDirectories(save / "data" / "minecraft")
        saved(WorldGenSettings.FILE, worldGen(1L))
        val unnamed = WorldRecreation.read(save) { error("copied") }
        assertEquals("", unnamed.name)
        val copy = assertNotNull(unnamed.dataPacks)
        assertTrue(copy.fileName.toString().startsWith(WorldRecreation.TEMPORARY))
        assertEquals("{}", Files.readString(copy / "pack" / "pack.mcmeta"))
        copy.toFile().deleteRecursively()
        assertEquals("1", unnamed.seed)
        assertEquals(emptyMap(), unnamed.gameRules)
        level(mapOf("version" to 19133, "LevelName" to "Base"))
        saved(WorldGenSettings.FILE, worldGen(-42L))
        saved(WorldRecreation.GAME_RULES, mapOf("minecraft:fall_damage" to 0.toByte()))
        val named = WorldRecreation.read(save) {}
        assertEquals("Base", named.name)
        assertEquals("-42", named.seed)
        assertEquals(mapOf<String, Any>("minecraft:fall_damage" to 0.toByte()), named.gameRules)
        named.dataPacks?.toFile()?.deleteRecursively()
    }

    @Test
    fun `re-create without a datapacks folder reports the copy failure`() {
        level()
        Files.createDirectories(save / "data" / "minecraft")
        saved(WorldGenSettings.FILE, worldGen(1L))
        val failures = ArrayList<Path>()
        assertNull(WorldRecreation.read(save) { failures.add(it) }.dataPacks)
        assertEquals(listOf(save / "datapacks"), failures)
    }

    @Test
    fun `icons must be 64 by 64 png files`() {
        assertNull(WorldFiles.icon(save / "icon.png", SymlinkAllowList.NONE))
        Files.writeString(save / "icon.png", "not a png")
        assertNull(WorldFiles.icon(save / "icon.png", SymlinkAllowList.NONE))
        val image = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB)
        ImageIO.write(image, "png", (save / "icon.png").toFile())
        assertNotNull(WorldFiles.icon(save / "icon.png", SymlinkAllowList.NONE))
        val link = Files.createSymbolicLink(root / "icon.png", save / "icon.png")
        assertNull(WorldFiles.icon(link, SymlinkAllowList.NONE))
        WorldFiles.resetIcon(save)
        assertFalse(Files.exists(save / "icon.png"))
    }

    @Test
    fun `the world pack is resources zip when it is not a directory`() {
        assertNull(WorldFiles.worldPack(save))
        val pack = Files.createDirectories(save / "resourcepacks") / "resources.zip"
        Files.createDirectories(pack)
        assertNull(WorldFiles.worldPack(save))
        Files.delete(pack)
        Files.writeString(pack, "zip")
        assertEquals(pack, WorldFiles.worldPack(save))
    }
}
