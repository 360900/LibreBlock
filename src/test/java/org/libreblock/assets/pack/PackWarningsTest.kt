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

package org.libreblock.assets.pack

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PackWarningsTest {

    @Test
    fun `a warning is logged once until the pack changes`(@TempDir dir: Path) {
        val file = Files.writeString(dir.resolve("broken.zip"), "no zip")
        assertTrue(PackWarnings.warn(file, "a"))
        assertFalse(PackWarnings.warn(file, "a"))
        assertTrue(PackWarnings.warn(file, "b"))
        Files.writeString(file, "still no zip")
        assertTrue(PackWarnings.warn(file, "a"))

        val folder = Files.createDirectory(dir.resolve("folder"))
        val meta = Files.writeString(folder.resolve("pack.mcmeta"), "{")
        assertTrue(PackWarnings.warn(folder, "a"))
        assertFalse(PackWarnings.warn(folder, "a"))
        Files.writeString(meta, "{{")
        assertTrue(PackWarnings.warn(folder, "a"))
    }

    @Test
    fun `only the packs warned about last are remembered`(@TempDir dir: Path) {
        val files = List(300) { dir.resolve("$it.zip") }
        for (file in files) assertTrue(PackWarnings.warn(file, "a"))
        assertFalse(PackWarnings.warn(files.last(), "a"))
        assertTrue(PackWarnings.warn(files.first(), "a"))
    }

    @Test
    fun `reading an unreadable pack warns through the filter`(@TempDir dir: Path) {
        val data = """{"pack": """
        val folder = TestPacks.directory(dir.resolve("pack"), mapOf("pack.mcmeta" to data))
        val messages = ArrayList<String>()
        assertNull(PackMetadata.read(data.toByteArray(), folder.toString()) { messages += it })
        assertNull(PackSources.readMetadata(folder, PackType.RESOURCES))
        assertFalse(PackWarnings.warn(folder, messages.single()))
    }
}
