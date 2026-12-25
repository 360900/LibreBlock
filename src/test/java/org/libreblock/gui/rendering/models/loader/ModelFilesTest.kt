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

package org.libreblock.gui.rendering.models.loader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.gui.rendering.models.block.BlockModel

class ModelFilesTest {
    private fun read(json: String) = ModelFiles.read(json.byteInputStream())
    private fun element(faces: String, to: String = "16,16,16") = """{"from":[0,0,0],"to":[$to],"rotation":{"origin":[8,8,8],"axis":"y","angle":22.5},"faces":{$faces}}"""

    @Test
    fun `a model file gives the model its json gives`() {
        val json = """{"name":[1,{"a":null}],"textures":{"a":"block/stone"},"elements":[${element(""""up":{"texture":"#a","uv":[0,1,2.5,4],"cullface":"up"},"down":{"texture":"#a","rotation":90}""")},${element("")}],"gui_light":"front"}"""
        val streamed = read(json)
        val parsed = json.byteInputStream().readJsonObject()
        assertEquals(parsed - "elements", streamed - "elements")
        val model = BlockModel.deserialize(null, streamed)
        val expected = BlockModel.deserialize(null, parsed)
        assertEquals(1, model.elements!!.size)
        assertEquals(expected.elements!!.single().faces, model.elements!!.single().faces)
        assertEquals(expected.elements!!.single().to, model.elements!!.single().to)
        assertEquals(expected.guiLight, model.guiLight)
    }

    @Test
    fun `the parsed tree of the elements is not kept`() {
        fun trees(value: Any?): Boolean = value is Map<*, *> && ("faces" in value || value.values.any(::trees)) || value is Collection<*> && value.any(::trees)
        assertFalse(trees(read("""{"elements":[${element(""""up":{"texture":"#a"}""")}]}""")))
    }

    @Test
    fun `equal texture names are one string`() {
        val faces = BlockModel.deserialize(null, read("""{"elements":[${element(""""up":{"texture":"#a"}""")},${element(""""up":{"texture":"#a"}""")}]}""")).elements!!.map { it.faces.values.single().texture }
        assertSame(faces[0], faces[1])
    }

    @Test
    fun `a broken element fails the model, but not what else is in the file`() {
        for (broken in listOf(element(""""up":{"texture":"#a"}""", "48,16,16"), element(""""up":{}"""), "1", "{}")) {
            val data = read("""{"elements":[$broken,${element("")}],"textures":{"a":"block/stone"}}""")
            assertEquals(mapOf("a" to "block/stone"), data["textures"])
            assertThrows<Exception>(broken) { BlockModel.deserialize(null, data) }
        }
    }

    @Test
    fun `elements of a parent apply unless the model has an array of its own`() {
        val parent = BlockModel.deserialize(null, read("""{"elements":[${element(""""up":{"texture":"#a"}""")}]}"""))
        for (json in listOf("{}", """{"elements":null}""", """{"elements":1}""")) assertSame(parent.elements, BlockModel.deserialize(parent, read(json)).elements, json)
        assertEquals(emptyList<Any>(), BlockModel.deserialize(parent, read("""{"elements":[]}""")).elements)
        assertNull(BlockModel.deserialize(null, read("{}")).elements)
    }

    @Test
    fun `an unreadable file fails`() {
        for (json in listOf("", "[]", "1", "{", """{"elements":[""", """{"elements":[{]}""", """{"a" 1}""")) assertThrows<Exception>(json) { read(json) }
    }
}
