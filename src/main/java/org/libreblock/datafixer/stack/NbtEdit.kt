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

package org.libreblock.datafixer.stack

import java.math.BigInteger

/** Helpers over a mutable copy of an NBT tree. */
typealias MutableNbt = MutableMap<String, Any>

@Suppress("UNCHECKED_CAST")
internal val Any?.compound: MutableNbt? get() = this as? MutableNbt

@Suppress("UNCHECKED_CAST")
internal val Any?.list: MutableList<Any>? get() = this as? MutableList<Any>

/** A deep mutable copy, without nulls. */
internal fun mutable(value: Any?): Any? = when (value) {
    is Map<*, *> -> LinkedHashMap<String, Any>().also { for ((key, entry) in value) it[key.toString()] = mutable(entry) ?: continue }
    is List<*> -> value.mapNotNullTo(ArrayList<Any>()) { mutable(it) }
    else -> value
}

/** What NBT can hold: booleans as bytes, and lists of one type, where a text among compounds becomes a text compound. */
internal fun storable(value: Any): Any = when (value) {
    is Boolean -> (if (value) 1 else 0).toByte()
    is BigInteger -> value.toLong()
    is Map<*, *> -> value.entries.associateTo(LinkedHashMap<String, Any>()) { it.key.toString() to storable(it.value!!) }
    is List<*> -> value.map { storable(it!!) }.let { list -> if (list.distinctBy { it::class }.size <= 1) list else list.map(::textCompound) }
    else -> value
}

private fun textCompound(value: Any): Any = when (value) {
    is Map<*, *> -> value
    is List<*> -> mapOf("text" to "", "extra" to value)
    else -> mapOf("text" to value.toString())
}

internal fun identifier(value: Any?): String? = (value as? String)?.let { if (':' in it) it else "minecraft:$it" }

internal fun truthy(value: Any?) = when (value) {
    is Boolean -> value
    is Number -> value.toDouble() != 0.0
    else -> false
}

internal fun MutableNbt.double(key: String) = (this[key] as? Number)?.toDouble() ?: 0.0
internal fun MutableNbt.int(key: String) = (this[key] as? Number)?.toInt() ?: 0

internal fun MutableNbt.rename(from: String, to: String) {
    this[to] = remove(from) ?: return
}

internal fun MutableNbt.renameAll(vararg names: Pair<String, String>) {
    for ((from, to) in names) rename(from, to)
}

internal fun MutableNbt.child(key: String): MutableNbt = this[key].compound ?: LinkedHashMap<String, Any>().also { this[key] = it }
