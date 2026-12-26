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
import org.libreblock.config.ParseErrors
import org.libreblock.config.SaveQueue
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
import java.util.concurrent.Future

/** The saved servers in `servers.dat` (spec ui/multiplayer-realms section 1). */
class ServerList(val directory: Path = RunConfiguration.home) {
    private val servers: MutableList<ServerData> = ArrayList()
    private val hidden: MutableList<ServerData> = ArrayList()

    /** The file could not be read, or was damaged and could not be kept: saving would lose it, until a later save can read it. */
    private var blocked = false

    /** The backup is better than the damaged file: it stays until the file is replaced. */
    private var damaged = false

    /** The file as it was loaded or saved last, and its entries. */
    private var content: ByteArray? = null
    private var known: Map<Key, Entry> = emptyMap()

    val file: Path get() = directory.resolve(FILE)
    val size get() = servers.size
    val visible: List<ServerData> get() = servers
    val hiddenServers: List<ServerData> get() = hidden

    operator fun get(index: Int) = servers[index]

    private class Content(val visible: List<ServerData>, val hidden: List<ServerData>, val complete: Boolean)

    private fun parse(bytes: ByteArray): Content {
        val root = InByteBuffer(bytes).readNBTTag(false, true) as? Map<*, *> ?: throw IOException("Not a server list")
        val entries = root["servers"].let { it as? List<*> ?: if (it == null) emptyList<Any>() else throw IOException("The servers are not a list") }
        val visible = ArrayList<ServerData>()
        val hidden = ArrayList<ServerData>()
        var complete = true
        for (entry in entries) {
            @Suppress("UNCHECKED_CAST")
            val nbt = entry as? Map<String, Any>
            if (nbt == null || nbt["name"].let { it != null && it !is String } || nbt["ip"].let { it != null && it !is String }) complete = false
            if (nbt == null) continue
            val server = ServerData.fromNbt(nbt)
            if ((nbt["hidden"] as? Number)?.toInt() ?: 0 != 0) hidden += server else visible += server
        }
        return Content(visible, hidden, complete)
    }

    private fun use(content: Content) {
        servers += content.visible
        hidden += content.hidden
    }

    fun load() {
        servers.clear()
        hidden.clear()
        blocked = false
        damaged = false
        content = null
        known = emptyMap()
        val backup = directory.resolve(BACKUP)
        val waiting = SaveQueue.instance.waiting(this.file)
        val file = if (waiting == null) KeptFiles.readable(file) else file
        val source = if (waiting == null && Files.notExists(file)) backup else file // not for a file that only can not be reached
        if (waiting == null && Files.notExists(source)) return
        val bytes = try {
            waiting ?: Files.readAllBytes(source)
        } catch (error: IOException) { // may be healthy
            unreadable(source, error)
            catchAll { parse(Files.readAllBytes(backup)) }?.let(::use)
            known = snapshot()
            return
        }
        if (source == file) content = bytes
        try {
            val parsed = parse(bytes)
            use(parsed)
            if (!parsed.complete) keep(source, IOException("Some entries can not be read"), SettingsNotices.DROPPED)
        } catch (error: Throwable) {
            if (source == file) catchAll { parse(Files.readAllBytes(backup)) }?.let(::use)
            keep(source, error, if (size + hidden.size > 0) SettingsNotices.DROPPED else SettingsNotices.BROKEN)
        }
        known = snapshot()
        if (damaged && !blocked) save() // or the next start finds and reports the same file
    }

    private fun unreadable(file: Path, error: IOException) {
        blocked = true
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read the server list, changes to it are not saved: $error" }
        SettingsNotices += SettingsNotices.Notice(SettingsNotices.UNREADABLE, file.fileName.toString())
    }

