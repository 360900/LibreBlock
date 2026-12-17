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

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.world.environment.RainSplash
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.light.updater.normal.LightTexture
import org.libreblock.gui.rendering.tint.sampler.BiomeTintCache
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses

class OptionsSpecVideoTest {

    @Test
    fun `auto gui scale of 1920 by 1080 is 4`() {
        assertEquals(HudSpec.Size(4, 480, 270), HudSpec.scale(1920, 1080))
    }

    @Test
    fun `auto gui scale of 1280 by 720 is 3`() {
        assertEquals(HudSpec.Size(3, 427, 240), HudSpec.scale(1280, 720))
    }

    @Test
    fun `forced unicode rounds an odd gui scale up`() {
        assertEquals(HudSpec.Size(4, 320, 180), HudSpec.scale(1280, 720, forcedUnicode = true))
    }

    @Test
    fun `auto debug gui scale halves the auto scale`() {
        assertEquals(2, HudSpec.debugScale(1920, 1080, 0, 4))
        assertEquals(960 to 540, 1920 / 2 to 1080 / 2)
        assertTrue(OptionsSpec.debugRescales(2, 4))
    }

    @Test
    fun `debug gui scale never scales up`() {
        assertEquals(0, HudSpec.debugScale(800, 600, 3, 2))
        assertFalse(OptionsSpec.debugRescales(2, 2))
        assertEquals(HudSpec.Size(2, 400, 300), HudSpec.scale(800, 600, 2))
    }

    @Test
    fun `gui scale steps with control and the wheel`() {
        assertEquals(4, OptionsSpec.guiScaleStep(0, 4, -1))
        assertNull(OptionsSpec.guiScaleStep(0, 4, 1))
        assertEquals(3, OptionsSpec.guiScaleStep(2, 4, 1))
        assertNull(OptionsSpec.guiScaleStep(1, 4, -1))
    }

    @Test
    fun `entity view scale uses the effective render distance`() {
        val distance = OptionsSpec.effectiveRenderDistance(16, 10)
        assertEquals(10, distance)
        val scale = OptionsSpec.entityViewScale(distance, 1.25)
        assertEquals(1.5625, scale)
        assertTrue(OptionsSpec.entityVisible(99.9 * 99.9, 1.0, scale))
        assertFalse(OptionsSpec.entityVisible(100.0 * 100.0, 1.0, scale))
        assertTrue(OptionsSpec.entityVisible(99.9 * 99.9, Double.NaN, scale))
    }

    @Test
    fun `entity view scale clamps at 2_5 and a zero server distance falls back to the client`() {
        val distance = OptionsSpec.effectiveRenderDistance(32, 0)
        assertEquals(32, distance)
        assertEquals(2.5, OptionsSpec.entityViewScale(distance, 1.0))
        assertEquals(32, OptionsSpec.effectiveRenderDistance(32, -3))
    }

    @Test
    fun `biome blend averages with truncating division`() {
        val colors = IntArray(9) { 0x646464 }.also { it[8] = 0x6C6464 }
        assertEquals(0x646464, BiomeTintCache.blend(1, 0, 64, 0) { x, _, z -> colors[(z + 1) * 3 + x + 1] } and 0xFFFFFF)
        assertEquals(0x123456, BiomeTintCache.blend(0, 0, 64, 0) { _, _, _ -> 0x123456 } and 0xFFFFFF)
    }

    @Test
    fun `effective mipmap levels are capped by the sprites`() {
        assertEquals(2, OptionsSpec.effectiveMipmaps(4, 16, 4))
        assertEquals(1, OptionsSpec.effectiveMipmaps(1, 16, 16))
    }

    @Test
    fun `anisotropy is 2 to the bit, capped by the gpu`() {
        assertEquals(4.0f, OptionsSpec.effectiveAnisotropy(2, 16.0f))
        assertEquals(4.0f, OptionsSpec.effectiveAnisotropy(3, 4.0f))
    }

    @Test
    fun `afk limit is 30 fps after one minute`() {
        assertEquals(30, OptionsSpec.framerateLimit(120, true, false, 120_000, true, false))
        assertEquals(20, OptionsSpec.framerateLimit(20, true, false, 120_000, true, false))
    }

    @Test
    fun `afk limit is 10 fps after ten minutes`() {
        assertEquals(10, OptionsSpec.framerateLimit(120, true, false, 600_001, true, false))
        assertEquals(30, OptionsSpec.framerateLimit(120, true, false, 600_000, true, false))
    }

    @Test
    fun `menus without a level run at 60 fps and minimized windows at 10`() {
        assertEquals(60, OptionsSpec.framerateLimit(120, true, false, 0, false, true))
        assertEquals(10, OptionsSpec.framerateLimit(120, false, true, 0, true, false))
        assertEquals(120, OptionsSpec.framerateLimit(120, false, false, 700_000, true, false))
    }

    @Test
    fun `darkness pulse and brightness input`() {
        val modifier = 0.8f * 0.5f
        assertEquals(0.4f, modifier)
        assertEquals(0.1f, LightTexture.brightness(0.5f, 0.8f, 0.5f), 1e-6f)
        assertEquals(0.0f, LightTexture.darknessScale(41, 0.8f, 0.5f))
    }

