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

package org.libreblock.gui.rendering.chunk.mesh

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TerrainScratchTest {
    private val scratchClass = Class.forName("org.libreblock.gui.rendering.chunk.mesh.TerrainMeshBuilder\$Scratch")
    private val companion = scratchClass.getDeclaredField("Companion").get(null)
    private val give = companion.javaClass.getMethod("give", scratchClass)
    private val constructor = scratchClass.getDeclaredConstructor().apply { isAccessible = true }
    private val threadLocal = scratchClass.declaredFields.single { it.type == ThreadLocal::class.java }.apply { isAccessible = true }

    @Suppress("UNCHECKED_CAST")
    private fun free(): MutableList<Any> = (threadLocal.get(null) as ThreadLocal<*>).get() as MutableList<Any>

    private fun field(scratch: Any, name: String): Any {
        val field = scratchClass.getDeclaredField(name).apply { isAccessible = true }
        return field.get(scratch)!!
    }

    private fun set(scratch: Any, name: String, value: Any) {
        scratchClass.getDeclaredField(name).apply { isAccessible = true }.set(scratch, value)
    }

    private fun retained(vararg sizes: Pair<String, Int>): Any {
        val scratch = constructor.newInstance()
        for ((name, size) in sizes) {
            val array = if (name == "centres") FloatArray(size) else IntArray(size)
            set(scratch, name, array)
        }
        give.invoke(companion, scratch)
        return scratch
    }

    @Test
    fun `scratch arrays and centres above the retention budget are dropped`() {
        val free = free()
        free.clear()
        try {
            retained("faces" to (1 shl 20))
            assertEquals(0, free.size, "a large face array was retained")

            retained("faces" to 8, "centres" to (1 shl 20))
            assertEquals(0, free.size, "a large centre array was retained")

            retained("faces" to 1024, "quads" to 1024, "table" to 1024, "centres" to 1024)
            assertEquals(1, free.size, "a small scratch was not retained")
        } finally {
            free.clear()
        }
    }

    @Test
    fun `the retained scratches of a thread stay within their budget`() {
        val free = free()
        free.clear()
        try {
            repeat(5) {
                retained("faces" to 128 * 1024, "quads" to 64 * 1024, "table" to 64 * 1024)
            }
            assertEquals(4, free.size, "the thread kept more scratch memory than its budget")
            val bytes = free.sumOf { scratch ->
                listOf("faces", "quads", "table", "centres").sumOf { name ->
                    val array = field(scratch, name)
                    when (array) {
                        is IntArray -> array.size.toLong()
                        is FloatArray -> array.size.toLong()
                        else -> 0L
                    } * Int.SIZE_BYTES
                }
            }
            assertEquals(4L shl 20, bytes)
        } finally {
            free.clear()
        }
    }
}
