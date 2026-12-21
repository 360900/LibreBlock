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

import org.junit.jupiter.api.Test
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.audio.MusicToasts
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec.Visibility
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Test vectors of spec ui/screens: toasts and the now-playing panel. */
class ToastSpecTest {

    @Test
    fun `slide in and out`() {
        val animation = ToastSpec.Animation()
        assertTrue(animation.update(1000) { Visibility.SHOW })
        assertEquals(267.0f, ToastSpec.x(427, 160, 1.0f))
        assertFalse(animation.update(1300) { Visibility.SHOW })
        assertEquals(0.25f, animation.portion(1300), 1.0e-6f)
        assertEquals(387.0f, ToastSpec.x(427, 160, animation.portion(1300)))
        assertTrue(animation.update(1300) { Visibility.HIDE })
        assertEquals(1300L - 450L, animation.start)
        assertEquals(1.0f - 0.5625f, animation.portion(1300), 1.0e-6f)
        assertFalse(animation.finished(1300 + 150))
        assertTrue(animation.finished(1300 + 151))
    }

    @Test
    fun `visible time counts from the end of the slide in`() {
        val animation = ToastSpec.Animation()
        animation.update(0) { Visibility.SHOW }
        var seen = -1L
        animation.update(600) { seen = it; Visibility.SHOW }
        assertEquals(0L, seen)
        animation.update(1600) { seen = it; Visibility.SHOW }
        assertEquals(1000L, seen)
        assertTrue(animation.update(5600) { if (it >= ToastSpec.duration(1.0)) Visibility.HIDE else Visibility.SHOW })
    }

    @Test
    fun `slots and queue`() {
        val occupied = BooleanArray(ToastSpec.SLOTS)
        val queue = mutableListOf(32, 44, 32, 32, 32, 32)
        val placed = ToastSpec.place(queue, occupied) { it }
        assertEquals(listOf(0, 1, 3, 4), placed.map { it.second })
        assertEquals(listOf(32, 32), queue)
        assertEquals(44, ToastSpec.y(1, 44))
        assertEquals(2, ToastSpec.slotsNeeded(44))

        val partly = booleanArrayOf(true, false, true, false, false)
        val overtake = mutableListOf(44, 32)
        assertEquals(listOf(Pair(44, 3), Pair(32, 1)), ToastSpec.place(overtake, partly) { it })
        assertNull(ToastSpec.findSlots(BooleanArray(5) { true }, 1))
    }

    @Test
    fun `durations`() {
        assertEquals(5000L, ToastSpec.duration(1.0))
        assertEquals(10000L, ToastSpec.duration(1.0, long = true))
        assertEquals(2500L, ToastSpec.duration(0.5))
    }

    @Test
    fun `notification display time 2 (ui social-accessibility 3 10)`() {
        assertEquals(10000L, ToastSpec.duration(2.0))
        assertEquals(20000L, ToastSpec.duration(2.0, long = true))
        assertEquals(16000L, ToastSpec.tutorialDuration(2.0))
        assertEquals(4000L, ToastSpec.tutorialDuration(0.5))
    }

    @Test
    fun `system toast geometry`() {
        assertEquals(32, ToastSpec.System.height(1, 0))
        assertEquals(12, ToastSpec.System.titleTop(false))
        assertEquals(44, ToastSpec.System.height(1, 2))
        assertEquals(2, ToastSpec.slotsNeeded(44))
        assertEquals(7, ToastSpec.System.titleTop(true))
        assertEquals(19, ToastSpec.System.messageTop(1))
        assertEquals(31, ToastSpec.System.lineY(ToastSpec.System.messageTop(1), 1))
        assertEquals(190, ToastSpec.System.width(100))
        assertEquals(230, ToastSpec.System.width(200))
    }

    @Test
    fun `recipe toast cycles`() {
        assertEquals(1, ToastSpec.Recipe.index(2000, 1.0, 3))
        assertEquals(0, ToastSpec.Recipe.index(5500, 1.0, 3))
        assertEquals(0, ToastSpec.Recipe.index(4000, 1.0, 1))
        assertEquals(9.6f, ToastSpec.Recipe.STATION_ITEM, 1e-5f)
        val station = RawItemElement.forItem(ToastSpec.Recipe.STATION_ITEM)
        assertEquals(9.6f, station.x - RawItemElement.COUNT_OFFSET, 1e-5f)
        assertEquals(9.6f, station.y - RawItemElement.COUNT_OFFSET, 1e-5f)
        assertEquals(RawItemElement.DEFAULT_SIZE, RawItemElement.forItem(16.0f))
    }

