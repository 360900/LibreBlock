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

package org.libreblock.data.entities.block

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.tag.NBTUtil.listCast
import kotlin.math.floor

/** Plain value reads for block entity NBT (block/entities, Loading). */
object BlockEntityNbt {

    fun JsonObject.int(key: String, default: Int): Int {
        val value = this[key] ?: return default
        if (value !is Number) return default
        if (value is Float || value is Double) {
            if (value.toDouble().isNaN()) return 0
            val floor = floor(value.toDouble())
            return floor.coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble()).toInt()
        }
        return value.toInt()
    }

    fun JsonObject.long(key: String, default: Long): Long {
        val value = this[key] ?: return default
        if (value !is Number) return default
        if (value is Float || value is Double) {
            if (value.toDouble().isNaN()) return 0
            val floor = floor(value.toDouble())
            return floor.coerceIn(Long.MIN_VALUE.toDouble(), Long.MAX_VALUE.toDouble()).toLong()
        }
        return value.toLong()
    }

    fun JsonObject.short(key: String, default: Short): Short {
        val value = this[key] ?: return default
        if (value !is Number) return default
        if (value is Float || value is Double) return value.floorIn(Short.MIN_VALUE.toDouble(), Short.MAX_VALUE.toDouble()).toInt().toShort()
        return value.toShort()
    }

    fun JsonObject.byte(key: String, default: Byte): Byte {
        val value = this[key] as? Number ?: return default
        if (value is Float || value is Double) return value.floorIn(Byte.MIN_VALUE.toDouble(), Byte.MAX_VALUE.toDouble()).toInt().toByte()
        return value.toByte()
    }

    fun JsonObject.float(key: String, default: Float): Float = (this[key] as? Number)?.toFloat() ?: default

    fun JsonObject.double(key: String, default: Double): Double = (this[key] as? Number)?.toDouble() ?: default

    fun JsonObject.boolean(key: String, default: Boolean): Boolean {
        val value = this[key] as? Number ?: return default
        if (value is Float || value is Double) return value.floorIn(Byte.MIN_VALUE.toDouble(), Byte.MAX_VALUE.toDouble()).toInt() != 0
        return value.toByte().toInt() != 0
    }

    private fun Number.floorIn(min: Double, max: Double): Double {
        val value = toDouble()
        if (value.isNaN()) return 0.0
        return floor(value).coerceIn(min, max)
    }

    fun JsonObject.string(key: String, default: String): String = this[key] as? String ?: default

    fun JsonObject.stringOrNull(key: String): String? = this[key] as? String

    fun JsonObject.map(key: String): JsonObject? = this[key]?.toJsonObject()

    fun JsonObject.list(key: String): List<Any?>? = this[key]?.listCast<Any?>()

    fun JsonObject.intArray(key: String): IntArray? = (this[key] as? IntArray)?.copyOf()

    /** The text of a field, null when it is absent or does not decode. */
    fun text(session: PlaySession, value: Any?): ChatComponent? = try {
        value?.let { NbtComponents.of(it, session.languageView, session.registries) }
    } catch (error: Exception) {
        Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not read block entity text: $error" }
        null
    }

    fun JsonObject.stringList(key: String): List<String>? = this[key]?.listCast<Any?>()?.mapNotNull { it as? String }

    fun JsonObject.blockEntityComponents(session: PlaySession): ItemComponents {
        val data = map("components") ?: return ItemComponents.EMPTY
        val added = LinkedHashMap<ResourceLocation, Any?>()
        val removed = LinkedHashSet<ResourceLocation>()
        for ((key, value) in data) {
            val type = key.toResourceLocation()
            if (value == null) removed += type else added[type] = value
        }
        return ItemComponents(added, removed)
    }

    /** An NBT item stack: `id`, `count` and the `components` patch. */
    fun itemStack(session: PlaySession, tag: Any?): ItemStack? {
        val data = tag?.toJsonObject() ?: return null
        val item = when (val id = data["id"]) {
            is String -> session.registries.item[id.toResourceLocation()]
            is Number -> session.registries.item[id.toInt()]
            else -> null
        } ?: return null
        val count = data.int("count", 1).takeIf { it in 1..99 } ?: return null
        return ItemStack(item, count, components = data.itemComponents(session))
    }

    fun itemTemplate(session: PlaySession, tag: Any?): ItemStack? {
        if (tag is String) {
            val item = session.registries.item[tag.toResourceLocation()] ?: return null
            return ItemStack(item)
        }
        return itemStack(session, tag)
    }


    private fun JsonObject.itemComponents(session: PlaySession): ItemComponents {
        val data = map("components") ?: return ItemComponents.EMPTY
        val added = LinkedHashMap<ResourceLocation, Any?>()
        val removed = LinkedHashSet<ResourceLocation>()
        for ((key, value) in data) {
            if (key.startsWith("!")) {
                removed += key.substring(1).toResourceLocation()
                continue
            }
            val type = key.toResourceLocation()
            if (value == null) removed += type else added[type] = value
        }
        return ItemComponents(added, removed, dataForm = true)
    }
}
