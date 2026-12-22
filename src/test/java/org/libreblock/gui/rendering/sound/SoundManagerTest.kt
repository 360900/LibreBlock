/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.sound

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.sound.sounds.ResolvedSound
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** sound/engine sections 1 and 2. */
class SoundManagerTest {
    private val e = minecraft("e")

    private fun manager(vararg files: Map<String, Any?>, namespace: String = "minecraft", exists: (ResourceLocation) -> Boolean = { true }) = SoundManager().apply {
        for (file in files) try {
            add(namespace, file, exists)
        } catch (_: IllegalArgumentException) {
        }
    }

    private fun event(vararg sounds: Any, subtitle: String? = null, replace: Boolean? = null): Map<String, Any?> {
        val data = mutableMapOf<String, Any?>("sounds" to sounds.toList())
        subtitle?.let { data["subtitle"] = it }
        replace?.let { data["replace"] = it }
        return data
    }

    private fun paths(manager: SoundManager, event: ResourceLocation = e) = manager[event]!!.sounds.map { it.name.path }

    private fun select(manager: SoundManager, seed: Long, event: ResourceLocation = e) = manager.select(event, Random(seed))

    @Test
    fun `string element uses minecraft namespace and defaults`() {
        val manager = manager(mapOf("x" to event("mob/cow/say1")), namespace = "foo")
        val sound = manager[ResourceLocation("foo", "x")]!!.sounds.single()
        assertEquals(minecraft("sounds/mob/cow/say1.ogg"), sound.path)
        assertEquals(1.0f, sound.volume)
        assertEquals(1.0f, sound.pitch)
        assertEquals(1, sound.weight)
        assertEquals(16, sound.attenuationDistance)
    }

    @Test
    fun `lower pack variants come first and keep the lower subtitle`() {
        val manager = manager(mapOf("e" to event("low", subtitle = "low.subtitle")), mapOf("e" to event("high", subtitle = "high.subtitle")))
        assertEquals(listOf("low", "high"), paths(manager))
        assertEquals("low.subtitle", manager.subtitle(e))
    }

    @Test
    fun `replace drops lower variants and subtitle`() {
        val manager = manager(mapOf("e" to event("low", subtitle = "low.subtitle")), mapOf("e" to event("high", replace = true)))
        assertEquals(listOf("high"), paths(manager))
        assertNull(manager.subtitle(e))
    }

    @Test
    fun `subtitles are plain translation keys`() {
        val manager = manager(mapOf("e" to event("a", subtitle = "Mod:sub"), "f" to event("a", subtitle = ":x"), "g" to event("a", subtitle = "minecraft:y")))
        assertEquals(listOf("Mod:sub", ":x", "minecraft:y"), listOf("e", "f", "g").map { manager.subtitle(minecraft(it)).toString() })
    }

    @Test
    fun `invalid element rejects the whole file`() {
        for (invalid in listOf(mapOf("name" to "a", "type" to "x"), mapOf("name" to "a", "volume" to 0), mapOf("name" to "a", "pitch" to -1), mapOf("name" to "a", "weight" to 0))) {
            val manager = manager(mapOf("before" to event("ok"), "e" to event(invalid)))
            assertNull(manager[minecraft("before")])
        }
    }

    @Test
    fun `invalid key aborts the rest of the file`() {
        val manager = manager(mapOf("first" to event("a"), "Bad Key" to event("b"), "third" to event("c")))
        assertEquals(listOf("a"), paths(manager, minecraft("first")))
        assertNull(manager[minecraft("third")])
    }

    @Test
    fun `missing file elements are dropped`() {
        val manager = manager(mapOf("e" to event("missing", "present")), exists = { it.path == "sounds/present.ogg" })
        assertEquals(listOf("present"), paths(manager))
    }

    @Test
    fun `a full path name only refers to its prescribed resource`() {
        val manager = manager(mapOf("e" to event("libreblock:sounds/abc.ogg")), exists = { it == ResourceLocation("libreblock", "sounds/abc.ogg") })
        assertEquals(emptyList<String>(), paths(manager))
        val strict = manager(mapOf("e" to event("libreblock:sounds/abc.ogg")))
        assertEquals(ResourceLocation("libreblock", "sounds/sounds/abc.ogg.ogg"), strict[e]!!.sounds.single().path)
    }

    @Test
    fun `fractional or out of range integers reject the whole file`() {
        for (key in listOf("weight", "attenuation_distance")) {
            for (value in listOf<Number>(1.5, 2.5f, -0.5, 3_000_000_000L, 1e10)) {
                val manager = manager(mapOf("before" to event("ok"), "e" to event(mapOf("name" to "a", key to value))))
                assertNull(manager[minecraft("before")], "$key $value")
            }
        }
    }

