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

package org.libreblock.protocol.protocol.buffers.codec

import java.util.zip.CRC32C

/** The canonical tree a component's data form hashes as. */
sealed interface HashNode {
    data object Empty : HashNode
    data class MapNode(val entries: List<Pair<HashNode, HashNode>>) : HashNode
    data class ListNode(val elements: List<HashNode>) : HashNode
    data class ByteNode(val value: Byte) : HashNode
    data class ShortNode(val value: Short) : HashNode
    data class IntNode(val value: Int) : HashNode
    data class LongNode(val value: Long) : HashNode
    data class FloatNode(val value: Float) : HashNode
    data class DoubleNode(val value: Double) : HashNode
    data class StringNode(val value: String) : HashNode
    data class BooleanNode(val value: Boolean) : HashNode
    data class ByteListNode(val value: ByteArray) : HashNode
    data class IntListNode(val value: IntArray) : HashNode
    data class LongListNode(val value: LongArray) : HashNode

    companion object {
        fun of(value: Any?): HashNode = when (value) {
            null, Unit -> Empty
            is HashNode -> value
            is Map<*, *> -> MapNode(value.entries.map { of(it.key) to of(it.value) })
            is List<*> -> ListNode(value.map { of(it) })
            is Byte -> ByteNode(value)
            is Short -> ShortNode(value)
            is Int -> IntNode(value)
            is Long -> LongNode(value)
            is Float -> FloatNode(value)
            is Double -> DoubleNode(value)
            is String -> StringNode(value)
            is CharSequence -> StringNode(value.toString())
            is Boolean -> BooleanNode(value)
            is ByteArray -> ByteListNode(value)
            is IntArray -> IntListNode(value)
            is LongArray -> LongListNode(value)
            else -> throw IllegalArgumentException("Unsupported hash node ${value::class.java.name}")
        }
    }
}

/** CRC32C over the canonical tree encoding; see protocol/item-components "Hash". */
object ItemComponentHash {
    fun hash(value: Any?): Int = hashNode(HashNode.of(value))

    fun crc32c(bytes: ByteArray): Int = CRC32C().apply { update(bytes) }.value.toInt()

    fun hashNode(node: HashNode): Int = when (node) {
        HashNode.Empty -> crc(byteArrayOf(0x01))
        is HashNode.MapNode -> {
            val entries = node.entries.map { (key, value) -> hashNode(key).toUInt() to hashNode(value) }
                .sortedWith(compareBy({ it.first }, { it.second.toUInt() }))
            val out = ByteArray(2 + entries.size * 8)
            out[0] = 0x02
            entries.forEachIndexed { index, (key, value) ->
                writeIntLE(out, 1 + index * 8, key.toInt())
                writeIntLE(out, 1 + index * 8 + 4, value)
            }
            out[out.lastIndex] = 0x03
            crc(out)
        }

        is HashNode.ListNode -> {
            val out = ByteArray(2 + node.elements.size * 4)
            out[0] = 0x04
            node.elements.forEachIndexed { index, element -> writeIntLE(out, 1 + index * 4, hashNode(element)) }
            out[out.lastIndex] = 0x05
            crc(out)
        }

        is HashNode.ByteNode -> crc(byteArrayOf(0x06, node.value))
        is HashNode.ShortNode -> crc(prefix(0x07, 2).also { writeShortLE(it, 1, node.value) })
        is HashNode.IntNode -> crc(prefix(0x08, 4).also { writeIntLE(it, 1, node.value) })
        is HashNode.LongNode -> crc(prefix(0x09, 8).also { writeLongLE(it, 1, node.value) })
        is HashNode.FloatNode -> crc(prefix(0x0A, 4).also { writeIntLE(it, 1, node.value.toRawBits()) })
        is HashNode.DoubleNode -> crc(prefix(0x0B, 8).also { writeLongLE(it, 1, node.value.toRawBits()) })
        is HashNode.StringNode -> {
            val units = node.value.length
            val out = prefix(0x0C, 4 + units * 2)
            writeIntLE(out, 1, units)
            for (index in 0 until units) writeShortLE(out, 5 + index * 2, node.value[index].code.toShort())
            crc(out)
        }

        is HashNode.BooleanNode -> crc(byteArrayOf(0x0D, if (node.value) 1 else 0))
        is HashNode.ByteListNode -> crc(byteArrayOf(0x0E) + node.value + byteArrayOf(0x0F))
        is HashNode.IntListNode -> {
            val out = prefix(0x10, node.value.size * 4 + 1)
            node.value.forEachIndexed { index, value -> writeIntLE(out, 1 + index * 4, value) }
            out[out.lastIndex] = 0x11
            crc(out)
        }

        is HashNode.LongListNode -> {
            val out = prefix(0x12, node.value.size * 8 + 1)
            node.value.forEachIndexed { index, value -> writeLongLE(out, 1 + index * 8, value) }
            out[out.lastIndex] = 0x13
            crc(out)
        }
    }

    private fun prefix(marker: Int, dataSize: Int) = ByteArray(1 + dataSize).also { it[0] = marker.toByte() }

    private fun crc(bytes: ByteArray): Int = CRC32C().apply { update(bytes) }.value.toInt()

    private fun writeShortLE(out: ByteArray, offset: Int, value: Short) {
        out[offset] = value.toByte(); out[offset + 1] = (value.toInt() shr 8).toByte()
    }

    private fun writeIntLE(out: ByteArray, offset: Int, value: Int) {
        for (index in 0 until 4) out[offset + index] = (value shr (index * 8)).toByte()
    }

    private fun writeLongLE(out: ByteArray, offset: Int, value: Long) {
        for (index in 0 until 8) out[offset + index] = (value shr (index * 8)).toByte()
    }
}
