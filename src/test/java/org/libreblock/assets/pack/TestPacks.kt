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

package org.libreblock.assets.pack

import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object TestPacks {
    const val META = """{"pack": {"description": "d", "min_format": 104, "max_format": 104}}"""

    fun meta(pack: String = """"min_format": 104, "max_format": 104""", extra: String = "") = """{"pack": {"description": "d", $pack}$extra}"""

    fun zip(file: Path, files: Map<String, String>): Path {
        Files.createDirectories(file.parent)
        ZipOutputStream(Files.newOutputStream(file)).use { zip ->
            for ((name, content) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }

    fun directory(root: Path, files: Map<String, String>): Path {
        for ((name, content) in files) {
            val file = root.resolve(name)
            Files.createDirectories(file.parent)
            Files.writeString(file, content)
        }
        return root
    }
}
