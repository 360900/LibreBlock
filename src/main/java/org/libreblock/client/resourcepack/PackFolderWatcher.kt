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


package org.libreblock.client.resourcepack

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds
import java.nio.file.WatchService

/** Reports changes directly inside the pack folder and directly inside each of its direct subfolders (spec ui/pack-selection statement 35) */
class PackFolderWatcher(private val folder: Path) : AutoCloseable {
    private var service: WatchService? = try {
        Files.createDirectories(folder)
        FileSystems.getDefault().newWatchService().also { service ->
            register(service, folder)
            Files.newDirectoryStream(folder).use { entries -> for (entry in entries) if (Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) register(service, entry) }
        }
    } catch (error: Exception) {
        null
    }

    val watching get() = service != null

    private fun register(service: WatchService, directory: Path) {
        directory.register(service, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_DELETE, StandardWatchEventKinds.ENTRY_MODIFY)
    }

    /** Whether an event arrived since the last poll; a failed poll stops the watching */
    fun poll(): Boolean {
        val service = service ?: return false
        var changed = false
        try {
            while (true) {
                val key = service.poll() ?: break
                for (event in key.pollEvents()) {
                    changed = true
                    val created = (event.context() as? Path)?.takeIf { event.kind() == StandardWatchEventKinds.ENTRY_CREATE && key.watchable() == folder } ?: continue
                    val directory = folder.resolve(created)
                    if (Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) register(service, directory)
                }
                key.reset()
            }
        } catch (error: Exception) {
            close()
        }
        return changed
    }

    override fun close() {
        try {
            service?.close()
        } catch (error: Exception) {
        }
        service = null
    }
}
