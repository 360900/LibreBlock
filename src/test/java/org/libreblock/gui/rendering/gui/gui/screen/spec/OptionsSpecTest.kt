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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import de.bixilon.kutil.os.OSTypes
import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.ControlsSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Test vectors of spec ui/screens: options labels, sliders and layouts. */
class OptionsSpecTest {

    @Test
    fun `narrator labels`() {
        val names = mapOf("options.off" to "OFF", "options.narrator.all" to "Everything", "options.narrator.notavailable" to "Unavailable")
        assertEquals("Narrator: OFF", OptionsSpec.generic("Narrator", OptionsSpec.narrator(NarratorModes.OFF, true) { names[it]!! }))
        assertEquals("Narrator: Everything", OptionsSpec.generic("Narrator", OptionsSpec.narrator(NarratorModes.ALL, true) { names[it]!! }))
        assertEquals("Narrator: Unavailable", OptionsSpec.generic("Narrator", OptionsSpec.narrator(NarratorModes.OFF, false) { names[it]!! }))
        assertEquals("Subtitles: Off", OptionsSpec.onOff("Subtitles", false))
        assertEquals("View Bobbing: On", OptionsSpec.onOff("View Bobbing", true))
    }

    @Test
    fun `fov caption and multipliers come from the language`() {
        val texts = mapOf("options.fov" to "Sichtfeld", "options.fov.min" to "Üblich", "options.fov.max" to "Weit", "options.multiplier" to "×%1\$s")
        val labels = OptionsSpec.Labels { key, data -> texts[key]?.format(*data) ?: OptionsSpec.Labels.ENGLISH_LABELS.tr(key, *data) }
        assertEquals("Sichtfeld: 90", OptionsSpec.fov(90, labels))
        assertEquals("Sichtfeld: Üblich", OptionsSpec.fov(70, labels))
        assertEquals("Sichtfeld: Weit", OptionsSpec.fov(110, labels))
        assertEquals("Notification Time: ×1.5", OptionsSpec.notificationTime("Notification Time", 1.5, labels))
        assertEquals("×4", OptionsSpec.anisotropic(2, labels))
    }

    @Test
    fun `option labels`() {
        assertEquals("FOV: Default", OptionsSpec.fov(70))
        assertEquals("FOV: 90", OptionsSpec.fov(90))
        assertEquals("FOV: 110", OptionsSpec.fov(110))
        assertEquals("Render Distance: 12 Chunks", OptionsSpec.chunks("Render Distance", 12))
        assertEquals("Max Framerate: Unlimited", OptionsSpec.maxFramerate(260))
        assertEquals("Max Framerate: 120 FPS", OptionsSpec.maxFramerate(120))
        assertEquals("Width: 320px", OptionsSpec.pixels("Width", OptionsSpec.chatWidth(1.0)))
        assertEquals("Width: 40px", OptionsSpec.pixels("Width", OptionsSpec.chatWidth(0.0)))
        assertEquals("Unfocused Height: 90px", OptionsSpec.pixels("Unfocused Height", OptionsSpec.chatHeight(0.4375)))
        assertEquals("options.biomeBlendRadius.5", OptionsSpec.biomeBlendKey(2))
        assertEquals("Biome Blend: 5x5 (Normal)", OptionsSpec.generic("Biome Blend", "5x5 (Normal)"))
        assertEquals("Brightness: Default", OptionsSpec.brightness(0.5))
        assertEquals("Brightness: 25", OptionsSpec.brightness(0.257))
        assertEquals("Brightness: Moody", OptionsSpec.brightness(0.0))
        assertEquals("Brightness: Bright", OptionsSpec.brightness(1.0))
        assertEquals("Sensitivity: 100%", OptionsSpec.sensitivity(0.5))
        assertEquals("Sensitivity: 66%", OptionsSpec.sensitivity(0.333))
        assertEquals("Sensitivity: *yawn*", OptionsSpec.sensitivity(0.0))
        assertEquals("Sensitivity: HYPERSPEED!!!", OptionsSpec.sensitivity(1.0))
        assertEquals("Chat Text Opacity: 100%", OptionsSpec.chatOpacity(1.0))
        assertEquals("Chat Text Opacity: 10%", OptionsSpec.chatOpacity(0.0))
        assertEquals("Chat Delay: None", OptionsSpec.chatDelay(0.0))
        assertEquals("Chat Delay: 1.5 second(s)", OptionsSpec.chatDelay(1.5))
        assertEquals("Chunk Fade-In: 0.75 s", OptionsSpec.chunkFade("Chunk Fade-In", 0.75))
        assertEquals("Chunk Fade-In: Off", OptionsSpec.chunkFade("Chunk Fade-In", 0.0))
        assertEquals("Notification Time: 1.0x", OptionsSpec.notificationTime("Notification Time", 1.0))
        assertEquals("Anisotropic Filtering: 4x", OptionsSpec.generic("Anisotropic Filtering", OptionsSpec.anisotropic(2)))
        assertEquals("GUI Scale: Auto", OptionsSpec.guiScale(0))
        assertEquals("GUI Scale: 3", OptionsSpec.guiScale(3))
        assertEquals("Scroll Sensitivity: 1.00", OptionsSpec.scrollSensitivity(1.0))
        assertEquals("Master Volume: Off", OptionsSpec.percentOrOff("Master Volume", 0.0))
        assertEquals("Master Volume: 50%", OptionsSpec.percentOrOff("Master Volume", 0.5))
        assertEquals("Fullscreen: On", OptionsSpec.onOff("Fullscreen", true))
    }

