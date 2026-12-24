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

package org.libreblock.config.profile.manager

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.config.SettingsNotices
import org.libreblock.data.registries.identified.ResourceLocation
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.relativeTo
import kotlin.io.path.writeText

class ProfileLayoutMigrationTest {
    private val roots = mutableListOf<Path>()
    private val types = listOf("audio", "gui", "block").map { ResourceLocation("libreblock", it) } + ResourceLocation("mod", "custom")
    private val notices = ArrayList<SettingsNotices.Notice>()

    private class Killed : Error()

    @BeforeEach
    fun setup() {
        for (name in listOf("known", "waiting")) (SettingsNotices::class.java.getDeclaredField(name).apply { isAccessible = true }.get(SettingsNotices) as MutableCollection<*>).clear()
        SettingsNotices.attach { notices += it }
    }

    @AfterEach
    fun teardown() {
        SettingsNotices.attach(null)
        roots.forEach { it.toFile().deleteRecursively() }
    }

    private fun root(vararg files: String): Path {
        val root = Files.createTempDirectory("libreblock-layout").also(roots::add)
        for (file in files) root.resolve(file).createParentDirectories().writeText(file)
        return root
    }

    private fun files(root: Path): Map<String, String> = Files.walk(root).use { stream ->
        stream.filter(Files::isRegularFile).toList().associate { it.relativeTo(root).toString().replace('\\', '/') to it.readText() }.toSortedMap()
    }

    private fun change(from: Path, to: Path?) {
        if (to == null) Files.delete(from) else Files.move(from, to)
    }

    /** One start of the client, in which the files [held] can not be moved. Returns what must not be loaded or written. */
    private fun start(root: Path, vararg held: String): Set<String> = ProfileLayoutMigration(root, types, pause = {}) { from, to ->
        if (held.any { from == root.resolve(it) }) throw IOException("busy")
        change(from, to)
    }.migrate().mapTo(HashSet()) { it.relativeTo(root).toString().replace('\\', '/') }

    /** A start that is killed before or [after] the step [kill]. */
    private fun killed(root: Path, kill: Int, after: Boolean) {
        var step = 0
        try {
            ProfileLayoutMigration(root, types) { from, to ->
                val now = step++ == kill
                if (now && !after) throw Killed()
                change(from, to)
                if (now) throw Killed()
            }.migrate()
        } catch (_: Killed) {
        }
    }

    private fun steps(vararg files: String): Int {
        var steps = 0
        ProfileLayoutMigration(root(*files), types) { from, to -> steps++; change(from, to) }.migrate()
        return steps
    }

    /** What clients before this one do at their start. */
    private fun older(root: Path) {
        val marker = root.resolve(ProfileLayoutMigration.MARKER)
        if (marker.exists()) {
            Files.delete(marker)
            for (namespace in root.toFile().listFiles()!!.filter { it.isDirectory }) for (profile in namespace.listFiles()!!.filter { it.isDirectory }) {
                for (type in profile.listFiles()!!) {
                    val target = root.resolve(namespace.name).resolve(type.name.removeSuffix(".json")).resolve("${profile.name}.json")
                    Files.createDirectories(target.parent)
                    runCatching { Files.move(type.toPath(), target) }
                }
                profile.delete()
            }
        }
        for (type in types) {
            val file = root.resolve(type.namespace).resolve(type.path).resolve("Default.json")
            if (!file.exists()) file.createParentDirectories().writeText("in use")
        }
    }

    private val old = arrayOf(
        ProfileLayoutMigration.MARKER, "libreblock/Default/audio.json", "libreblock/Default/gui.json", "libreblock/Second/gui.json", "mod/Default/custom.json", "mod/notes.txt", "debug-profile.json",
        "libreblock/audio/block.json", "libreblock/block/audio.json", "libreblock/audio/gui.json", "libreblock/gui/gui.json", // profiles with the name of a type
    )
    private val moved = sortedMapOf(
        "libreblock/audio/Default.json" to "libreblock/Default/audio.json",
        "libreblock/gui/Default.json" to "libreblock/Default/gui.json",
        "libreblock/gui/Second.json" to "libreblock/Second/gui.json",
        "libreblock/block/audio.json" to "libreblock/audio/block.json",
        "libreblock/audio/block.json" to "libreblock/block/audio.json",
        "libreblock/gui/audio.json" to "libreblock/audio/gui.json",
        "libreblock/gui/gui.json" to "libreblock/gui/gui.json",
        "mod/custom/Default.json" to "mod/Default/custom.json",
        "mod/notes.txt" to "mod/notes.txt",
        "debug-profile.json" to "debug-profile.json",
    )

