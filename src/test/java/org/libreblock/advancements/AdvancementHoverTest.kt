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

package org.libreblock.advancements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AdvancementHoverTest {

    private fun tab(hidden: Boolean = false): AdvancementTab {
        val display = AdvancementDisplay(ChatComponent.of("T"), ChatComponent.of("D"), ItemStackTemplate(1, 1, ItemComponents.EMPTY), AdvancementFrames.TASK, ResourceLocation("minecraft", "b"), Vec2f.EMPTY, hidden = hidden)
        val tab = AdvancementTab(0, AdvancementNode(ResourceLocation("minecraft", "r"), Advancement(null, display, emptySet(), listOf(listOf("x"))), null))
        tab.center()
        return tab
    }

    @Test
    fun `fade rises while hovered and falls after`() {
        val tab = tab()
        val fades: MutableList<Pair<Float, Int>> = mutableListOf()
        repeat(5) {
            tab.tick(108, 48) { null }
            fades += Pair(tab.fade, tab.fadeAlpha)
        }
        assertSame(tab.rootWidget, tab.hovered)
        repeat(2) {
            tab.tick(0, 0) { null }
            fades += Pair(tab.fade, tab.fadeAlpha)
        }
        assertNull(tab.hovered)
        assertEquals(listOf(0.06f, 0.12f, 0.18f, 0.24f, 0.3f, 0.18f, 0.06f), fades.map { Math.round(it.first * 100.0f) / 100.0f })
        assertEquals(listOf(15, 30, 45, 61, 76, 45, 15), fades.map { it.second })
    }

    @Test
    fun `hover bounds are inclusive and inside the viewport`() {
        val tab = tab()
        tab.tick(103, 43) { null }
        assertSame(tab.rootWidget, tab.hovered)
        tab.tick(129, 69) { null }
        assertSame(tab.rootWidget, tab.hovered)
        tab.tick(130, 69) { null }
        assertNull(tab.hovered)
        tab.scrollX = -10.0
        tab.scrollY = -10.0
        tab.tick(0, 0) { null }
        assertNull(tab.hovered)
        val hidden = tab(hidden = true)
        hidden.tick(108, 48) { null }
        assertNull(hidden.hovered)
        hidden.tick(108, 48) { AdvancementProgress.reconcile(listOf(listOf("x")), mapOf("x" to 1L)) }
        assertSame(hidden.rootWidget, hidden.hovered)
    }

    @Test
    fun `box width`() {
        assertEquals(80, AdvancementHover.titleWidth(listOf(60)))
        assertEquals(80, AdvancementHover.titleWidth(emptyList()))
        assertEquals(120, AdvancementHover.titleWidth(listOf(120, 50)))
        assertEquals(0, AdvancementHover.progressWidth(1) { error("not measured") })
        assertEquals(23, AdvancementHover.progressWidth(3) { 15 })
        assertEquals(109, AdvancementHover.preferredWidth(80, 0))
        assertEquals(117, AdvancementHover.boxWidth(109, listOf(90, 90)))
        assertEquals(158, AdvancementHover.boxWidth(109, listOf(150)))
    }

    @Test
    fun `description split prefers the first close margin`() {
        val asked: MutableList<Int> = mutableListOf()
        val close = AdvancementHover.splitDescription(100, { asked += it; listOf(it - 15.0f) }, { it })
        assertEquals(listOf(100, 90, 110), asked)
        assertEquals(listOf(95.0f), close)
        val closest = AdvancementHover.splitDescription(100, { listOf(if (it == 75) 80.0f else 40.0f) }, { it })
        assertEquals(listOf(80.0f), closest)
    }

    @Test
    fun `hover box below and right`() {
        val box = AdvancementHover.Box(960, 354, 103, 43, 0, 0, 117, 1, 2)
        assertFalse(box.left)
        assertFalse(box.above)
        assertEquals(26, box.barHeight)
        assertEquals(24, box.descriptionHeight)
        assertEquals(listOf(103, 43, 50), listOf(box.boxLeft, box.titleBoxTop, box.titleBoxHeight))
        assertEquals(listOf(135, 52), listOf(box.titleX, box.textY))
        assertEquals(listOf(108, 69), listOf(box.descriptionX, box.descriptionY))
        assertEquals(103 + 117 - 20 - 5, box.progressX(20))
    }

    @Test
    fun `hover box opens upward near the bottom`() {
        val box = AdvancementHover.Box(960, 354, 103, 70, 0, 0, 117, 1, 2)
        assertEquals(96, box.barBottom)
        assertTrue(box.above)
        assertEquals(listOf(103, 46, 50), listOf(box.boxLeft, box.titleBoxTop, box.titleBoxHeight))
        assertEquals(listOf(108, 53), listOf(box.descriptionX, box.descriptionY))
    }

    @Test
    fun `hover box opens left near the right edge`() {
        val box = AdvancementHover.Box(600, 354, 103, 43, 0, 0, 117, 1, 0)
        assertTrue(box.left)
        assertEquals(103 - 117 + 32, box.boxLeft)
        assertEquals(box.boxLeft + 5, box.titleX)
        assertEquals(103 - 20, box.progressX(20))
    }

    @Test
    fun `title bar split`() {
        assertEquals(AdvancementHover.Bar(60, left = true, right = true, frame = false), AdvancementHover.bar(199.0f / 200.0f, 120))
        assertEquals(AdvancementHover.Bar(60, left = false, right = false, frame = false), AdvancementHover.bar(1.0f / 200.0f, 120))
        assertEquals(AdvancementHover.Bar(40, left = true, right = false, frame = false), AdvancementHover.bar(1.0f / 3.0f, 120))
        assertEquals(AdvancementHover.Bar(60, left = true, right = true, frame = true), AdvancementHover.bar(1.0f, 120))
        assertEquals(AdvancementHover.Bar(60, left = false, right = false, frame = false), AdvancementHover.bar(0.0f, 120))
    }
}
