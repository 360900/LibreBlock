/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

package org.libreblock.config.profile.profiles.audio.volume

import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.audio.AudioProfile
import org.libreblock.data.SoundCategories
import kotlin.test.assertEquals

class VolumeTest {
    @Test
    fun `category volumes multiply the master volume, master uses its own`() {
        val volume = AudioProfile().volume
        volume.master = 0.5f
        volume.block = 0.4f
        volume.hostile = 1.0f

        assertEquals(0.2f, volume.gain(SoundCategories.BLOCK))
        assertEquals(0.5f, volume.gain(SoundCategories.HOSTILE))
        assertEquals(0.5f, volume.gain(SoundCategories.MASTER))
    }

    @Test
    fun `categories are independent`() {
        val volume = AudioProfile().volume
        volume.music = 0.0f
        volume.ui = 1.0f

        assertEquals(0.0f, volume[SoundCategories.MUSIC])
        assertEquals(1.0f, volume[SoundCategories.UI])
        assertEquals(0.0f, volume.gain(SoundCategories.MUSIC))
        assertEquals(1.0f, volume.gain(SoundCategories.UI))
    }
}
