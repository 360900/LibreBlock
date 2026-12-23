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

import org.junit.jupiter.api.Test
import org.libreblock.singleplayer.WorldSummary.BackupStatus
import org.libreblock.singleplayer.WorldSummary.InfoPart
import org.libreblock.singleplayer.WorldSummary.Kind
import org.libreblock.singleplayer.WorldSummary.State
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Spec ui/world-list statements 4 to 11, 22 and 24. */
class WorldSummaryTest {
    private val path = Path.of("saves")

    private fun summary(folder: String = "world", lastPlayed: Long = 0, kind: Kind = Kind.NORMAL, data: Map<String, Any> = emptyMap()): WorldSummary {
        val base = WorldSummary(null, folder, path, path)
        if (kind != Kind.NORMAL) return base.copy(kind = kind, lastPlayed = -1)
        return WorldFiles.parse(mapOf("Data" to mapOf("version" to 19133, "DataVersion" to 5136, "LastPlayed" to lastPlayed, "Version" to mapOf("Name" to "26.4", "Id" to 5136, "Series" to "main")) + data), base)
    }

    private fun data(vararg entries: Pair<String, Any>) = mapOf(*entries)

    private fun keys(parts: List<InfoPart>) = parts.map { it.key }

    @Test
    fun `sorts by last played descending, then by folder`() {
        val a = summary("b", 100)
        val b = summary("z", 200)
        val c = summary("a", 200)
        val d = summary("link", kind = Kind.LINK)
        assertEquals(listOf(c, b, a, d), listOf(a, b, c, d).sortedWith(WorldSummary.ORDER))
        assertEquals(listOf("Z", "a"), listOf(summary("a"), summary("Z")).sortedWith(WorldSummary.ORDER).map { it.folder })
    }

    @Test
    fun `a world without LastPlayed sorts after real times and before link entries`() {
        val epoch = WorldFiles.parse(mapOf("Data" to mapOf("version" to 19133)), WorldSummary(null, "e", path, path))
        assertEquals(0L, epoch.lastPlayed)
        assertEquals(listOf("r", "e", "l"), listOf(summary("l", kind = Kind.LINK), epoch, summary("r", 5)).sortedWith(WorldSummary.ORDER).map { it.folder })
    }

    @Test
    fun `upgrade test`() {
        for (version in listOf(-1, 4771, 4898)) assertTrue(WorldSummary.needsUpgrade(version), "$version")
        for (version in listOf(4899, 5136)) assertFalse(WorldSummary.needsUpgrade(version), "$version")
    }

    @Test
    fun `a world from a newer version is a downgrade with its version in red`() {
        val world = summary(data = data("DataVersion" to 5137, "Version" to mapOf("Name" to "27.1", "Id" to 5137, "Series" to "main")))
        assertEquals(BackupStatus.DOWNGRADE, world.backupStatus)
        assertEquals(State.NORMAL, world.state)
        val version = world.info().last()
        assertEquals("27.1", version.key)
        assertEquals(WorldSummary.RED, version.color)
        assertFalse(version.italic)
    }

    @Test
    fun `an old world needs file fixing and upgrading`() {
        val world = summary(data = data("DataVersion" to 4800, "Version" to mapOf("Name" to "1.21.4", "Id" to 4800, "Series" to "main")))
        assertEquals(BackupStatus.FILE_FIXING, world.backupStatus)
        assertTrue(world.needsUpgrade)
        assertFalse(world.editable)
        assertTrue(world.primaryAction)
        assertTrue(world.info().last().italic)
    }

    @Test
    fun `a missing Version compound is id 0 with an unknown name`() {
        val world = WorldFiles.parse(mapOf("Data" to mapOf("version" to 19133, "DataVersion" to 5136)), WorldSummary(null, "w", path, path))
        assertEquals(0, world.versionId)
        assertEquals("", world.versionName)
        assertEquals(BackupStatus.FILE_FIXING, world.backupStatus)
        assertFalse(world.needsUpgrade)
        assertTrue(world.editable)
        val version = world.info().last()
        assertEquals("selectWorld.versionUnknown", version.key)
        assertTrue(version.italic)
    }

    @Test
    fun `Version defaults inside the compound`() {
        val world = WorldFiles.parse(mapOf("Data" to mapOf("version" to 19133, "Version" to emptyMap<String, Any>())), WorldSummary(null, "w", path, path))
        assertEquals("26.4", world.versionName)
        assertEquals(5136, world.versionId)
        assertEquals("main", world.series)
    }

