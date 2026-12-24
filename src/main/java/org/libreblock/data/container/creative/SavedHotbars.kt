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

package org.libreblock.data.container.creative

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.config.KeptFiles
import org.libreblock.config.ParseErrors
import org.libreblock.config.SettingsNotices
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.HashNode
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.floor

/** The saved hotbars in `hotbar.nbt` (ui/creative-inventory rules 40 to 42), loaded once on first use. */
class SavedHotbars(val path: Path) {
    private var hotbars: Array<List<Map<String, Any>>>? = null

    /** The file was upgraded: the next save keeps it as `.bak`. */
    private var backup = false

    /** The file as it was read or written last: another client may have changed it since. */
    private var content: ByteArray? = null

    /** The file of an old version, set aside: a new one gets its permissions. */
    private var replaced: Path? = null

    /** The file could not be read, or was damaged and could not be kept: saving would lose it. */
    private var blocked = false

    /** The file is damaged and was kept, but not replaced yet. */
    private var damaged = false

    @Synchronized
    private fun load(): Array<List<Map<String, Any>>> = hotbars ?: KeptFiles.exclusive(path) {
        val loaded = read() ?: Array(HOTBARS) { EMPTY }
        hotbars = loaded
        if (damaged) trySave() // or the next start finds and reports the same file
        loaded
    }

