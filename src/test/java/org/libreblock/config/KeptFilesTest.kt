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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.test.FailingDisk
import org.libreblock.util.json.Jackson
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.nio.file.attribute.PosixFilePermissions
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

class KeptFilesTest {
    private fun gone() = ProcessBuilder(ProcessHandle.current().info().command().orElse("java"), "-version").redirectErrorStream(true).start().run {
        inputStream.readAllBytes()
        waitFor()
        pid()
    }

    private fun Path.written(name: String, age: Duration) {
        val file = Files.writeString(resolve(name), name)
        Files.setLastModifiedTime(file, FileTime.from(Instant.now() - age))
    }

    @Test
    fun `unfinished files of processes that are gone are removed`(@TempDir dir: Path) {
        val day = Duration.ofDays(1)
        val gone = gone()
        val self = ProcessHandle.current()
        dir.written("Default.json.$gone-0123abcd.tmp", day)
        dir.written("options.txt.${self.pid()}-0123abcd.tmp", Duration.between(self.info().startInstant().get(), Instant.now()) + day) // the id is used again
        dir.written("Recent.json.$gone-0123abcd.tmp", Duration.ZERO)
        dir.written("Default.json.tmp", day)
        dir.written("notes.tmp", day)
        dir.written("Default.json", day)

        val file = KeptFiles.temporary(dir.resolve("Default.json"))
        assertEquals(setOf("Recent.json.$gone-0123abcd.tmp", "Default.json.tmp", "notes.tmp", "Default.json"), Files.list(dir).use { files -> files.map { it.fileName.toString() }.toList().toSet() })

        Files.writeString(file, "own")
        Files.setLastModifiedTime(file, FileTime.from(Instant.now() - day))
        KeptFiles.clean(dir)
        assertEquals("own", Files.readString(file))
    }

    @Test
    fun `a failed save names the file or what the system reports`(@TempDir dir: Path) {
        val file = dir.resolve("options.txt")
        assertEquals(SettingsNotices.Notice(SettingsNotices.DENIED, "options.txt"), SettingsNotices.notSaved(AccessDeniedException(KeptFiles.temporary(file).toString())))
        assertEquals(SettingsNotices.Notice(SettingsNotices.NOT_SAVED, "No space left on device"), SettingsNotices.notSaved(FileSystemException(file.toString(), null, "No space left on device")))
    }

    private val old = "old content"
    private val new = "the new content, which is longer"

    private fun Path.replace(content: String = new, sync: Boolean = false) = KeptFiles.replace(this, content.toByteArray(), sync)

    private fun Path.permissions() = PosixFilePermissions.toString(Files.getPosixFilePermissions(this))

    private fun Path.permissions(permissions: String): Path = Files.setPosixFilePermissions(this, PosixFilePermissions.fromString(permissions))

