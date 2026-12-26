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

package org.libreblock.gui.rendering.particle

import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/** The texture lists of the particle types from `particles/<path>.json`. */
@Test(groups = ["particle"])
class ParticleDefinitionsTest {
    private val flame = minecraft("flame")

    private fun file(path: String) = minecraft("particles/$path.json")
    private fun pack(vararg files: Pair<String, String>) = MemoryAssetsManager().apply { for ((path, json) in files) push(file(path), json) }
    private fun flame(json: String) = ParticleDefinitions.read(pack("flame" to json)).getValue(flame).names

    fun `only the topmost file counts`() {
        val lower = pack("flame" to """{"textures":["a","b"]}""", "heart" to """{"textures":["h"]}""")
        val upper = pack("flame" to """{"textures":["c"],"other":1}""")
        val read = ParticleDefinitions.read(PriorityAssetsManager(upper, lower))
        assertEquals(read.mapValues { it.value.names }, mapOf(flame to listOf(minecraft("c")), minecraft("heart") to listOf(minecraft("h"))))
    }

    fun `a missing texture keeps its place and is named once`() {
        val read = ParticleDefinitions.read(pack("flame" to """{"textures":["a","nope","b","nope"]}""", "heart" to """{"textures":["nope"]}"""))
        val warnings = LogCapture.warnings { ParticleDefinitions.warnMissing(read, setOf(minecraft("a"), minecraft("b"))) }
        assertEquals(warnings, listOf("Missing particle sprites: minecraft:nope"))
        assertEquals(read.getValue(flame).names, listOf("a", "nope", "b", "nope").map { minecraft(it) })
    }

    fun `missing textures are sorted by path before the namespace`() {
        val read = ParticleDefinitions.read(pack("flame" to """{"textures":["b:a","a:b"]}"""))
        assertEquals(LogCapture.warnings { ParticleDefinitions.warnMissing(read, emptySet()) }, listOf("Missing particle sprites: b:a,a:b"))
        assertTrue(LogCapture.warnings { ParticleDefinitions.warnMissing(read, setOf(ResourceLocation("b", "a"), ResourceLocation("a", "b"))) }.isEmpty())
    }

    fun `no textures are one missing texture without a warning`() {
        for (json in listOf("{}", """{"textures":[]}""")) {
            val read = ParticleDefinitions.read(pack("flame" to json))
            assertEquals(read.getValue(flame).names, listOf(MissingTexture.ID), json)
            assertTrue(LogCapture.warnings { ParticleDefinitions.warnMissing(read, emptySet()) }.isEmpty())
        }
    }

    fun `broken files fail`() {
        for (json in listOf("""{"textures":null}""", """{"textures":"a"}""", """{"textures":{}}""", """{"textures":[null]}""", """{"textures":[{}]}""", """{"textures":[["a"]]}""", """{"textures":["A b"]}""", "[]", "{textures:[]}", "{")) {
            assertThrows(Exception::class.java) { ParticleDefinitions.read(pack("flame" to json)) }
        }
    }

    fun `numbers and booleans count as their text`() = assertEquals(flame("""{"textures":[5,true]}"""), listOf(minecraft("5"), minecraft("true")))

    fun `files of types without a list or without a type are not opened`() {
        val closed = object : MemoryAssetsManager() {
            override fun get(path: ResourceLocation): InputStream = throw AssertionError("$path was opened")
        }
        val types = listOf("block", "block_marker", "block_crumble", "dust_pillar", "item", "item_slime", "item_cobweb", "elder_guardian", "explosion_emitter", "gust_emitter_large", "gust_emitter_small", "geyser", "noxious_gas_cloud", "unknown")
        for (type in types) closed.push(file(type), "{")
        closed.push(ResourceLocation("other", "particles/flame.json"), "{")
        assertTrue(ParticleDefinitions.read(closed).isEmpty())
    }

    fun `a file that can not be opened names its particle`() {
        val broken = object : MemoryAssetsManager() {
            override fun get(path: ResourceLocation): InputStream = throw FileNotFoundException(path.toString())
        }
        broken.push(file("flame"), "{}")
        try {
            ParticleDefinitions.read(broken)
        } catch (error: IOException) {
            assertEquals(error.message, "Failed to load description for particle minecraft:flame")
            return
        }
        throw AssertionError("The file was read")
    }

    fun `a type without a file keeps its last list`() {
        val definitions = ParticleDefinitions()
        val heart = definitions.require(minecraft("heart")).names
        definitions.apply(ParticleDefinitions.read(pack("flame" to """{"textures":["a"]}""")))
        definitions.apply(emptyMap())
        assertEquals(definitions.require(flame).names, listOf(minecraft("a")))
        assertEquals(definitions.require(minecraft("heart")).names, heart)
        assertNull(definitions[minecraft("block")])
    }

    fun `the entry follows the age through a list of any length`() {
        val session = ParticleTestUtil.session()
        val particle = ParticleTestUtil.create(session, "flame", 0.0, 64.0, 0.0) as BillboardParticle
        for ((size, expected) in listOf(8 to listOf(0, 1, 6, 7), 1 to listOf(0, 0, 0, 0))) {
            particle.sprites = ParticleSprites(List(size) { minecraft("s$it") })
            particle.lifetime = 20
            for ((age, entry) in listOf(0, 5, 19, 20).zip(expected)) {
                particle.age = age
                particle.spriteFromAge()
                assertEquals(particle.sprite, minecraft("s$entry"))
            }
        }
    }

    fun `a random choice draws once also from a single entry`() {
        val session = ParticleTestUtil.session()
        val particle = ParticleTestUtil.create(session, "flame", 0.0, 64.0, 0.0) as BillboardParticle
        for (size in listOf(1, 3)) {
            val random = ParticleTestUtil.Scripted(size - 1)
            particle.pickSprite(ParticleSprites(List(size) { minecraft("s$it") }), random)
            assertEquals(random.draws, 1)
            assertEquals(particle.sprite, minecraft("s${size - 1}"))
        }
    }

    fun `a created particle shows the list of its renderer`() {
        val session = ParticleTestUtil.session()
        val lists = ParticleDefinitions().apply { apply(ParticleDefinitions.read(pack("flame" to """{"textures":["c"]}"""))) }
        session.world.particle = object : ParticleTestUtil.Recorder() {
            override val definitions get() = lists
        }
        assertEquals((ParticleTestUtil.create(session, "flame", 0.0, 64.0, 0.0) as BillboardParticle).sprite, minecraft("c"))
        assertEquals((ParticleTestUtil.create(session, "small_flame", 0.0, 64.0, 0.0) as BillboardParticle).sprite, flame)
    }
}