    /** The hotbars of the file; null without any. */
    private fun read(): Array<List<Map<String, Any>>>? {
        blocked = false
        backup = false
        damaged = false
        content = null
        val source = KeptFiles.readable(path)
        if (Files.notExists(source)) return null
        val bytes = try {
            Files.readAllBytes(source)
        } catch (error: IOException) { // may be healthy
            blocked = true
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not read the saved hotbars: $error" }
            SettingsNotices += SettingsNotices.Notice(SettingsNotices.UNREADABLE, path.fileName.toString())
            return null
        }
        try {
            content = bytes
            @Suppress("UNCHECKED_CAST")
            val root = InByteBuffer(bytes).readNBTTag(false, true) as Map<String, Any>
            val version = version(root[DATA_VERSION])
            if (version < HotbarFixer.MINIMUM) {
                val kept = KeptFiles.move(path, ".old")
                replaced = kept
                Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Saved hotbars are from data version $version, before item components; moved them to $kept and starting empty" }
                SettingsNotices += SettingsNotices.Notice(SettingsNotices.OLDER, kept.fileName.toString())
                return null
            }
            backup = version != VERSION
            if (version > VERSION) Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Saved hotbars are from a newer version ($version), reading them without upgrade" }
            val values = List(HOTBARS) { HotbarFixer.upgrade(root[it.toString()], version) }
            if (!values.all(::complete)) {
                Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Leaving out damaged saved hotbars" }
                keep(SettingsNotices.DROPPED)
            }
            return Array(HOTBARS) { read(values[it]) }
        } catch (error: Throwable) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not load saved hotbars: ${ParseErrors.describe(error)}" }
            keep(SettingsNotices.BROKEN)
            return null
        }
    }

    private fun keep(notice: String) {
        val kept = catchAll { KeptFiles.copy(path, BACKUP) }
        blocked = kept == null
        damaged = kept != null
        SettingsNotices += if (kept == null) SettingsNotices.Notice(SettingsNotices.UNREADABLE, path.fileName.toString()) else SettingsNotices.Notice(notice, kept.fileName.toString())
    }

    /** Reads the file again when another client changed it, or it could not be read. */
    private fun refresh() {
        load()
        val bytes = catchAll { Files.readAllBytes(KeptFiles.readable(path)) }
        if (blocked || !bytes.contentEquals(content)) read()?.let { hotbars = it }
    }

    /** Rule 42. */
    fun isEmpty(index: Int) = load()[index].all { it.isEmpty() }

    /** The stacks of hotbar [index]; a stack that fails to parse is empty (rule 41). */
    fun get(index: Int, registries: Registries): List<ItemStack?> = load()[index].map { decode(it, registries) }

    /** False when the file could not be written. */
    @Synchronized
    fun set(index: Int, stacks: List<ItemStack?>, registries: Registries): Boolean = KeptFiles.exclusive(path) {
        refresh()
        load()[index] = List(SLOTS) { encode(stacks.getOrNull(it), registries) }
        !blocked && trySave()
    }

    private fun trySave(): Boolean = try {
        save()
        true
    } catch (error: IOException) {
        Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not save hotbars: $error" }
        SettingsNotices += SettingsNotices.notSaved(error)
        false
    }

    private fun save() {
        val root = LinkedHashMap<String, Any>()
        root[DATA_VERSION] = VERSION
        load().forEachIndexed { index, hotbar -> root[index.toString()] = hotbar }
        val buffer = OutByteBuffer()
        buffer.writeNBT(root, false, true)
        val bytes = buffer.toArray()
        Files.createDirectories(path.parent)
        if (backup && Files.exists(path)) KeptFiles.copy(path, BACKUP)
        backup = false
        KeptFiles.replace(path, bytes, like = replaced)
        damaged = false
        content = bytes
    }

    companion object {
        const val HOTBARS = 9
        const val SLOTS = 9
        const val VERSION = 5136
        const val DATA_VERSION = "DataVersion"
        private const val BACKUP = ".bak"
        private val EMPTY = List(SLOTS) { emptyMap<String, Any>() }

        val DEFAULT by lazy { SavedHotbars(RunConfiguration.home / "hotbar.nbt") }

        const val DEFAULT_VERSION = 1343

        /** The root's data version (spec other/gaps-9 statement 13.2): any number, floored and saturated, else 1343. */
        fun version(value: Any?): Int = when (value) {
            is Double -> floor(value).toInt()
            is Float -> floor(value).toInt()
            is Long -> value.toInt()
            is Number -> value.toInt()
            else -> DEFAULT_VERSION
        }

        /** Whether [read] takes all of [value]; an empty list has nothing to lose. */
        private fun complete(value: Any?) = value == null || value is List<*> && (value.isEmpty() || value.size == SLOTS && value.all { it is Map<*, *> })

        /** A missing key or a list whose size is not 9 gives an empty hotbar (rule 41). */
        @Suppress("UNCHECKED_CAST")
        fun read(value: Any?): List<Map<String, Any>> {
            val list = value as? List<*> ?: return EMPTY
            if (list.size != SLOTS) return EMPTY
            return list.map { it as? Map<String, Any> ?: emptyMap() }
        }

        /** Rule 40: a stack that fails to encode is the empty compound. */
        fun encode(stack: ItemStack?, registries: Registries): Map<String, Any> {
            if (stack == null) return emptyMap()
            return try {
                val nbt = linkedMapOf<String, Any>("id" to stack.item.identifier.toString(), "count" to stack.count)
                @Suppress("UNCHECKED_CAST")
                val components = nbt(ComponentDataForm.patch(stack.components, registries)) as Map<String, Any>
                if (components.isNotEmpty()) nbt["components"] = components
                nbt
            } catch (error: Throwable) {
                emptyMap()
            }
        }

        fun decode(nbt: Map<String, Any>, registries: Registries): ItemStack? {
            if (nbt.isEmpty()) return null
            return try {
                val item = registries.item[(nbt["id"] as String).toResourceLocation()] ?: return null
                val count = (nbt["count"] as Number?)?.toInt() ?: 1
                if (count !in 1..99) return null
                @Suppress("UNCHECKED_CAST")
                val components = (nbt["components"] as Map<String, Any>?)?.let { TextComponentDecoder.strict { ComponentDataFormReader.patch(it, registries, aliases = true) } } ?: ItemComponents.EMPTY
                ItemStack(item, count, components = components)
            } catch (error: Throwable) {
                Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Leaving out a saved hotbar stack: ${ParseErrors.describe(error)}" }
                null
            }
        }

        private fun nbt(node: HashNode): Any = when (node) {
            HashNode.Empty -> emptyMap<String, Any>()
            is HashNode.MapNode -> node.entries.associateTo(LinkedHashMap()) { (key, value) -> (key as HashNode.StringNode).value to nbt(value) }
            is HashNode.ListNode -> node.elements.map { nbt(it) }
            is HashNode.ByteNode -> node.value
            is HashNode.ShortNode -> node.value
            is HashNode.IntNode -> node.value
            is HashNode.LongNode -> node.value
            is HashNode.FloatNode -> node.value
            is HashNode.DoubleNode -> node.value
            is HashNode.StringNode -> node.value
            is HashNode.BooleanNode -> (if (node.value) 1 else 0).toByte()
            is HashNode.ByteListNode -> node.value
            is HashNode.IntListNode -> node.value
            is HashNode.LongListNode -> node.value
        }
    }
}
