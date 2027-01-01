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

package org.libreblock.util.nbt

import org.libreblock.commands.arguments.CommandSyntaxError
import org.libreblock.commands.arguments.SnbtGrammar
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.util.nbt.tag.NBTTagTypes
import org.libreblock.util.nbt.tag.NBTUtil.nbtType

/** NBT values as item components read them: one-empty-key list elements unwrapped and negative zero dropped. */
object ItemNbt {

    fun read(buffer: InByteBuffer, maxBytes: Int = 2097152, maxDepth: Int = 512, accounted: Boolean = true): Any? {
        val value = buffer.readNbt(maxBytes, maxDepth, accounted)
        require(value != null) { "Empty NBT where a value is required" }
        return normalize(value)
    }

    fun write(buffer: OutByteBuffer, value: Any?) = buffer.writeNBTTag(prepare(value) ?: throw IllegalArgumentException("Null NBT value"))

    fun normalize(value: Any?, dropNegativeZero: Boolean = true): Any? = when (value) {
        is Float -> if (dropNegativeZero && value == 0.0f && 1.0f / value < 0) 0.0f else value
        is Double -> if (dropNegativeZero && value == 0.0 && 1.0 / value < 0) 0.0 else value
        is Map<*, *> -> {
            val out = linkedMapOf<String, Any>()
            for ((key, child) in value) out[key.toString()] = normalize(child, dropNegativeZero) ?: continue
            out
        }

        is List<*> -> value.map { element ->
            val item = if (element is Map<*, *> && isOneKeyCompound(element)) element.values.first() else element
            normalize(item, dropNegativeZero) ?: throw IllegalArgumentException("Empty NBT value")
        }

        else -> value
    }

    /** Writes lists with the shared type, or compound with one-empty-key wrapping for mixed elements. */
    fun prepare(value: Any?): Any? = when (value) {
        is Map<*, *> -> {
            val out = linkedMapOf<String, Any>()
            for ((key, child) in value) out[key.toString()] = prepare(child) ?: continue
            out
        }

        is List<*> -> {
            val elements = value.map { prepare(it) ?: throw IllegalArgumentException("Empty NBT value") }
            if (elements.isEmpty()) return elements
            val shared = elements.first().nbtType
            val homogeneous = elements.all { it.nbtType == shared }
            if (!homogeneous) {
                return elements.map { if (isPlainCompound(it)) it else mapOf("" to it) }
            }
            if (shared == NBTTagTypes.COMPOUND) {
                return elements.map { if (isOneKeyCompound(it)) mapOf("" to it) else it }
            }
            elements
        }

        is Boolean -> (if (value) 1 else 0).toByte()
        else -> value
    }

    private fun isPlainCompound(value: Any?) = value is Map<*, *> && !isOneKeyCompound(value)

    private fun isOneKeyCompound(value: Any?) = value is Map<*, *> && value.size == 1 && value.keys.first() == ""

    /** Reads a compound tag, rejecting any other tag type. */
    fun readCompound(buffer: InByteBuffer): Map<String, Any> {
        val value = read(buffer)
        require(value is Map<*, *>) { "Expected a compound tag" }
        return value.entries.associate { it.key.toString() to (it.value ?: throw IllegalArgumentException("Null NBT")) }
    }

    /** The compound of SNBT [text], read with the command grammar. */
    fun snbtCompound(text: String): Map<*, *> {
        val value = try {
            SnbtGrammar.parseFull(text)
        } catch (error: CommandSyntaxError) {
            throw IllegalArgumentException("Invalid SNBT: ${error.message}", error)
        }
        return value as? Map<*, *> ?: throw IllegalArgumentException("SNBT is not a compound")
    }

    /**
     * The compound of predicate SNBT [text]. A decoded predicate is kept as the text [Snbt.write] gives and read again to be written or hashed, so
     * such text reads back exactly, even where the grammar has no form for it (empty keys, not-a-number, infinities).
     */
    fun predicateCompound(text: String): Map<*, *> {
        val written = try {
            Snbt.read(text) as? Map<*, *>
        } catch (_: RuntimeException) {
            null
        }
        return written?.takeIf { Snbt.write(it) == text } ?: snbtCompound(text)
    }

    /** Reads a String tag holding compound SNBT, or a compound tag. */
    fun readCompoundOrSnbt(buffer: InByteBuffer): Map<String, Any> {
        val value = read(buffer)
        return when (value) {
            is String -> normalize(snbtCompound(value)) as Map<String, Any>
            is Map<*, *> -> value.entries.associate { it.key.toString() to (it.value ?: throw IllegalArgumentException("Null NBT")) }
            else -> throw IllegalArgumentException("Expected a compound or SNBT string")
        }
    }
}
