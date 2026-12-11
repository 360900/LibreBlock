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

package org.libreblock.gui.rendering.gui.gui.screen.title.mods

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds
import java.nio.file.WatchService

/** Watches the pack folder; [changed] is true once 20 ticks passed after the last detected change */
class PackFolderWatcher(folder: Path) : AutoCloseable {
    private val service: WatchService? = try {
        Files.createDirectories(folder)
        FileSystems.getDefault().newWatchService().also { folder.register(it, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_DELETE, StandardWatchEventKinds.ENTRY_MODIFY) }
    } catch (error: Exception) {
        null
    }
    private var countdown = -1

    fun changed(): Boolean {
        val service = service ?: return false
        try {
            while (true) {
                val key = service.poll() ?: break
                if (key.pollEvents().isNotEmpty()) countdown = DELAY
                key.reset()
            }
        } catch (error: Exception) {
            return false
        }
        if (countdown < 0) return false
        if (countdown-- > 0) return false
        return true
    }

    override fun close() {
        try {
            service?.close()
        } catch (error: Exception) {
        }
    }

    companion object {
        const val DELAY = 20
    }
}