    @Test
    fun `all profiles move and nothing of the old layout stays`() {
        val root = root(*old)
        assertEquals(emptySet<String>(), start(root))
        assertEquals(moved, files(root))
        assertEquals(listOf("debug-profile.json", "libreblock", "mod"), root.toFile().list()!!.sorted())
        assertEquals(listOf("audio", "block", "gui"), root.resolve("libreblock").toFile().list()!!.sorted())
        assertEquals(emptyList<Any>(), notices)
    }

    @Test
    fun `a kill at any step loses nothing`() {
        for (kill in 0 until steps(*old)) for (after in listOf(false, true)) {
            val root = root(*old)
            killed(root, kill, after)
            assertEquals(emptySet<String>(), start(root))
            assertEquals(moved, files(root), "killed at $kill, done: $after")
            assertFalse(root.resolve(ProfileLayoutMigration.OLD).exists(), "killed at $kill, done: $after")
        }
        assertEquals(emptyList<Any>(), notices)
    }

    @Test
    fun `other folders and mods that are not loaded stay as they are`() {
        val others = arrayOf(
            "singleplayer/World/level.dat", "singleplayer/World/region/r.0.0.mca", "singleplayer/World/gui.json", "assets/minecraft/index.json", "assets/objects/ab/abcd", "mods/example/mod.json", "mods/example.jar",
            "absent/Default/custom.json", "libreblock/Default/unknown.json", "libreblock/unknown/Default.json", "libreblock/Default/notes.txt",
        )
        val root = root(*old, *others)
        start(root)
        assertEquals((moved + others.associateWith { it }).toSortedMap(), files(root))
    }

    @Test
    fun `a file that is held for a moment moves in the same start`() {
        val root = root(*old)
        var left = 3
        val open = ProfileLayoutMigration(root, types, pause = { left-- }) { from, to -> if (left > 0 && from.endsWith("Default/gui.json")) throw IOException("busy") else change(from, to) }.migrate()
        assertEquals(emptySet<Path>(), open)
        assertEquals(moved, files(root))
    }

    @Test
    fun `many files that are held do not add up their pauses`() {
        val root = root(*old)
        var pauses = 0
        ProfileLayoutMigration(root, types, pause = { pauses++ }) { _, _ -> throw IOException("busy") }.migrate()
        assertEquals(old.toSet(), files(root).keys)
        assertTrue(pauses in 1..20, "$pauses")
    }

    @Test
    fun `the place of any file that is held stays free until it moves`() {
        for (held in old.filter { it.startsWith("libreblock/") && it != "libreblock/gui/gui.json" }) {
            val root = root(*old)
            notices.clear()
            setup()
            val open = start(root, held)
            val target = moved.entries.first { it.value == held }.key
            assertTrue(target in open, "$held: $open")
            assertEquals(held, files(root)[held])
            assertTrue(notices.single().let { it.key == SettingsNotices.UNMOVED && Path.of(held).toString() in it.detail }, "$held: $notices")
            for ((file, content) in files(root)) if (moved[file] != content && file.startsWith("libreblock/")) assertTrue(file in open || file == held, "$held: $file would be loaded")

            assertEquals(emptySet<String>(), start(root))
            assertEquals(moved, files(root), held)
        }
    }

    @Test
    fun `a file with the name of two types that is held is neither loaded nor written`() {
        val root = root(*old)
        val open = start(root, "libreblock/audio/block.json")
        assertTrue("libreblock/audio/block.json" in open, "$open")
        assertFalse("libreblock/audio/Default.json" in open, "$open") // the others are in use
        assertEquals("libreblock/Default/audio.json", files(root)["libreblock/audio/Default.json"])
    }

    @Test
    fun `nothing moves while the marker is held`() {
        val root = root(*old)
        val open = start(root, ProfileLayoutMigration.MARKER)
        assertEquals(old.associateWith { it }.toSortedMap(), files(root))
        assertTrue(open.containsAll(moved.keys.filter { it.endsWith("/Default.json") } + listOf("libreblock/audio/block.json", "libreblock/block/audio.json")), "$open")
        assertEquals(SettingsNotices.UNMOVED, notices.single().key)

        start(root)
        assertEquals(moved, files(root))
    }