    @Test
    fun `integral numbers are integers`() {
        val manager = manager(mapOf("e" to event(mapOf("name" to "a", "weight" to 3.0, "attenuation_distance" to 24L))))
        val sound = manager[e]!!.sounds.single()
        assertEquals(24, sound.attenuationDistance)
        assertEquals(3, sound.weight)
    }

    @Test
    fun `attenuation distance is not validated`() {
        val manager = manager(mapOf("e" to event(mapOf("name" to "a", "attenuation_distance" to -8))))
        assertEquals(-8, manager[e]!!.sounds.single().attenuationDistance)
    }

    @Test
    fun `three equal weights`() {
        val manager = manager(mapOf("e" to event("a", "b", "c")))
        assertEquals(listOf("a", "a", "b"), (0L..2L).map { select(manager, it)!!.path.path.removePrefix("sounds/").removeSuffix(".ogg") })
    }

    @Test
    fun `weights 3 1 1`() {
        val manager = manager(mapOf("e" to event(mapOf("name" to "a", "weight" to 3), "b", "c")))
        assertEquals(listOf("a", "a", "b"), (0L..2L).map { select(manager, it)!!.path.path.removePrefix("sounds/").removeSuffix(".ogg") })
    }

    @Test
    fun `ten equal weights`() {
        val manager = manager(mapOf("e" to event(*Array(10) { "s$it" })))
        assertEquals(listOf("s0", "s5", "s8"), (0L..2L).map { select(manager, it)!!.path.path.removePrefix("sounds/").removeSuffix(".ogg") })
    }

    @Test
    fun `power of two total uses the 31-bit draw`() {
        val manager = manager(mapOf("e" to event("a", "b", "c", "d")))
        assertEquals("sounds/c.ogg", select(manager, 0)!!.path.path)
    }

    @Test
    fun `event element weighs the referenced total and combines volume and pitch`() {
        val manager = manager(
            mapOf(
                "a" to event(mapOf("name" to "b", "type" to "event", "weight" to 5, "volume" to 0.5, "pitch" to 2.0, "attenuation_distance" to 99), "x"),
                "b" to event(mapOf("name" to "p", "stream" to true), mapOf("name" to "q", "volume" to 0.5, "pitch" to 0.5, "attenuation_distance" to 32, "preload" to true)),
            ),
        )
        assertEquals(3, manager[minecraft("a")]!!.totalWeight(manager::get))
        assertEquals(ResolvedSound(minecraft("a"), minecraft("sounds/q.ogg"), 0.25f, 1.0f, false, true, 32), select(manager, 0, minecraft("a")))
    }

    @Test
    fun `reference streams if either side streams and may point at later events`() {
        val manager = manager(mapOf("a" to event(mapOf("name" to "b", "type" to "event", "stream" to true))), mapOf("b" to event("p")))
        assertTrue(select(manager, 0, minecraft("a"))!!.stream)
    }

    @Test
    fun `undefined reference weighs zero and empty events fail`() {
        val manager = manager(mapOf("a" to event(mapOf("name" to "missing", "type" to "event")), "empty" to event()))
        assertNull(select(manager, 0, minecraft("a")))
        assertNull(select(manager, 0, minecraft("empty")))
        assertNull(select(manager, 0, minecraft("unknown")))
    }

    @Test
    fun `selection draws only the bounded integers`() {
        val manager = manager(mapOf("e" to event("a", "b", "c")))
        val random = Random(42)
        manager.select(e, random)
        val expected = Random(42).apply { nextInt(3) }
        assertEquals(expected.nextLong(), random.nextLong())
    }

    @Test
    fun `preload collects preload files through references`() {
        val manager = manager(mapOf("a" to event(mapOf("name" to "b", "type" to "event")), "b" to event(mapOf("name" to "p", "preload" to true), "q")))
        assertEquals(setOf(minecraft("sounds/p.ogg")), manager.preload())
    }

    @Test
    fun `reference cycles fail the reload`() {
        val cycle = manager(mapOf("a" to event(mapOf("name" to "b", "type" to "event")), "b" to event(mapOf("name" to "a", "type" to "event"))))
        assertThrows<IllegalStateException> { cycle.preload() }
        val self = manager(mapOf("a" to event(mapOf("name" to "a", "type" to "event"))))
        assertThrows<IllegalStateException> { self.preload() }
    }

    @Test
    fun `assets that can not be read keep the previous definitions`() {
        val manager = manager(mapOf("e" to event("a")))
        val broken = object : AssetsManager {
            override val loaded = true
            override val namespaces = setOf("minecraft")
            override fun get(path: ResourceLocation) = error("broken assets")
            override fun getOrNull(path: ResourceLocation) = error("broken assets")
            override fun getAssetsManager(path: ResourceLocation): AssetsManager? = null
            override fun load(latch: AbstractLatch?) = Unit
            override fun unload() = Unit
        }
        assertThrows<IllegalStateException> { manager.load(broken) }
        assertEquals(listOf("a"), paths(manager))
    }
}