    @Test
    fun `another series is incompatible and disabled`() {
        val world = summary(data = data("Version" to mapOf("Name" to "x", "Id" to 5136, "Series" to "foo")))
        assertEquals(State.INCOMPATIBLE, world.state)
        assertFalse(world.primaryAction)
        assertFalse(world.editable)
        assertEquals(listOf(InfoPart("selectWorld.incompatible.info", listOf("x"), WorldSummary.RED)), world.info())
    }

    @Test
    fun `an incompatible world with an empty version name is of an unknown version`() {
        val world = summary(data = data("Version" to mapOf("Name" to "", "Id" to 5136, "Series" to "foo")))
        assertEquals(listOf(InfoPart("selectWorld.incompatible.info", listOf(InfoPart("selectWorld.versionUnknown")), WorldSummary.RED)), world.info())
    }

    @Test
    fun `storage version 19132 must be converted`() {
        val world = summary(data = data("version" to 19132))
        assertEquals(State.CONVERT, world.state)
        assertFalse(world.primaryAction)
        assertEquals(listOf("selectWorld.conversion"), keys(world.info()))
    }

    @Test
    fun `a locked world is disabled`() {
        val world = summary().copy(locked = true)
        assertEquals(State.LOCKED, world.state)
        assertFalse(world.primaryAction)
        assertEquals(listOf(InfoPart("selectWorld.locked", color = WorldSummary.RED)), world.info())
    }

    @Test
    fun `info line of a creative world with default commands`() {
        val world = summary(data = data("GameType" to 1))
        assertEquals(listOf("gameMode.creative", ", ", "selectWorld.commands", ", ", "selectWorld.version", " ", "26.4"), keys(world.info()))
    }

    @Test
    fun `info line of a survival world without commands`() {
        val world = summary(data = data("GameType" to 0, "allowCommands" to 0.toByte()))
        assertEquals(listOf("gameMode.survival", ", ", "selectWorld.version", " ", "26.4"), keys(world.info()))
    }

    @Test
    fun `info line of a hardcore experimental world`() {
        val world = summary(data = data("difficulty_settings" to mapOf("difficulty" to "hard", "hardcore" to 1.toByte(), "locked" to 0.toByte()), "enabled_features" to listOf("minecraft:vanilla", "trade_rebalance")))
        val info = world.info()
        assertEquals(InfoPart("gameMode.hardcore", color = WorldSummary.ERROR), info[0])
        assertEquals(", ", info[1].key)
        assertEquals(InfoPart("selectWorld.experimental", color = WorldSummary.YELLOW), info[2])
        assertEquals(listOf(", ", "selectWorld.version", " ", "26.4"), keys(info.drop(3)))
    }

    @Test
    fun `unknown features are not experimental`() {
        assertFalse(WorldSummary.experimental(listOf("minecraft:vanilla", "foo:bar")))
        assertFalse(WorldSummary.experimental(listOf("minecraft:vanilla", "Not Valid")))
        assertTrue(WorldSummary.experimental(listOf("minecraft:redstone_experiments")))
    }

    @Test
    fun `an unknown game type is survival`() {
        assertEquals("gameMode.survival", summary(data = data("GameType" to 7)).info().first().key)
    }

    @Test
    fun `broken and link entries show the folder and a warning`() {
        val broken = WorldSummary(null, "folder", path, path, Kind.BROKEN, levelName = "Name")
        assertEquals("folder", broken.displayName)
        assertTrue(broken.primaryAction)
        assertFalse(broken.editable)
        assertEquals(listOf(InfoPart("recover_world.warning", color = WorldSummary.ERROR)), broken.info())
        val link = WorldSummary(null, "folder", path, path, Kind.LINK)
        assertEquals(listOf(InfoPart("symlink_warning.title", color = WorldSummary.ERROR)), link.info())
    }

    @Test
    fun `the display name falls back to the folder`() {
        assertEquals("world", summary().displayName)
        assertEquals("Base", summary(data = data("LevelName" to "Base")).displayName)
    }

    @Test
    fun `search matches the name or the folder, ignoring case`() {
        assertTrue(summary("world", data = data("LevelName" to "Base")).matches("WOR"))
        assertTrue(summary("x", data = data("LevelName" to "My BASE")).matches("base"))
        assertFalse(summary("x", data = data("LevelName" to "y")).matches("z"))
        assertTrue(summary("x").matches(""))
    }

    @Test
    fun `unknown storage versions are errors`() {
        for (data in listOf(emptyMap(), mapOf("version" to 0), mapOf("version" to 19134))) {
            kotlin.test.assertFailsWith<java.io.IOException> { WorldFiles.parse(mapOf("Data" to data), WorldSummary(null, "w", path, path)) }
        }
    }
}