    @Test
    fun `brightness curve lifts the brightest channel`() {
        assertArrayEquals(floatArrayOf(0.71875f, 0.359375f, 0.359375f), LightTexture.brighten(floatArrayOf(0.5f, 0.25f, 0.25f), 0.5f), 1e-6f)
    }

    @Test
    fun `rain splash attempts halve on decreased`() {
        assertEquals(49, OptionsSpec.rainSplashes(10, 1.0f, 1))
        assertEquals(99, OptionsSpec.rainSplashes(10, 1.0f, 0))
        assertEquals(0, OptionsSpec.rainSplashes(10, 1.0f, 2))
        assertEquals(49, RainSplash.attempts(1.0f, 10, ParticleStatuses.DECREASED))
    }

    @Test
    fun `chunk fade hides entities below 0_3`() {
        val duration = OptionsSpec.fadeDuration(0.75)
        assertEquals(750, duration)
        val visibility = OptionsSpec.fadeVisibility(150, duration)
        assertEquals(0.2f, visibility)
        assertTrue(OptionsSpec.fadeHidesEntities(visibility))
        assertEquals(1.0f, OptionsSpec.fadeVisibility(0, 0))
    }

    @Test
    fun `chunk update priority`() {
        assertFalse(OptionsSpec.compileSynchronously(0, true, 0.0))
        assertTrue(OptionsSpec.compileSynchronously(1, true, 10000.0))
        assertFalse(OptionsSpec.compileSynchronously(1, false, 0.0))
        assertTrue(OptionsSpec.compileSynchronously(2, false, 767.9))
        assertFalse(OptionsSpec.compileSynchronously(2, false, 768.0))
    }

    @Test
    fun `particle status draws`() {
        val draws = ArrayList<Int>()
        assertEquals(1, OptionsSpec.particleStatus(2, true) { draws += it; if (it == 10) 0 else 1 })
        assertEquals(listOf(10, 3), draws)
        assertEquals(2, OptionsSpec.particleStatus(2, true) { 0 })
        assertEquals(2, OptionsSpec.particleStatus(2, false) { 0 })
        assertEquals(1, OptionsSpec.particleStatus(1, false) { 1 })
        assertFalse(OptionsSpec.particleSpawns(0, 1024.1, false))
        assertTrue(OptionsSpec.particleSpawns(2, 5000.0, true))
    }

    @Test
    fun `window override needs both dimensions`() {
        assertEquals(900 to 500, OptionsSpec.windowSize(900, 500, 1000, 0))
        assertEquals(1000 to 700, OptionsSpec.windowSize(900, 500, 1000, 700))
        assertEquals(320 to 240, OptionsSpec.windowSize(900, 500, 100, 100))
    }

    @Test
    fun `launch fullscreen flag or option, not after an unclean startup`() {
        assertFalse(OptionsSpec.startsFullscreen(launch = false, option = false, clean = true))
        assertTrue(OptionsSpec.startsFullscreen(launch = true, option = false, clean = true))
        assertTrue(OptionsSpec.startsFullscreen(launch = false, option = true, clean = true))
        assertFalse(OptionsSpec.startsFullscreen(launch = true, option = false, clean = false))
    }

    @Test
    fun `backend order and present modes`() {
        assertEquals(listOf("vulkan", "opengl"), OptionsSpec.backendOrder("default"))
        assertEquals(listOf("opengl", "vulkan"), OptionsSpec.backendOrder("opengl"))
        assertEquals(listOf("FIFO"), OptionsSpec.presentModes(true))
        assertEquals(listOf("IMMEDIATE", "MAILBOX", "FIFO"), OptionsSpec.presentModes(false))
    }

    @Test
    fun `audio device validation, control click and simulation lower bound`() {
        assertEquals("Speakers", OptionsSpec.resolveAudioDevice("Speakers", listOf("Speakers")))
        assertEquals("", OptionsSpec.resolveAudioDevice("Gone", listOf("Speakers")))
        assertEquals("", OptionsSpec.resolveAudioDevice("", emptyList()))
        assertTrue(OptionsSpec.ctrlClickEmulatesRightClick(true, mac = true, controlDown = true))
        assertFalse(OptionsSpec.ctrlClickEmulatesRightClick(true, mac = false, controlDown = true))
        assertFalse(OptionsSpec.ctrlClickEmulatesRightClick(false, mac = true, controlDown = true))
        assertEquals(2, OptionsSpec.simulationMinDistance(true))
        assertEquals(5, OptionsSpec.simulationMinDistance(false))
        assertEquals(5, GameOptions().simulationDistance.min)
    }

    @Test
    fun `presets follow the table`() {
        val fast = OptionsSpec.preset(GameOptions.FAST)!!
        assertEquals(8, fast.renderDistance)
        assertEquals(0.75, fast.entityDistanceScaling)
        assertEquals("fast", fast.clouds)
        val fabulous = OptionsSpec.preset(GameOptions.FABULOUS)!!
        assertEquals(2, fabulous.textureFiltering)
        assertEquals(1, OptionsSpec.preset(GameOptions.FABULOUS, true)!!.textureFiltering)
        assertNull(OptionsSpec.preset(GameOptions.CUSTOM))
    }

    @Test
    fun `stepped sliders`() {
        assertEquals(260, GameOptions().apply { load(listOf("maxFps:260")) }.maxFps.value)
        assertEquals(0.0, GameOptions().apply { load(listOf("chunkSectionFadeInTime:0.04")) }.chunkSectionFadeInTime.value)
    }
}