    @Test
    fun `newer settings win and the older ones are kept next to them`() {
        val new = arrayOf("libreblock/audio/Default.json", "libreblock/audio/selected", "libreblock/gui/Other.json")
        val root = root(*new, "libreblock/Default/audio.json", "libreblock/Default/gui.json", "libreblock/audio/Default.json.old", ProfileLayoutMigration.MARKER)
        assertEquals(emptySet<String>(), start(root))
        val expected = new.associateWith { it } + mapOf(
            "libreblock/audio/Default.json.old" to "libreblock/audio/Default.json.old",
            "libreblock/audio/Default.json.old.1" to "libreblock/Default/audio.json",
            "libreblock/gui/Default.json" to "libreblock/Default/gui.json",
        )
        assertEquals(expected.toSortedMap(), files(root))
        assertEquals(listOf(SettingsNotices.Notice(SettingsNotices.REPLACED, Path.of("libreblock/audio/Default.json.old.1").toString())), notices)
        assertFalse(root.resolve(ProfileLayoutMigration.OLD).exists())

        notices.clear()
        setup()
        start(root)
        assertEquals(expected.toSortedMap(), files(root))
        assertEquals(emptyList<Any>(), notices)
    }

    @Test
    fun `older settings that can not be kept next to newer ones stay and are named`() {
        val root = root("libreblock/audio/Default.json", "libreblock/Default/audio.json", ProfileLayoutMigration.MARKER)
        assertEquals(emptySet<String>(), start(root, "libreblock/Default/audio.json")) // the newer ones are in use and saved
        assertEquals(listOf(SettingsNotices.Notice(SettingsNotices.REPLACED, Path.of("libreblock/Default/audio.json").toString())), notices)
        start(root)
        assertEquals(mapOf("libreblock/audio/Default.json" to "libreblock/audio/Default.json", "libreblock/audio/Default.json.old" to "libreblock/Default/audio.json"), files(root))
    }

    @Test
    fun `newer settings whose save was cut off win too`() {
        val root = root("libreblock/audio/Default.json.unsaved", "libreblock/Default/audio.json", ProfileLayoutMigration.MARKER)
        start(root)
        assertEquals(mapOf("libreblock/audio/Default.json" to "libreblock/audio/Default.json.unsaved", "libreblock/audio/Default.json.old" to "libreblock/Default/audio.json"), files(root))
    }

    @Test
    fun `an older client after a kill at any step scrambles nothing`() {
        for (kill in 0 until steps(*old)) for (after in listOf(false, true)) {
            if (kill == 0 && !after) continue // nothing has begun: that client moves all by itself
            val root = root(*old)
            killed(root, kill, after)
            older(root)
            val before = files(root)
            start(root)

            val now = files(root)
            val text = "killed at $kill, done: $after"
            for ((file, content) in before) if (content == "in use") assertEquals(content, now[file], text)
            for ((file, content) in moved) assertEquals(content, if (now[file] == "in use") now["$file.old"] else now[file], "$text: $file")
            assertEquals(before.size - before.keys.count { it.endsWith(ProfileLayoutMigration.MARKER) }, now.size, text)
            assertFalse(root.resolve(ProfileLayoutMigration.OLD).exists(), text)
        }
    }

    @Test
    fun `an older client while files are held scrambles nothing`() {
        val root = root(*old)
        start(root, "libreblock/Default/gui.json", "libreblock/audio/block.json")
        older(root)
        start(root)
        val expected = moved + mapOf("libreblock/gui/Default.json" to "in use", "libreblock/gui/Default.json.old" to "libreblock/Default/gui.json", "libreblock/block/Default.json" to "in use")
        assertEquals(expected.toSortedMap(), files(root))
    }

    @Test
    fun `a profile folder that can not be read keeps its places free`() {
        val root = root(*old)
        val folder = root.resolve("libreblock/Default")
        assumeTrue("posix" in folder.fileSystem.supportedFileAttributeViews())
        Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("-wx------"))
        try {
            assumeTrue(runCatching { Files.newDirectoryStream(folder).close() }.isFailure) // root reads everything
            assertEquals(setOf("libreblock/audio/Default.json", "libreblock/gui/Default.json", "libreblock/block/Default.json"), start(root))
            assertEquals(listOf(SettingsNotices.Notice(SettingsNotices.UNMOVED, Path.of("libreblock/Default").toString())), notices)
        } finally {
            Files.setPosixFilePermissions(folder, PosixFilePermissions.fromString("rwx------"))
        }
        start(root)
        assertEquals(moved, files(root))
    }

    @Test
    fun `the new layout stays as it is`() {
        val files = arrayOf("libreblock/audio/Default.json", "libreblock/audio/selected", "libreblock/audio/gui.json", "libreblock/Default/gui.json")
        val root = root(*files)
        assertEquals(emptySet<String>(), start(root))
        assertEquals(files.toSet(), files(root).keys)
    }
}
