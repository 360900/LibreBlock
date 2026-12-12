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
import org.libreblock.advancements.AdvancementFrames
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec.Visibility
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of spec ui/advancements-stats: advancement toasts (statements 27 to 30). */
class AdvancementToastTest {

    @Test
    fun `challenge toast phases`() {
        assertTrue(ToastSpec.Advancement.challenge(AdvancementFrames.CHALLENGE))
        val color = ToastSpec.Advancement.color(AdvancementFrames.CHALLENGE)
        assertEquals(0xFFFF88FF.toInt(), HudCanvas.alpha(ToastSpec.Advancement.headingAlpha(1200), color))
        assertEquals(0x7FFF88FF, HudCanvas.alpha(ToastSpec.Advancement.headingAlpha(1350), color))
        assertEquals(0, ToastSpec.Advancement.headingAlpha(1500))
        assertEquals(0, ToastSpec.Advancement.titleAlpha(1500))
        assertEquals(0x7EFFFFFF, HudCanvas.alpha(ToastSpec.Advancement.titleAlpha(1650)))
        assertEquals(0xFCFFFFFF.toInt(), HudCanvas.alpha(ToastSpec.Advancement.titleAlpha(1800)))
        assertEquals(7, ToastSpec.Advancement.titleTop(2))
        assertEquals(16, ToastSpec.Advancement.titleTop(2) + 9)
        assertEquals(16, ToastSpec.Advancement.titleTop(0))
        assertTrue(9999 < ToastSpec.duration(2.0))
        assertFalse(10000 < ToastSpec.duration(2.0))
    }

    @Test
    fun `task and goal toasts`() {
        assertFalse(ToastSpec.Advancement.challenge(AdvancementFrames.TASK))
        assertFalse(ToastSpec.Advancement.challenge(AdvancementFrames.GOAL))
        assertEquals(0xFFFFFF00.toInt(), ToastSpec.Advancement.color(AdvancementFrames.GOAL))
        assertEquals(0xFFFFFF00.toInt(), ToastSpec.Advancement.color(AdvancementFrames.TASK))
    }

    @Test
    fun `slide in at 300 ms in slot 1`() {
        val animation = ToastSpec.Animation()
        animation.update(1000) { Visibility.SHOW }
        var visible = -1L
        animation.update(1300) { visible = it; Visibility.SHOW }
        assertEquals(0.25f, animation.portion(1300))
        assertEquals(920.0f, ToastSpec.x(960, ToastSpec.WIDTH, animation.portion(1300)))
        assertEquals(32, ToastSpec.y(1, ToastSpec.SLOT_HEIGHT))
        assertEquals(0, visible)
        animation.update(1600) { visible = it; Visibility.SHOW }
        assertEquals(1.0f, animation.portion(1600))
        assertEquals(0, visible)
        animation.update(1700) { visible = it; Visibility.SHOW }
        assertEquals(100, visible)
    }

    @Test
    fun `hiding mid slide reverses smoothly`() {
        val animation = ToastSpec.Animation()
        animation.update(1000) { Visibility.SHOW }
        assertTrue(animation.update(1300) { Visibility.HIDE })
        assertEquals(850, animation.start)
        assertEquals(Visibility.HIDE, animation.state)
        assertFalse(animation.finished(1450))
        assertTrue(animation.finished(1451))
    }

    @Test
    fun `five slots and a queue`() {
        val occupied = BooleanArray(ToastSpec.SLOTS)
        val queue = MutableList(6) { it }
        assertEquals(listOf(0, 1, 2, 3, 4), ToastSpec.place(queue, occupied) { ToastSpec.SLOT_HEIGHT }.map { it.second })
        assertEquals(listOf(5), queue)
        occupied[2] = false
        assertEquals(listOf(Pair(5, 2)), ToastSpec.place(queue, occupied) { ToastSpec.SLOT_HEIGHT })
        assertTrue(queue.isEmpty())
    }

    @Test
    fun `one visibility sound per frame and challenge sounds once`() {
        assertEquals(listOf("challenge"), ToastSpec.sounds(listOf("challenge", "challenge", null), null, "in", "out"))
        assertEquals(listOf("in"), ToastSpec.sounds(emptyList<String>(), Visibility.SHOW, "in", "out"))
        assertEquals(listOf("challenge", "out"), ToastSpec.sounds(listOf("challenge"), Visibility.HIDE, "in", "out"))
    }
}
