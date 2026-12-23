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

package org.libreblock.gui.rendering.models.block

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.models.loader.ModelTextureProblems
import org.libreblock.gui.rendering.textures.TextureUtil.texture

class BlockModelTextureTest {
    private val blocks = setOf("block/heavy_core", "block/stone", "block/dirt").map { minecraft(it) }.toSet()

    private fun model(textures: String, faces: String = "", parent: BlockModel? = null, to: String = "16,16,16"): BlockModel {
        val elements = if (faces.isEmpty()) "" else ""","elements":[{"from":[0,0,0],"to":[$to],"faces":{$faces}}]"""
        return BlockModel.deserialize(parent, """{"textures":{$textures}$elements}""".byteInputStream().readJsonObject())
    }

    private fun problems(model: BlockModel) = ModelTextureProblems.of(model, model.bakedTextures) { it in blocks }
    private fun file(name: String) = minecraft(name).texture()

    @Test
    fun `the # of a face is optional`() {
        for (name in listOf("all", "#all")) {
            val model = model(""""all":"block/heavy_core","particle":"#all"""", """"up":{"texture":"$name"}""")
            assertEquals(file("block/heavy_core"), model.resolve(name))
            assertEquals(emptyList<String>(), ModelTextureProblems.messages(listOf(mapOf(minecraft("block/heavy_core") to problems(model)))))
        }
    }

    @Test
    fun `only one # is dropped`() {
        val model = model(""""#a":"block/stone","a":"block/dirt"""")
        assertEquals(file("block/stone"), model.resolve("##a"))
        assertEquals(file("block/dirt"), model.resolve("#a"))
    }

    @Test
    fun `a face never names a file`() {
        val model = model(""""particle":"block/stone"""", """"up":{"texture":"block/stone"}""")
        assertNull(model.resolve("block/stone"))
        assertEquals(setOf("block/stone"), problems(model).slots)
    }

    @Test
    fun `a value without # is a texture even when a slot has that name`() {
        val model = model(""""a":"b","b":"block/stone","particle":"#b"""", """"up":{"texture":"#a"}""")
        assertEquals(file("b"), model.resolve("#a"))
        assertEquals(setOf("minecraft:b"), problems(model).textures)
        assertEquals(emptySet<String>(), problems(model).slots)
    }

    @Test
    fun `references are followed to any depth`() {
        val model = model(""""a":"#b","b":"#c","c":"block/stone"""")
        for (slot in listOf("a", "b", "c")) assertEquals(file("block/stone"), model.resolve(slot))
        val chain = model((0 until 100).joinToString(",", postfix = ""","s100":"block/stone"""") { """"s$it":"#s${it + 1}"""" })
        assertEquals(file("block/stone"), chain.resolve("s0"))
    }

    @Test
    fun `a parent's reference sees the child's value`() {
        val parent = model(""""side":"#all","all":"block/dirt"""")
        assertEquals(file("block/stone"), model(""""all":"block/stone"""", parent = parent).resolve("side"))
    }

    @Test
    fun `loops make only the slots leading into them undefined`() {
        val model = model(""""a":"#b","b":"#a","c":"#a","d":"block/stone","particle":"#d"""", """"up":{"texture":"#c"},"down":{"texture":"#d"}""")
        for (slot in listOf("a", "b", "c")) assertNull(model.resolve(slot))
        assertEquals(file("block/stone"), model.resolve("d"))
        assertEquals(mapOf("a" to "#b", "b" to "#a", "c" to "#a"), problems(model).references)
        assertEquals(setOf("#c"), problems(model).slots)
    }

    @Test
    fun `a texture in no atlas keeps its forced translucency, an undefined slot has none`() {
        val model = model(""""a":{"sprite":"block/none","force_translucent":true},"b":"#a","c":"#x"""")
        assertTrue(model.isForcedTranslucent("a"))
        assertTrue(model.isForcedTranslucent("#b"))
        assertFalse(model.isForcedTranslucent("#c"))
    }

    @Test
    fun `values that discard the file`() {
        val values = listOf("""{"sprite":"#all"}""", """"Block/Stone"""", """{"force_translucent":true}""", """""""", "1", "true", "null", """["block/stone"]""", """{"sprite":"block/stone","force_translucent":"true"}""", """{"sprite":""}""")
        for (value in values) assertThrows<IllegalArgumentException>(value) { model(""""all":$value""") }
        for (face in listOf("{}", """{"texture":null}""", """{"texture":{}}""", """{"texture":["#all"]}""")) assertThrows<IllegalArgumentException>(face) { model("", """"up":$face""") }
    }

    @Test
    fun `numbers and booleans name slots`() {
        val model = model(""""1":"block/stone","true":"block/dirt"""", """"up":{"texture":1},"down":{"texture":true}""")
        assertEquals(setOf("1", "true"), model.bakedTextures.toSet())
        assertFalse(model.nameless)
    }

    @Test
    fun `an empty name fails only on a face that is built`() {
        assertTrue(model("", """"north":{"texture":""}""").nameless)
        val flat = model(""""particle":"block/stone"""", """"north":{"texture":""}""", to = "16,0,16")
        assertFalse(flat.nameless)
        assertEquals(emptyList<String>(), ModelTextureProblems.messages(listOf(mapOf(minecraft("block/a") to problems(flat)))))
    }

    @Test
    fun `the missing texture by name and an absent particle`() {
        val model = model(""""a":"missingno"""", """"up":{"texture":"#a"}""")
        assertEquals(emptySet<String>(), problems(model).textures)
        assertEquals(setOf("particle"), problems(model).slots)
    }

    @Test
    fun `one sorted entry per model and kind`() {
        val a = model(""""x":"block/z","y":"block/none"""", """"up":{"texture":"#x"},"down":{"texture":"#y"},"north":{"texture":"#y"},"east":{"texture":"q"}""")
        val b = model("", """"up":{"texture":"b"}""")
        val messages = ModelTextureProblems.messages(listOf(mapOf(minecraft("block/a") to problems(a)), mapOf(minecraft("block/a") to problems(b))))
        assertEquals(listOf(
            "Undefined texture slots in model minecraft:block/a: b, particle, q",
            "Missing textures in model minecraft:block/a: minecraft:block/none, minecraft:block/z",
        ), messages)
    }
}
