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

package org.libreblock.client.server

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import org.libreblock.config.KeptFiles
import org.libreblock.config.SettingsNotices
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.Future

/** The saved servers in `servers.dat` (spec ui/multiplayer-realms section 1). */
class ServerList(val directory: Path = RunConfiguration.home) {
    private val servers: MutableList<ServerData> = ArrayList()
    private val hidden: MutableList<ServerData> = ArrayList()

    /** The file could neither be read nor kept: saving would lose it, until a load works. */
    private var blocked = false

    val file: Path get() = directory.resolve(FILE)
    val size get() = servers.size
    val visible: List<ServerData> get() = servers
    val hiddenServers: List<ServerData> get() = hidden

    operator fun get(index: Int) = servers[index]

    fun load() {
        servers.clear()
        hidden.clear()
        try {
            blocked = false
            if (Files.notExists(file)) return // not for a file that only can not be reached
            val root = InByteBuffer(Files.readAllBytes(file)).readNBTTag(false, true) as? Map<*, *> ?: throw IOException("Not a server list")
            for (entry in root["servers"] as? List<*> ?: return) {
                @Suppress("UNCHECKED_CAST")
                val nbt = entry as? Map<String, Any> ?: continue
                val server = ServerData.fromNbt(nbt)
                if ((nbt["hidden"] as? Number)?.toInt() ?: 0 != 0) hidden += server else servers += server
            }
        } catch (error: Throwable) {
            val kept = catchAll { KeptFiles.copy(file, ".corrupt") } // two saves would replace the backup too
            blocked = kept == null
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not load the server list: $error. ${if (kept == null) "Changes to it are not saved" else "The file was kept as $kept"}" }
            SettingsNotices += if (kept == null) SettingsNotices.Notice(SettingsNotices.UNREADABLE, FILE) else SettingsNotices.Notice(SettingsNotices.BROKEN, kept.fileName.toString())
        }
    }

    fun save() {
        if (blocked) return Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Not saving the server list: $file could not be read" }
        try {
            val list = ArrayList<Map<String, Any>>()
            for (server in servers) list += server.toNbt() + ("hidden" to 0.toByte())
            for (server in hidden) list += server.toNbt() + ("hidden" to 1.toByte())
            val buffer = OutByteBuffer()
            buffer.writeNBT(mapOf("servers" to list), compressed = false, named = true)
            Files.createDirectories(directory)
            val temp = KeptFiles.temporary(file)
            try {
                Files.write(temp, buffer.toArray())
                safeReplace(file, temp, directory.resolve(BACKUP))
            } finally {
                Files.deleteIfExists(temp)
            }
        } catch (error: Throwable) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not save the server list: $error" }
            SettingsNotices += SettingsNotices.notSaved(error)
        }
    }

    fun add(server: ServerData, hidden: Boolean) {
        if (!hidden) {
            servers += server
            return
        }
        this.hidden.add(0, server)
        while (this.hidden.size > MAX_HIDDEN) this.hidden.removeAt(this.hidden.lastIndex)
    }

    operator fun get(ip: String): ServerData? = servers.firstOrNull { it.ip == ip } ?: hidden.firstOrNull { it.ip == ip }

    fun unhide(ip: String): ServerData? {
        val index = hidden.indexOfFirst { it.ip == ip }
        if (index < 0) return null
        val server = hidden.removeAt(index)
        servers += server
        return server
    }

    fun remove(server: ServerData) {
        if (!servers.remove(server)) hidden.remove(server)
    }

    fun swap(first: Int, second: Int) {
        val server = servers[first]
        servers[first] = servers[second]
        servers[second] = server
        save()
    }

    /** Replaces the first entry with the same name and address and saves; nothing is inserted when none matches. */
    private fun replace(server: ServerData) {
        val match = servers.firstOrNull { it.name == server.name && it.ip == server.ip } ?: hidden.firstOrNull { it.name == server.name && it.ip == server.ip } ?: return
        match.copyFrom(server)
        save()
    }

    companion object {
        const val FILE = "servers.dat"
        const val BACKUP = "servers.dat_old"
        const val MAX_HIDDEN = 16
        private const val RETRIES = 10

        private val IO = ProfilingSources.newSingleThreadExecutor("Server list IO") { Thread(it, "Server list IO").apply { isDaemon = true } }

        /** Saves one entry on the background I/O queue (play `server_data`, resource pack and code of conduct decisions). */
        fun saveSingle(server: ServerData, directory: Path = RunConfiguration.home): Future<*> {
            val copy = ServerData(server.name, server.ip).apply { copyFrom(server) }
            return IO.submit {
                val list = ServerList(directory)
                list.load()
                list.replace(copy)
            }
        }

        private fun retry(action: () -> Boolean): Boolean {
            repeat(RETRIES) {
                if (runCatching(action).getOrDefault(false)) return true
            }
            return false
        }

        fun safeReplace(target: Path, temp: Path, backup: Path) {
            if (Files.exists(target)) {
                check(retry { Files.deleteIfExists(backup); true }) { "Could not delete $backup" }
                check(retry { Files.move(target, backup, StandardCopyOption.REPLACE_EXISTING); Files.exists(backup) }) { "Could not move $target to $backup" }
            }
            check(retry { Files.deleteIfExists(target); !Files.exists(target) }) { "Could not delete $target" }
            if (retry { Files.move(temp, target); Files.exists(target) }) return
            retry { Files.move(backup, target); Files.exists(target) }
            error("Could not move $temp to $target")
        }
    }
}