    private fun keep(file: Path, error: Throwable, notice: String) {
        val kept = catchAll { KeptFiles.copy(file, ".corrupt") } // two saves would replace the backup too
        if (kept == null) blocked = true
        damaged = true
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not load the server list: ${ParseErrors.describe(error)}. ${if (kept == null) "Changes to it are not saved" else "The file was kept as $kept"}" }
        SettingsNotices += if (kept == null) SettingsNotices.Notice(SettingsNotices.UNREADABLE, file.fileName.toString()) else SettingsNotices.Notice(notice, kept.fileName.toString())
    }

    /** An entry by its name and address; [number] tells apart entries that share both. */
    private data class Key(val name: String, val ip: String, val number: Int)

    private class Entry(val server: ServerData, val nbt: Map<String, Any>, val hidden: Boolean)

    private fun entries(visible: List<ServerData>, hidden: List<ServerData>): Map<Key, Entry> {
        val entries = LinkedHashMap<Key, Entry>()
        fun add(server: ServerData, hidden: Boolean) {
            var number = 0
            while (Key(server.name, server.ip, number) in entries) number++
            entries[Key(server.name, server.ip, number)] = Entry(server, server.toNbt(), hidden)
        }
        for (server in visible) add(server, false)
        for (server in hidden) add(server, true)
        return entries
    }

    private fun snapshot() = entries(servers, hidden)

    /** Takes over what another client saved since the load. */
    private fun merge() {
        val waiting = SaveQueue.instance.waiting(file)
        if (waiting == null && Files.notExists(KeptFiles.readable(file))) return
        val bytes = try {
            waiting ?: SaveQueue.instance.read(file)
        } catch (error: IOException) {
            return unreadable(file, error)
        }
        if (!bytes.contentEquals(content)) merge(bytes)
    }

    /** Takes over the changes in [bytes]: each field, place and entry that is as it was loaded here becomes what it is there. */
    private fun merge(bytes: ByteArray) {
        val content = content
        this.content = bytes // also when the save fails: the next one compares with what was taken over
        val parsed = catchAll { parse(bytes) } ?: return keep(file, IOException("Damaged since it was loaded"), SettingsNotices.DROPPED).also { if (blocked) this.content = content }
        if (!parsed.complete) keep(file, IOException("Some entries can not be read"), SettingsNotices.DROPPED)
        val own = snapshot()
        val other = entries(parsed.visible, parsed.hidden)
        val merged = HashMap<Key, Entry>()
        for ((key, entry) in own) {
            val known = known[key]
            val there = other[key]
            merged[key] = when {
                there != null -> {
                    entry.server.copyFrom(ServerData.fromNbt(merge(entry.nbt, known?.nbt, there.nbt)))
                    Entry(entry.server, entry.nbt, when {
                        known == null -> entry.hidden && there.hidden // a joined server is added hidden, but one the player added stays in sight
                        entry.hidden == known.hidden -> there.hidden
                        else -> entry.hidden
                    })
                }
                // Deleted or renamed there; a ping changes the icon by itself.
                known != null && entry.hidden == known.hidden && entry.nbt - ICON == known.nbt - ICON -> continue
                else -> entry
            }
        }
        for ((key, entry) in other) if (key !in own && key !in known) merged[key] = entry
        for ((list, hidden) in listOf(servers to false, this.hidden to true)) {
            fun Map<Key, Entry>.order() = filterValues { it.hidden == hidden }.keys.toList()
            val order = order(own.order(), known.order(), other.order()) { merged[it]?.hidden == hidden }
            list.clear()
            order.mapTo(list) { merged.getValue(it).server }
        }
        trim()
        known = other
    }

    /** [own], made from [base], with what [other] changed since. */
    private fun merged(base: ByteArray?, own: ByteArray, other: ByteArray?): ByteArray {
        if (other == null) return own
        val list = ServerList(directory)
        list.use(parse(own))
        list.known = base?.let { catchAll { parse(it) } }?.let { entries(it.visible, it.hidden) } ?: emptyMap()
        list.merge(other)
        if (list.blocked) throw IOException("The damaged server list can not be kept")
        return list.bytes()
    }

