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

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Test vectors of sound/music-jukebox: jukebox song entries, durations and completion. */
class JukeboxSongTest {

    private fun entry(length: Any = 71.0f, comparator: Any = 11, sound: Any = "minecraft:music_disc.11") = mapOf(
        "sound_event" to sound,
        "description" to mapOf("translate" to "jukebox_song.minecraft.11"),
        "length_in_seconds" to length,
        "comparator_output" to comparator,
    )

    @Test
    fun `song 11 lasts 1420 ticks`() {
        val song = JukeboxSong.deserialize(null, minecraft("11"), entry())
        assertEquals(1420, song.lengthTicks)
        assertFalse(song.finished(1439))
        assertTrue(song.finished(1440))
        assertTrue(song.soundReference)
        assertEquals(minecraft("music_disc.11"), song.soundEvent)
    }

    @Test
    fun `song description retains the component tree for translation`() {
        val language = LanguageFile("en_us", "minecraft", mutableMapOf("lb.song" to "Signal"))
        val description = listOf(listOf(mapOf("translate" to "lb.song", "fallback" to "Echo", "color" to "#-0")))
        val song = JukeboxSong.deserialize(null, minecraft("custom"), entry() + ("description" to description))
        assertEquals("Echo", song.description.message)
        val translated = song.translatedDescription(language)
        assertEquals("Signal", translated.message)
        assertEquals(ChatColors.BLACK, translated.getTextAt(0).color)
    }

    @Test
    fun `short custom song`() {
        assertEquals(3, JukeboxSong.lengthTicks(0.125f))
        assertFalse(JukeboxSong.finished(3, 22))
        assertTrue(JukeboxSong.finished(3, 23))
    }

    @Test
    fun `huge custom song wraps the end padding`() {
        val ticks = JukeboxSong.lengthTicks(1.0e9f)
        assertEquals(Int.MAX_VALUE, ticks)
        assertEquals(-2147483629, ticks + JukeboxSong.END_PADDING)
        assertTrue(JukeboxSong.finished(ticks, 0))
        assertEquals(Int.MAX_VALUE, JukeboxSong.lengthTicks(Float.MAX_VALUE))
    }

    @Test
    fun `inline sound event`() {
        val song = JukeboxSong.deserialize(null, minecraft("custom"), entry(sound = mapOf("sound_id" to "custom:theme", "range" to 32.0f)))
        assertEquals("custom:theme", song.soundEvent.toString())
        assertFalse(song.soundReference)
    }

    @Test
    fun `invalid entries are rejected`() {
        for (length in listOf(0.0f, -0.0f, -1.0f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertThrows<IllegalArgumentException>("length $length") { JukeboxSong.deserialize(null, minecraft("11"), entry(length = length)) }
        }
        for (comparator in listOf(16, -1, 16.0, -1.0f)) {
            assertThrows<IllegalArgumentException>("comparator $comparator") { JukeboxSong.deserialize(null, minecraft("11"), entry(comparator = comparator)) }
        }
        assertThrows<IllegalArgumentException> { JukeboxSong.deserialize(null, minecraft("11"), entry() - "description") }
    }

    @Test
    fun `comparator output is narrowed to an int before its range check`() {
        for ((comparator, expected) in listOf(15.5 to 15, 1.0f to 1, -0.5 to 0, 4294967297L to 1)) {
            assertEquals(expected, JukeboxSong.deserialize(null, minecraft("11"), entry(comparator = comparator)).comparatorOutput, "comparator $comparator")
        }
    }

    @Test
    fun `built-in discs bind their songs`() {
        assertEquals(minecraft("cat"), JukeboxSong.defaultSong(minecraft("music_disc_cat")))
        assertEquals(minecraft("flurry"), JukeboxSong.defaultSong(minecraft("music_disc_flurry")))
        assertEquals(minecraft("creator_music_box"), JukeboxSong.defaultSong(minecraft("music_disc_creator_music_box")))
        assertNull(JukeboxSong.defaultSong(minecraft("music_disc_unknown")))
        assertNull(JukeboxSong.defaultSong(minecraft("disc_fragment_5")))
    }

    @Test
    fun `26_4 requires 23 songs including flurry`() {
        assertEquals(23, JukeboxSong.REQUIRED.size)
        assertTrue(minecraft("flurry") in JukeboxSong.REQUIRED)
    }
}
