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
import java.io.FileNotFoundException
import java.io.InputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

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

    private object EmptyAssets : AssetsManager {
        override val loaded = true

        override fun get(path: ResourceLocation): InputStream = throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = null
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = null
    }
}
