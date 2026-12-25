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

package org.libreblock.gui.rendering.models.block.element

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.loader.ModelFiles

class PackedElementsTest {
    private val sides = listOf("down", "up", "north", "south", "west", "east")

    private fun element(index: Int): String {
        val faces = sides.filterIndexed { side, _ -> side == index % 6 || (index shr side) and 1 == 1 }.mapIndexed { number, side ->
            val uv = if (index % 3 == 0) "" else ""","uv":[${index % 16},1,$number,2.5]"""
            val cull = if (index % 4 == 0) ""","cullface":"${sides[(index / 4) % 6]}"""" else ""
            """"$side":{"texture":"#t${index % 5}","rotation":${index % 4 * 90},"tintindex":${index % 7 - 1}$uv$cull}"""
        }
        val rotation = when (index % 3) {
            0 -> ""
            1 -> ""","rotation":{"origin":[$index,8,8],"axis":"y","angle":22.5}"""
            else -> ""","rotation":{"origin":[8,8,8],"x":${index % 50},"y":3,"z":4}"""
        }
        val extra = if (index % 5 == 0) ""","shade_direction_override":"${sides[index % 6]}","light_emission":${index % 16}""" else ""
        return """{"from":[${index % 16},0,1],"to":[16,${index % 13},16]$rotation$extra,"faces":{${faces.joinToString(",")}}}"""
    }

    private fun json(count: Int) = """{"elements":[${(0 until count).joinToString(",") { element(it) }}]}"""

    @Test
    fun `the elements of a large model stay what they were`() {
        val json = json(500)
        val packed = BlockModel.deserialize(null, ModelFiles.read(json.byteInputStream())).elements!!
        val expected = BlockModel.deserialize(null, json.byteInputStream().readJsonObject()).elements!!
        assertTrue(packed is PackedElements)
        assertFalse(expected is PackedElements)
        assertEquals(expected.size, packed.size)
        for ((element, other) in expected.zip(packed)) {
            assertEquals(element.copy(rotation = null), other.copy(rotation = null))
            assertEquals(element.faces.keys.toList(), other.faces.keys.toList())
            assertEquals(element.rotation?.origin, other.rotation?.origin)
            assertArrayEquals(element.rotation?.matrix, other.rotation?.matrix)
        }
        assertEquals(expected.flatMap { it.faces.values }.map { it.texture }.distinct(), (packed as PackedElements).textures)
    }

    @Test
    fun `only large models are packed`() {
        fun packed(count: Int) = BlockModel.deserialize(null, ModelFiles.read(json(count).byteInputStream())).elements!!.also { assertEquals(count, it.size) } is PackedElements
        assertFalse(packed(PackedElements.LARGE - 1))
        assertTrue(packed(PackedElements.LARGE))
        assertTrue(packed(PackedElements.LARGE + 1))
    }
}
