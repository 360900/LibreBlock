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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Duration
import java.time.Instant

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
}