    @Test
    fun `advancement toast with a two line title`() {
        assertEquals(255, ToastSpec.Advancement.headingAlpha(1000))
        assertEquals(127, ToastSpec.Advancement.headingAlpha(1350))
        assertEquals(126, ToastSpec.Advancement.titleAlpha(1650))
        assertEquals(252, ToastSpec.Advancement.titleAlpha(1800))
        assertEquals(252, ToastSpec.Advancement.titleAlpha(4000))
        val top = ToastSpec.Advancement.titleTop(2)
        assertEquals(listOf(7, 16), listOf(top, top + 9))
    }

    @Test
    fun `now playing panel and note tint`() {
        assertEquals(0xFFE6E6E6.toInt(), ToastSpec.NowPlaying.tint(0))
        assertEquals(ToastSpec.NowPlaying.dye(DyeColors.LIGHT_GRAY), ToastSpec.NowPlaying.tint(30))
        assertEquals(0xFFC4C4BC.toInt(), ToastSpec.NowPlaying.dye(DyeColors.LIGHT_GRAY))
        assertEquals(ToastSpec.NowPlaying.dye(DyeColors.WHITE), ToastSpec.NowPlaying.tint(360))
        assertEquals(ScreenSpec.mix(0xFFE6E6E6.toInt(), 0xFFC4C4BC.toInt(), 0.5f), ToastSpec.NowPlaying.tint(15))
        assertEquals(100, ToastSpec.NowPlaying.width(63))
        assertEquals(-50.0f, ToastSpec.NowPlaying.x(100, 0.5f))
    }

    @Test
    fun `toasts run unseen while the HUD is hidden (ui gaps C)`() {
        val animation = ToastSpec.Animation()
        val wanted = { time: Long -> if (time < ToastSpec.duration(1.0)) Visibility.SHOW else Visibility.HIDE }
        assertTrue(animation.update(0, wanted))
        assertEquals(listOf("in"), ToastSpec.sounds(listOf<String?>(null), animation.state, "in", "out"))
        assertFalse(ToastSpec.drawn(false))
        assertFalse(animation.update(600, wanted))
        assertFalse(animation.update(3000, wanted))
        assertTrue(ToastSpec.drawn(true))
        assertEquals(267.0f, ToastSpec.x(427, ToastSpec.WIDTH, animation.portion(3000)))
        assertEquals(0, ToastSpec.y(0, ToastSpec.SLOT_HEIGHT))
        assertFalse(animation.update(5599, wanted))
        assertTrue(animation.update(5600, wanted))
        assertEquals(listOf("out"), ToastSpec.sounds(listOf<String?>(), animation.state, "in", "out"))
        assertFalse(animation.finished(6199))
        assertTrue(animation.finished(6201))
    }

    @Test
    fun `now playing toast slides in, stays its visible time and hides when the music stops`() {
        val panel = ToastSpec.NowPlaying.Panel()
        panel.update(0, true)
        assertFalse(panel.active)
        assertEquals(0.0f, panel.portion(0))
        panel.show(1000, 5000)
        panel.update(1000, true)
        assertEquals(0.25f, panel.portion(1300))
        panel.update(1600, true)
        assertEquals(1.0f, panel.portion(1600))
        panel.update(6599, true)
        assertEquals(1.0f, panel.portion(6599))
        panel.update(6600, true)
        panel.update(6900, true)
        assertEquals(0.75f, panel.portion(6900))
        panel.update(7201, true)
        assertFalse(panel.active)

        panel.show(8000, 5000)
        panel.update(8000, true)
        panel.update(8600, true)
        panel.hide()
        panel.update(9000, false)
        assertEquals(1.0f, panel.portion(9000))
        assertEquals(0.75f, panel.portion(9300))
    }

    @Test
    fun `now playing toast shown again keeps its place for a new full time`() {
        val panel = ToastSpec.NowPlaying.Panel()
        panel.show(0, 5000)
        panel.update(0, true)
        panel.update(600, true)
        panel.update(4000, true)
        panel.show(4000, 5000)
        panel.update(8900, true)
        assertEquals(1.0f, panel.portion(8900))
        panel.destroy()
        assertFalse(panel.active)
        assertEquals(0.0f, panel.portion(8900))
    }