    /** The fields of [own], but those that are as they were [known] from [other]. */
    private fun merge(own: Map<String, Any>, known: Map<String, Any>?, other: Map<String, Any>): Map<String, Any> {
        val merged = LinkedHashMap(own)
        for (field in own.keys + other.keys) {
            if (own[field] != known?.get(field)) continue
            other[field]?.let { merged[field] = it } ?: merged.remove(field)
        }
        return merged
    }

    /** The keys to [keep] of both lists: in the order of [other] unless this client moved some, each one that only the second list has next to its neighbour there. */
    private fun order(own: List<Key>, known: List<Key>, other: List<Key>, keep: (Key) -> Boolean): List<Key> {
        val moved = own.filter { it in known } != known.filter { it in own }
        val order = (if (moved) own else other).filterTo(ArrayList(), keep)
        val second = (if (moved) other else own).filter(keep)
        // Behind the last common one are the entries added at the end.
        val end = second.indexOfLast { it in order }
        for ((index, key) in second.withIndex()) {
            if (key in order) continue
            if (index > end) order += key else order.add(if (index == 0) 0 else order.indexOf(second[index - 1]) + 1, key)
        }
        return order
    }

    private fun trim() {
        while (hidden.size > MAX_HIDDEN) hidden.removeAt(hidden.lastIndex)
    }

    /** One save after the other, also of the lists of other threads: each starts from what the one before wrote. */
    fun save() = synchronized(LOCK, ::write)

    private fun write() {
        if (blocked) { // read and kept again below
            blocked = false
            content = null
        }
        try {
            merge()
            if (blocked) return
            val bytes = bytes()
            SaveQueue.instance.save(file, bytes, content, ::merged, done = ::saved, write = ::replace)
            damaged = false
            content = bytes
            known = snapshot()
        } catch (error: Throwable) {
            saved(error)
        }
    }

    private fun bytes(): ByteArray {
        val list = ArrayList<Map<String, Any>>()
        for (server in servers) list += server.toNbt() + ("hidden" to 0.toByte())
        for (server in hidden) list += server.toNbt() + ("hidden" to 1.toByte())
        val buffer = OutByteBuffer()
        buffer.writeNBT(mapOf("servers" to list), compressed = false, named = true)
        return buffer.toArray()
    }

    private fun saved(error: Throwable?) {
        if (error != null) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not save the server list: $error" }
        SettingsNotices.saved(file, error)
    }

    private fun replace(bytes: ByteArray) {
        Files.createDirectories(directory)
        val source = KeptFiles.readable(file)
        if (Files.exists(source) && catchAll { parse(Files.readAllBytes(source)).complete } == true) try {
            retry { KeptFiles.copy(source, directory.resolve(BACKUP)) }
        } catch (error: IOException) {
            if (Files.isWritable(directory)) throw error // else only the backup stays an older one
        }
        KeptFiles.replace(file, bytes, sync = true)
    }

    fun add(server: ServerData, hidden: Boolean) {
        if (!hidden) {
            servers += server
            return
        }
        this.hidden.add(0, server)
        trim()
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
        private const val ICON = "icon"

        /** Not the lock of the file, which a slow disk holds. */
        private val LOCK = Any()

        private val IO = ProfilingSources.newSingleThreadExecutor("Server list IO") { Thread(it, "Server list IO").apply { isDaemon = true } }

        /** Saves one entry on the background I/O queue (play `server_data`, resource pack and code of conduct decisions). */
        fun saveSingle(server: ServerData, directory: Path = RunConfiguration.home): Future<*> {
            val copy = ServerData(server.name, server.ip).apply { copyFrom(server) }
            return IO.submit {
                val list = ServerList(directory)
                synchronized(LOCK) {
                    list.load()
                    list.replace(copy)
                }
            }
        }

        private fun retry(action: () -> Unit) {
            repeat(RETRIES - 1) { if (runCatching(action).isSuccess) return }
            action()
        }
    }
}