    /** Statement 34: the label formats and on and off are looked up, so a language changes them (texts of the ja_jp and de_de language files). */
    @Test
    fun `option labels in another language`() {
        val japanese = mapOf("options.generic_value" to "%s：%s", "options.percent_value" to "%s：%s%%", "options.pixel_value" to "%s：%spx", "options.on" to "オン", "options.off" to "オフ")
        val ja = OptionsSpec.Labels { key, data -> japanese[key]!!.format(*data) }
        assertEquals("字幕の表示：オフ", OptionsSpec.onOff("字幕の表示", false, ja))
        assertEquals("主音量：オフ", OptionsSpec.percentOrOff("主音量", 0.0, ja))
        assertEquals("主音量：50%", OptionsSpec.percentOrOff("主音量", 0.5, ja))
        assertEquals("幅：320px", OptionsSpec.pixels("幅", 320, ja))
        val german = mapOf("options.generic_value" to "%s: %s", "options.percent_value" to "%s: %s %%", "options.gamma" to "Helligkeit", "options.gamma.default" to "Standard", "options.gamma.min" to "Düster", "options.gamma.max" to "Hell")
        val de = OptionsSpec.Labels { key, data -> german[key]!!.format(*data) }
        assertEquals("Musik: 100 %", OptionsSpec.percent("Musik", 1.0, de))
        assertEquals("Helligkeit: Standard", OptionsSpec.brightness(0.5, de))
        assertEquals("Helligkeit: 25", OptionsSpec.brightness(0.257, de))
    }

    @Test
    fun `integer slider mapping`() {
        assertEquals(0.5f, OptionsSpec.toSlider(70, 30, 110), 1.0e-6f)
        assertEquals(70, OptionsSpec.fromSlider(0.5f, 30, 110))
        assertEquals(110, OptionsSpec.fromSlider(1.0f, 30, 110))
        assertEquals(30, OptionsSpec.fromSlider(0.0f, 30, 110))
        assertEquals(0.0f, OptionsSpec.toSlider(30, 30, 110))
        assertEquals(1.0f, OptionsSpec.toSlider(110, 30, 110))
    }

    @Test
    fun `enum slider mapping`() {
        assertEquals(0.0f, OptionsSpec.toEnumSlider(0, 4))
        assertEquals(1.0f / 3.0f, OptionsSpec.toEnumSlider(1, 4), 1.0e-6f)
        assertEquals(1.0f, OptionsSpec.toEnumSlider(3, 4))
        assertEquals(0, OptionsSpec.fromEnumSlider(0.0f, 4))
        assertEquals(1, OptionsSpec.fromEnumSlider(1.0f / 3.0f, 4))
        assertEquals(3, OptionsSpec.fromEnumSlider(1.0f, 4))
    }

