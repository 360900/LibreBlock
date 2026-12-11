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

package org.libreblock.config.options

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.audio.AudioProfile
import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import kotlin.math.pow

class OptionsSpecTest {

    @Test
    fun `master volume is its own, other categories scale with it`() {
        assertEquals(0.5f, OptionsSpec.volume(0.5f, 0.5f, true))
        assertEquals(0.2f, OptionsSpec.volume(0.4f, 0.5f, false), 1e-7f)
        val volume = AudioProfile().volume
        volume.master = 0.5f
        volume.weather = 0.4f
        assertEquals(0.5f, volume.gain(SoundCategories.MASTER))
        assertEquals(0.2f, volume.gain(SoundCategories.WEATHER), 1e-7f)
    }

    @Test
    fun `music delays`() {
        assertEquals(24_000, OptionsSpec.musicDelay("DEFAULT"))
        assertEquals(12_000, OptionsSpec.musicDelay("FREQUENT"))
        assertEquals(0, OptionsSpec.musicDelay("CONSTANT"))
        assertEquals(100, OptionsSpec.musicDelay("CONSTANT", 1, 2) { _, _ -> -1 })
        assertEquals(12_000 to 12_000, OptionsSpec.musicDelay("FREQUENT", 12_000, 24_000) { min, max -> min * 100_000 + max }.let { it / 100_000 to it % 100_000 })
    }

    @Test
    fun `audio device labels drop the openal prefix`() {
        assertEquals("Speakers", OptionsSpec.audioDeviceLabel("OpenAL Soft on Speakers"))
        assertEquals("Speakers", OptionsSpec.audioDeviceLabel("Speakers"))
    }

    @Test
    fun `skin mask without the cape is 126`() {
        assertEquals(126, OptionsSpec.skinMask(false, true, true, true, true, true, true))
        assertEquals(127, OptionsSpec.skinMask(true, true, true, true, true, true, true))
        assertEquals(126, SkinParts.entries.filter { it != SkinParts.CAPE }.fold(0) { mask, part -> mask or part.bitmask })
    }

    @Test
    fun `chat layout`() {
        assertEquals(180, HudSpec.chatWidth(0.5f))
        assertEquals(90, HudSpec.chatHeight(0.4375f))
        assertEquals(0.1f, HudSpec.chatTextOpacity(0.0f))
        assertEquals(13, HudSpec.chatLineHeight(0.5f))
        assertEquals(10, HudSpec.chatTextOffset(0.5f))
        assertEquals(1500, OptionsSpec.chatDelayMs(1.5))
    }

    @Test
    fun `mouse turn at half sensitivity`() {
        val f = 0.5 * 0.6f.toDouble() + 0.2f.toDouble()
        assertEquals(0.5000000149, f, 1e-10)
        assertEquals(10.00000089, 10.0 * OptionsSpec.mouseTurn(0.5, false), 1e-7)
        assertEquals(1.25000011, 10.0 * OptionsSpec.mouseTurn(0.5, true), 1e-7)
    }

    @Test
    fun `wheel sensitivity slider is logarithmic`() {
        assertEquals(0.01, OptionsSpec.wheelSensitivity(-200), 1e-15)
        assertEquals(1.0, OptionsSpec.wheelSensitivity(0))
        assertEquals(3.16227766, OptionsSpec.wheelSensitivity(50), 1e-8)
        assertEquals(10.0, OptionsSpec.wheelSensitivity(100))
        assertEquals(100, OptionsSpec.wheelIndex(10.0))
        assertEquals(10.0.pow(0.51), GameOptions().mouseWheelSensitivity.validate(3.3))
    }

    @Test
    fun `discrete scrolling uses the sign`() {
        assertEquals(-2.0, OptionsSpec.scroll(-0.5, true, 2.0))
        assertEquals(2.0, OptionsSpec.scroll(0.25, true, 2.0))
        assertEquals(0.5, OptionsSpec.scroll(0.25, false, 2.0))
    }

    @Test
    fun `glint offsets at half speed after ten seconds`() {
        val (u, v) = OptionsSpec.glintOffsets(10_000, 0.5)
        assertEquals(-40_000 / 110_000.0, u, 1e-12)
        assertEquals(10_000 / 30_000.0, v, 1e-12)
    }

    @Test
    fun `notification time scales subtitles and the held item name`() {
        assertEquals(6000.0, OptionsSpec.subtitleDurationMs(2.0))
        assertEquals(60, OptionsSpec.heldItemTicks(1.5))
    }

    @Test
    fun `panorama spin wraps to -180 to 180`() {
        assertEquals(-179.9f, OptionsSpec.panoramaSpin(179.9f, 2.0f, 1.0), 1e-4f)
        assertEquals(10.05f, OptionsSpec.panoramaSpin(10.0f, 1.0f, 0.5), 1e-5f)
    }
}