    @Test
    fun `a file that is held for a moment is still replaced in one step`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a"), old)
        FailingDisk(dir).use {
            it.held = 3
            file.replace()
            assertEquals(List(4) { "atomic" }, it.steps)
        }
        assertEquals(new, Files.readString(file))
        assertEquals(listOf("a"), FailingDisk.names(dir))
    }

    @Test
    fun `without atomic moves a plain one replaces the file`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a"), old)
        FailingDisk(dir).use {
            it.atomic = false
            file.replace()
            assertFalse(it.steps.any { step -> step.startsWith("open") }, it.steps.toString())
        }
        assertEquals(new, Files.readString(file))
        assertEquals(listOf("a"), FailingDisk.names(dir))
    }

    @Test
    fun `a file mounted on its own is written in place as the last resort`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a"), old)
        for (content in listOf(new, "short", "")) {
            FailingDisk(dir).use {
                it.mounted = file
                file.replace(content, sync = true)
                assertEquals(listOf("move", "open a"), it.steps.takeLast(2))
            }
            assertEquals(content, Files.readString(file))
            assertEquals(listOf("a"), FailingDisk.names(dir))
        }
    }

    @Test
    fun `a kill while the file is written in place loses nothing`(@TempDir dir: Path) {
        for (content in listOf(new, "less")) {
            val file = Files.writeString(dir.resolve("a"), old)
            FailingDisk(dir).use {
                it.mounted = file
                it.killed = file
                assertThrows(IOException::class.java) { file.replace(content) }
            }
            assertEquals(listOf("a", "a.unsaved"), FailingDisk.names(dir))
            // it can still not be moved: read from its own place, or written in place again
            FailingDisk(dir).use {
                it.mounted = file
                it.free = 0
                assertEquals(content, Files.readString(KeptFiles.readable(file)))
            }
            assertEquals(file, KeptFiles.readable(file))
            assertEquals(content, Files.readString(file))
            assertEquals(listOf("a"), FailingDisk.names(dir))
        }
    }

    @Test
    fun `a file that is gone in the middle of its replacement is found`(@TempDir dir: Path) {
        Files.writeString(dir.resolve("Default.json.unsaved"), new)
        assertEquals(listOf(dir.resolve("Default.json")), KeptFiles.unfinished(dir))
        assertEquals(new, Files.readString(dir.resolve("Default.json")))
        assertEquals(listOf("Default.json"), FailingDisk.names(dir))
    }

    @Test
    fun `unfinished content never replaces a file that was written long after it`(@TempDir dir: Path) {
        dir.written("a.unsaved", Duration.ofHours(1))
        val file = Files.writeString(dir.resolve("a"), new)
        assertEquals(new, Files.readString(KeptFiles.readable(file)))
        assertEquals(listOf("a", "a.unsaved.old"), FailingDisk.names(dir))
    }

    @Test
    fun `the next save removes the unfinished content of the one before`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a"), old)
        Files.writeString(dir.resolve("a.unsaved"), "between")
        file.replace()
        assertEquals(new, Files.readString(KeptFiles.readable(file)))
        assertEquals(listOf("a"), FailingDisk.names(dir))
    }

    @Test
    fun `a full disk is noticed before a file is written in place`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a"), old)
        FailingDisk(dir).use { // the system says so
            it.mounted = file
            it.free = 0
            assertThrows(IOException::class.java) { file.replace() }
            assertFalse(it.steps.any { step -> step.startsWith("open") })
        }
        assertEquals(old, Files.readString(file))
        FailingDisk(dir).use { // only the write does
            it.mounted = file
            it.left = new.length + 5L
            assertThrows(IOException::class.java) { file.replace() }
        }
        assertEquals(old, Files.readString(file))
    }

    @Test
    fun `a full disk leaves the files of a read-only folder alone`(@TempDir dir: Path) {
        val folder = Files.createDirectory(dir.resolve("folder"))
        val file = Files.writeString(folder.resolve("a"), old)
        folder.permissions("r-x------")
        assumeFalse(Files.isWritable(folder)) // root
        try {
            FailingDisk(dir).use {
                it.left = 5
                assertThrows(IOException::class.java) { file.replace() }
                assertEquals(old, Files.readString(file))
                it.left = null
                file.replace()
                assertEquals(new, Files.readString(file))
                it.left = 0
                assertThrows(IOException::class.java) { file.replace(old) }
            }
        } finally {
            folder.permissions("rwx------")
        }
        assertEquals(new, Files.readString(file))
    }

    @Test
    fun `each call writes a file of its own`(@TempDir dir: Path) {
        val file = dir.resolve("a")
        assertNotEquals(KeptFiles.temporary(file), KeptFiles.temporary(file))
        val contents = (0 until 8).map { "$it".repeat(20_000 + it) }
        val failure = AtomicReference<Throwable>()
        contents.map { content ->
            Thread {
                try {
                    repeat(50) { file.replace(content); check(Files.readString(file) in contents) }
                } catch (error: Throwable) {
                    failure.set(error)
                }
            }.apply { start() }
        }.forEach(Thread::join)
        assertEquals(null, failure.get())
        assertEquals(listOf("a"), FailingDisk.names(dir))
    }

    @Test
    fun `the new file and every copy have the permissions of the old one`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a"), old)
        for (permissions in listOf("rw-------", "rw-rw-r--")) {
            file.permissions(permissions)
            file.replace(permissions)
            assertEquals(permissions, file.permissions())
            assertEquals(permissions, KeptFiles.copy(file, ".corrupt").permissions())
        }
        file.permissions("rw-------")
        FailingDisk(dir).use {
            it.mounted = file
            file.replace()
        }
        assertEquals("rw-------", file.permissions())

        val moved = KeptFiles.move(file, ".old")
        KeptFiles.replace(file, byteArrayOf(1), like = moved)
        assertEquals("rw-------", file.permissions())
        KeptFiles.replace(dir.resolve("b"), byteArrayOf(1), private = true)
        assertEquals("rw-------", dir.resolve("b").permissions())
    }

    @Test
    fun `an error names its kind and position and never quotes the file`() {
        val error = assertThrows(IOException::class.java) { Jackson.MAPPER.readTree("{\n  \"token\": secret}") }
        assertTrue("secret" in error.toString())
        assertEquals("JsonParseException at line 2, column 12", ParseErrors.describe(error))
        assertEquals("IllegalArgumentException", ParseErrors.describe(IllegalArgumentException("Invalid UUID string: secret")))
        assertEquals("java.nio.file.NoSuchFileException: a", ParseErrors.describe(java.nio.file.NoSuchFileException("a")))
    }

    @Test
    fun `unfinished content never replaces what was written right after it`(@TempDir dir: Path) {
        for (age in listOf(Duration.ZERO, Duration.ofDays(1))) { // also a file that was copied back with its time
            dir.written("a.unsaved", Duration.ofSeconds(5))
            val file = Files.writeString(dir.resolve("a"), new)
            Files.setLastModifiedTime(file, FileTime.from(Instant.now() - age))
            assertEquals(new, Files.readString(KeptFiles.readable(file)))
            assertEquals(listOf("a", "a.unsaved.old"), FailingDisk.names(dir))
            assertEquals("a.unsaved", Files.readString(dir.resolve("a.unsaved.old")))
            Files.delete(dir.resolve("a.unsaved.old"))
        }
        dir.written("a.unsaved", Duration.ofSeconds(5))
        KeptFiles.readable(dir.resolve("a"), private = true)
        assertEquals(listOf("a"), FailingDisk.names(dir))
    }

    @Test
    fun `a kill at any place of the write is noticed`(@TempDir dir: Path) {
        for (before in listOf("", "x", old, "$old, $old, $old, $old")) for (content in listOf(new, "less", "")) for (left in 0L..new.length + 2) {
            val file = Files.writeString(dir.resolve("a"), before)
            FailingDisk(dir).use {
                it.mounted = file
                it.left = content.length + left // the first part is for the temporary file
                it.dying = true
                try {
                    file.replace(content)
                } catch (_: IOException) {
                }
            }
            val read = Files.readString(KeptFiles.readable(file))
            assertTrue(read == content || read == before && left == 0L, "$before, $content, $left: $read")
            Files.list(dir).use { files -> files.toList() }.forEach(Files::delete)
        }
    }

    @Test
    fun `a save that failed leaves nothing for the next start`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a"), old)
        FailingDisk(dir).use {
            it.mounted = file
            it.left = new.length + 5L
            assertThrows(IOException::class.java) { file.replace() }
        }
        assertEquals(old, Files.readString(KeptFiles.readable(file)))
        assertEquals(listOf("a"), FailingDisk.names(dir))
    }

    @Test
    fun `only a system that locks open files is waited for, and only once`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a"), old)
        FailingDisk(dir).use {
            fun attempts(): Int {
                it.steps.clear()
                file.replace()
                return it.steps.indexOf("move") - 1 // the last one is that of the unfinished file
            }
            it.mounted = file
            it.locks = false
            assertEquals(1, attempts())
        }
        val held = Files.writeString(dir.resolve("b"), old)
        FailingDisk(dir).use {
            fun attempts(): Int {
                it.steps.clear()
                held.replace()
                return it.steps.indexOf("move") - 1
            }
            it.mounted = held
            assertEquals(listOf(6, 1, 1), List(3) { attempts() })
            it.mounted = null
            held.replace()
            it.mounted = held
            assertEquals(6, attempts()) // it could be moved again
        }
        assertEquals(new, Files.readString(held))
    }

    @Test
    fun `a deleted file does not come back`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a.json"), old)
        Files.writeString(dir.resolve("a.json.unsaved"), new)
        KeptFiles.delete(file)
        assertEquals(emptyList<Path>(), KeptFiles.unfinished(dir))
        assertEquals(emptyList<String>(), FailingDisk.names(dir))
    }

    @Test
    fun `what is set aside is what was read`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a"), old).permissions("r--------")
        assumeFalse(Files.isWritable(file)) // root
        Files.writeString(dir.resolve("a.unsaved"), new)
        Files.setLastModifiedTime(dir.resolve("a.unsaved"), FileTime.from(Instant.now() + Duration.ofSeconds(5)))
        assertEquals(new, Files.readString(KeptFiles.copy(file, ".corrupt")))
        assertEquals(new, Files.readString(KeptFiles.move(file, ".old")))
        assertEquals(listOf("a", "a.corrupt", "a.old"), FailingDisk.names(dir))
    }

    @Test
    fun `a private file and its copies are closed to other users at every save`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("a"), old)
        fun open() = file.permissions("rw-r--r--")
        open()
        KeptFiles.replace(file, byteArrayOf(1), private = true)
        assertEquals("rw-------", file.permissions())
        open()
        FailingDisk(dir).use {
            it.mounted = file
            KeptFiles.replace(file, byteArrayOf(2), private = true)
            assertEquals("rw-------", file.permissions())
            open()
            it.killed = file
            assertThrows(IOException::class.java) { KeptFiles.replace(file, byteArrayOf(3, 4, 5), private = true) }
        }
        assertEquals("rw-------", dir.resolve("a.unsaved").permissions())
        KeptFiles.readable(file)
        open()
        assertEquals("rw-------", KeptFiles.copy(file, ".corrupt", private = true).permissions())
        dir.resolve("a.corrupt").permissions("rw-r--r--") // of an earlier version
        assertEquals("rw-------", KeptFiles.copy(file, ".corrupt", private = true).permissions())
        open()
        assertEquals("rw-------", KeptFiles.move(file, ".newer", private = true).permissions())
    }

    @Test
    fun `only the newest kept file stays`(@TempDir dir: Path) {
        dir.written("a.corrupt", Duration.ofDays(2))
        dir.written("a.corrupt.1", Duration.ofDays(1))
        dir.written("a.corrupt.2", Duration.ofDays(3))
        for (name in listOf("a", "a.corrupt.txt", "a.newer", "b.corrupt")) dir.written(name, Duration.ZERO)
        KeptFiles.prune(dir.resolve("a"), ".corrupt")
        assertEquals(listOf("a", "a.corrupt.1", "a.corrupt.txt", "a.newer", "b.corrupt"), FailingDisk.names(dir))
    }

    @Test
    fun `the largest kept file stays when the newest is empty`(@TempDir dir: Path) {
        dir.written("a.corrupt", Duration.ofDays(3))
        dir.written("a.corrupt.1", Duration.ofDays(2))
        Files.write(dir.resolve("a.corrupt.2"), byteArrayOf())
        KeptFiles.prune(dir.resolve("a"), ".corrupt")
        assertEquals(listOf("a.corrupt.1", "a.corrupt.2"), FailingDisk.names(dir))
    }

    @Test
    fun `unfinished content that can not be read is not taken for a missing file`(@TempDir dir: Path) {
        val file = dir.resolve("a")
        val unsaved = Files.createDirectory(dir.resolve("a.unsaved")) // reading it fails
        assertEquals(unsaved, KeptFiles.readable(file))
        Files.write(file, byteArrayOf(0, 1))
        assertEquals(unsaved, KeptFiles.readable(file))
        Files.writeString(file, old)
        assertEquals(file, KeptFiles.readable(file))
    }
}