    @Test
    fun `options screen corners`() {
        val small = OptionsSpec.options(427, 240)
        assertEquals(Point(59, 29), small.fov)
        assertEquals(Point(217, 29), small.online)
        assertEquals(Point(55, 87), small.grid)
        assertEquals(listOf(59, 217), small.buttons.map { it.x }.distinct())
        assertEquals(listOf(87, 111, 135, 159, 183), small.buttons.map { it.y }.distinct())
        assertEquals(Point(113, 214), small.done)
        assertEquals(12, OptionsSpec.optionsTitleY(240))

        val large = OptionsSpec.options(480, 270)
        assertEquals(Point(86, 29), large.fov)
        assertEquals(Point(244, 29), large.online)
        assertEquals(listOf(86, 244), large.buttons.map { it.x }.distinct())
        assertEquals(listOf(91, 115, 139, 163, 187), large.buttons.map { it.y }.distinct())
        assertEquals(Point(140, 244), large.done)
    }

    @Test
    fun `options list rows`() {
        assertEquals(174, OptionsSpec.listHeight(240))
        val first = OptionsSpec.firstRowTop(33)
        assertEquals(35, first)
        assertEquals(18, OptionsSpec.headerHeight(true))
        assertEquals(36, OptionsSpec.headerHeight(false))
        val fullscreen = first + OptionsSpec.headerHeight(true)
        assertEquals(Point(58, 55), Point(OptionsSpec.rowLeft(427), fullscreen + 2))
        assertEquals(Point(58, 80), Point(OptionsSpec.rowLeft(427), fullscreen + OptionsSpec.ROW_HEIGHT + 2))
        assertEquals(Point(218, 80), Point(OptionsSpec.rightColumn(427), fullscreen + OptionsSpec.ROW_HEIGHT + 2))
        assertEquals(105, fullscreen + 2 * OptionsSpec.ROW_HEIGHT + 2)
        assertEquals(Point(58, 37), Point(OptionsSpec.rowLeft(427), first + 2))
        assertEquals(62, first + OptionsSpec.ROW_HEIGHT + 2)
        assertEquals(376, OptionsSpec.scrollBarX(427))
        assertEquals(403, OptionsSpec.scrollBarX(480))
    }

    @Test
    fun `key binds rows`() {
        assertEquals(251, OptionsSpec.keyButtonX(427))
        assertEquals(331, OptionsSpec.resetButtonX(427))
        assertEquals(45, OptionsSpec.keyNameX(427))
        assertEquals(41, OptionsSpec.keyNameY(35))
        assertEquals(245, OptionsSpec.keyConflictStripeX(427))
        assertTrue(OptionsSpec.conflicts("key.w", "key.w", "unbound", false, true))
        assertFalse(OptionsSpec.conflicts("key.w", "key.w", "unbound", true, true))
        assertFalse(OptionsSpec.conflicts("unbound", "unbound", "unbound", false, false))
        assertFalse(OptionsSpec.conflicts("key.w", "key.s", "unbound", false, false))
    }

    @Test
    fun `control click row is mac only`() {
        assertTrue(ControlsSettingsMenu.showsCtrlClick(OSTypes.MAC))
        assertFalse(ControlsSettingsMenu.showsCtrlClick(OSTypes.LINUX))
        assertFalse(ControlsSettingsMenu.showsCtrlClick(OSTypes.WINDOWS))
    }

    @Test
    fun `graphics presets`() {
        val fast = OptionsSpec.preset(OptionsSpec.Preset.FAST)!!
        assertEquals(8, fast.renderDistance)
        assertEquals(0.75, fast.entityDistance)
        assertEquals("None", fast.textureFiltering)
        val fabulous = OptionsSpec.preset(OptionsSpec.Preset.FABULOUS)!!
        assertTrue(fabulous.improvedTransparency)
        assertEquals("Anisotropic", fabulous.textureFiltering)
        assertEquals("RGSS", OptionsSpec.preset(OptionsSpec.Preset.FABULOUS, badAnisotropic = true)!!.textureFiltering)
        assertEquals("4x", OptionsSpec.anisotropic(fabulous.anisotropic).substringAfter(": "))
        assertNull(OptionsSpec.preset(OptionsSpec.Preset.CUSTOM))
    }

    @Test
    fun `options list rows cut by the list edges still draw`() {
        // Video Settings at 427 by 240: list 33 to 207; a row whose top is 190 sticks out below the list but draws clipped
        assertTrue(OptionsSpec.entryDrawn(190, 25, 33, 207))
        assertTrue(OptionsSpec.entryDrawn(207, 25, 33, 207))
        assertFalse(OptionsSpec.entryDrawn(208, 25, 33, 207))
        assertTrue(OptionsSpec.entryDrawn(8, 25, 33, 207))
        assertFalse(OptionsSpec.entryDrawn(7, 25, 33, 207))
    }
}