    @Test
    fun `music toast option change makes a new panel shown only with pause and toast and some volume`() {
        val panel = ToastSpec.NowPlaying.Panel()
        panel.show(0, 5000)
        panel.update(0, true)
        panel.update(600, true)
        assertTrue(panel.step > 0)
        panel.hide()
        panel.option(MusicToasts.PAUSE, 1.0f, 1000, 5000)
        assertFalse(panel.active)
        assertEquals(0, panel.step)
        panel.option(MusicToasts.PAUSE_AND_TOAST, 0.0f, 1100, 5000)
        panel.update(1100, true)
        assertFalse(panel.active)
        assertEquals(0.0f, panel.portion(1100))
        panel.option(MusicToasts.PAUSE_AND_TOAST, 0.5f, 1200, 5000)
        panel.update(1200, true)
        panel.update(1800, true)
        assertEquals(1.0f, panel.portion(1800))
        panel.option(MusicToasts.NEVER, 0.5f, 1300, 5000)
        assertFalse(panel.active)
    }

    @Test
    fun `now playing toast keeps the notification time it was displayed with`() {
        val panel = ToastSpec.NowPlaying.Panel()
        panel.show(0, 5000)
        panel.update(0, true)
        panel.show(100, 1000)
        panel.update(600, true)
        panel.update(5599, true)
        assertEquals(1.0f, panel.portion(5599))
        panel.update(5600, true)
        panel.update(5900, true)
        assertEquals(0.75f, panel.portion(5900))
    }

    @Test
    fun `now playing captures the notification multiplier when displayed`() {
        val panel = ToastSpec.NowPlaying.Panel()
        panel.show(0, ToastSpec.duration(2.0))
        panel.update(0, true)
        panel.update(600, true)
        panel.update(9600, true)
        assertEquals(1.0f, panel.portion(9600))
        panel.update(10600, true)
        panel.update(10900, true)
        assertEquals(0.75f, panel.portion(10900))
    }

    @Test
    fun `note tint advances only while a track plays`() {
        val panel = ToastSpec.NowPlaying.Panel()
        panel.update(1000, true)
        assertEquals(1, panel.step)
        panel.update(1025, true)
        assertEquals(1, panel.step)
        panel.update(1026, true)
        assertEquals(2, panel.step)
        panel.update(2000, false)
        assertEquals(2, panel.step)
    }

    @Test
    fun `where the now playing panel draws`() {
        assertTrue(ToastSpec.NowPlaying.toast(MusicToasts.PAUSE_AND_TOAST, false, true))
        assertFalse(ToastSpec.NowPlaying.toast(MusicToasts.PAUSE_AND_TOAST, true, true))
        assertFalse(ToastSpec.NowPlaying.toast(MusicToasts.PAUSE_AND_TOAST, false, false))
        assertFalse(ToastSpec.NowPlaying.toast(MusicToasts.PAUSE, false, true))
        assertTrue(ToastSpec.NowPlaying.pause(MusicToasts.PAUSE, 0.5f, true))
        assertTrue(ToastSpec.NowPlaying.pause(MusicToasts.PAUSE_AND_TOAST, 1.0f, true))
        assertFalse(ToastSpec.NowPlaying.pause(MusicToasts.NEVER, 1.0f, true))
        assertFalse(ToastSpec.NowPlaying.pause(MusicToasts.PAUSE, 0.0f, true))
        assertFalse(ToastSpec.NowPlaying.pause(MusicToasts.PAUSE, 1.0f, false))
    }

    @Test
    fun `music toast option values and track keys`() {
        assertEquals(MusicToasts.NEVER, MusicToasts.of("never"))
        assertEquals(MusicToasts.PAUSE, MusicToasts.of("pause"))
        assertEquals(MusicToasts.PAUSE_AND_TOAST, MusicToasts.of("pause_and_toast"))
        assertEquals(MusicToasts.NEVER, MusicToasts.of("unknown"))
        assertEquals("music.game.calm1", MusicToasts.key(minecraft("sounds/music/game/calm1.ogg")))
        assertEquals("custom.music.theme", MusicToasts.key(ResourceLocation("custom", "sounds/music/theme.ogg")))
    }
}
