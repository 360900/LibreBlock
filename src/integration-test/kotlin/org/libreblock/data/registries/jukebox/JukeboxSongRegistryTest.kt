/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.registries.jukebox

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.IT
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

@Test(groups = ["registry"])
class JukeboxSongRegistryTest {
    private val lengths = mapOf(
        "13" to 178, "cat" to 185, "blocks" to 345, "chirp" to 185, "far" to 174, "mall" to 197, "mellohi" to 96, "stal" to 150, "strad" to 188, "ward" to 251, "11" to 71, "wait" to 238,
        "pigstep" to 149, "otherside" to 195, "5" to 178, "relic" to 218, "precipice" to 299, "creator" to 176, "creator_music_box" to 73, "tears" to 175, "lava_chicken" to 134, "bounce" to 234, "flurry" to 154,
    )

    private fun entry(id: String, length: Any, comparator: Any = 7, sound: Any = "minecraft:music_disc.$id") = mapOf(
        "name" to "minecraft:$id",
        "element" to mapOf("sound_event" to sound, "description" to mapOf("translate" to "jukebox_song.minecraft.$id"), "length_in_seconds" to length, "comparator_output" to comparator),
    )

    private fun builtIn() = lengths.map { (id, length) -> entry(id, length.toFloat(), sound = mapOf("sound_id" to "minecraft:music_disc.$id")) }

    private fun registry(entries: List<Map<String, Any>>): JukeboxSongRegistry {
        val registry = JukeboxSongRegistry()
        val numbered = entries.mapIndexed { id, it -> it + ("id" to id) }
        try {
            registry.updateNbt(numbered, IT.VERSION, null)
        } catch (_: IllegalArgumentException) {
        }
        return registry
    }

    private fun validate(registry: JukeboxSongRegistry) = registry.validate(SessionTestUtil.createSession().registries)

    fun `built-in songs pass`() {
        val registry = registry(builtIn())
        validate(registry)
        assertEquals(registry.getOrNull(1)?.identifier?.path, "cat")
        assertEquals(registry.getOrNull(22)?.identifier?.path, "flurry")
    }

    fun `invalid entries fail at finish configuration`() {
        for (length in listOf(0.0f, -1.0f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val registry = registry(builtIn() + entry("custom", length))
            assertThrows(IllegalStateException::class.java) { validate(registry) }
        }
        assertThrows(IllegalStateException::class.java) { validate(registry(builtIn() + entry("custom", 10.0f, comparator = 16))) }
    }

    fun `unknown sound event references are kept`() {
        validate(registry(builtIn() + entry("custom", 10.0f, sound = "minecraft:music_disc.cat")))
        val registry = registry(builtIn() + entry("custom", 10.0f, sound = "minecraft:no_such_sound"))
        assertEquals(LogCapture.warnings("no_such_sound") { validate(registry) }, emptyList<String>()) // the check of the references logs it
        assertEquals(registry[minecraft("custom")]!!.soundEvent, minecraft("no_such_sound"))
        assertEquals(registry[minecraft("custom")]!!.lengthTicks, 200)
    }

    fun `missing built-in song fails`() {
        assertThrows(IllegalStateException::class.java) { validate(registry(builtIn().filter { it["name"] != "minecraft:flurry" })) }
    }

    fun `clearing forgets the error`() {
        val registry = registry(builtIn() + entry("custom", 0.0f))
        registry.clear()
        registry.updateNbt(builtIn().mapIndexed { id, it -> it + ("id" to id) }, IT.VERSION, null)
        validate(registry)
    }
}
