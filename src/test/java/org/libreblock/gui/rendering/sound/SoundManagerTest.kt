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
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.sound.sounds.Sound
import org.libreblock.gui.rendering.sound.sounds.SoundType
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SoundManagerTest {
    private fun event(vararg sounds: String, subtitle: String? = null, replace: Boolean? = null): Map<String, Any> {
        val data = mutableMapOf<String, Any>("sounds" to sounds.toList())
        subtitle?.let { data["subtitle"] = it }
        replace?.let { data["replace"] = it }
        return data
    }

    @Test
    fun `appends higher layer sounds`() {
        val merged = SoundManager.merge(
            listOf(
                mapOf("block.stone.break" to event("high")),
                mapOf("block.stone.break" to event("low")),
            ),
        )

        assertEquals(listOf("low", "high"), merged["block.stone.break"]?.get("sounds"))
    }

    @Test
    fun `replace drops lower layer sounds`() {
        val merged = SoundManager.merge(
            listOf(
                mapOf("block.stone.break" to event("high", replace = true)),
                mapOf("block.stone.break" to event("low")),
            ),
        )

        assertEquals(listOf("high"), merged["block.stone.break"]?.get("sounds"))
    }

    @Test
    fun `higher subtitle overrides lower subtitle`() {
        val merged = SoundManager.merge(
            listOf(
                mapOf("block.stone.break" to event("high", subtitle = "high.subtitle")),
                mapOf("block.stone.break" to event("low", subtitle = "low.subtitle")),
            ),
        )

        assertEquals("high.subtitle", merged["block.stone.break"]?.get("subtitle"))
    }

    @Test
    fun `replace without subtitle drops lower subtitle`() {
        val merged = SoundManager.merge(
            listOf(
                mapOf("block.stone.break" to event("high", replace = true)),
                mapOf("block.stone.break" to event("low", subtitle = "low.subtitle")),
            ),
        )

        assertFalse(merged["block.stone.break"]?.containsKey("subtitle") ?: true)
    }

    @Test
    fun `missing sound stays silent`() {
        val sound = Sound(ResourceLocation("minecraft", "test"), ResourceLocation("minecraft", "sounds/missing.ogg"))
        sound.load(EmptyAssets)
        assertNull(sound.data)
        assertNull(sound.buffer)

        sound.load(EmptyAssets)
        assertNull(sound.buffer)
    }

    @Test
    fun `same seed picks the same variant`() {
        val event = ResourceLocation("minecraft", "test")
        val type = SoundType(event, listOf(sound(event, "a", weight = 1), sound(event, "b", weight = 3), sound(event, "c", weight = 6)), null)

        for (seed in 0L..100L) {
            val first = type.getSound(Random(seed))
            val second = type.getSound(Random(seed))
            assertEquals(first?.path, second?.path)
        }
    }

    @Test
    fun `weights are respected`() {
        val event = ResourceLocation("minecraft", "test")
        val type = SoundType(event, listOf(sound(event, "rare", weight = 1), sound(event, "common", weight = 9)), null)
        var rare = 0
        val seeds = 10_000
        for (seed in 0 until seeds) {
            if (type.getSound(Random(seed.toLong()))?.path?.path == "sounds/rare.ogg") rare++
        }

        assertTrue(rare in 900..1100, "Selected the weight 1 variant $rare times")
    }

    @Test
    fun `nested event references are resolved and combined`() {
        val outer = ResourceLocation("minecraft", "outer")
        val inner = ResourceLocation("minecraft", "inner")
        val types = mapOf(
            outer to SoundType(outer, listOf(Sound(outer, event = inner, volume = 0.5f, pitch = 2.0f)), null),
            inner to SoundType(inner, listOf(sound(inner, "leaf", volume = 0.25f, pitch = 0.5f)), null),
        )

        val resolved = assertNotNull(SoundType.resolve(outer, types::get, Random(0)))

        assertEquals(outer, resolved.soundEvent)
        assertEquals("sounds/leaf.ogg", resolved.path?.path)
        assertEquals(0.125f, resolved.volume)
        assertEquals(1.0f, resolved.pitch)
    }

    @Test
    fun `missing nested event stays silent`() {
        val outer = ResourceLocation("minecraft", "outer")
        val inner = ResourceLocation("minecraft", "inner")
        val types = mapOf(outer to SoundType(outer, listOf(Sound(outer, event = inner)), null))

        assertNull(SoundType.resolve(outer, types::get, Random(0)))
    }

    @Test
    fun `cyclic event references stay silent`() {
        val first = ResourceLocation("minecraft", "first")
        val second = ResourceLocation("minecraft", "second")
        val types = mapOf(
            first to SoundType(first, listOf(Sound(first, event = second)), null),
            second to SoundType(second, listOf(Sound(second, event = first)), null),
        )

        assertNull(SoundType.resolve(first, types::get, Random(0)))
    }

    private fun sound(event: ResourceLocation, path: String, weight: Int = 1, volume: Float = 1.0f, pitch: Float = 1.0f) =
        Sound(event, ResourceLocation("minecraft", "sounds/$path.ogg"), volume = volume, pitch = pitch, weight = weight)

    private object EmptyAssets : AssetsManager {
        override val loaded = true

        override fun get(path: ResourceLocation): InputStream = throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = null
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = null
    }
}
