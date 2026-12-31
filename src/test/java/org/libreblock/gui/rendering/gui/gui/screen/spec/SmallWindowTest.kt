/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.WarningColumn
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Pause.Row
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen.Point as Corner
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.CreateWorldScreen
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Screens larger than the window: widgets keep their size, headers and footers start at the left edge, centred layouts are cut off on both sides. */
class SmallWindowTest {

    @Test
    fun `smallest gui sizes`() {
        assertEquals(HudSpec.Size(1, 320, 240), HudSpec.scale(320, 240))
        assertEquals(HudSpec.Size(4, 320, 180), HudSpec.scale(1280, 720, forcedUnicode = true))
        assertEquals(HudSpec.Size(2, 160, 120), HudSpec.scale(320, 240, forcedUnicode = true))
        assertEquals(HudSpec.Size(4, 240, 180), HudSpec.scale(960, 720, forcedUnicode = true))
        assertEquals(HudSpec.Size(6, 267, 200), HudSpec.scale(1600, 1200, forcedUnicode = true))
        assertEquals(HudSpec.Size(1, 200, 150), HudSpec.scale(200, 150))
        assertEquals(HudSpec.Size(2, 100, 75), HudSpec.scale(200, 150, forcedUnicode = true))
    }

    @Test
    fun `header content and footer are cut off on the right only`() {
        val frame = ScreenSpec.HeaderFooter(160, 120)
        assertEquals(5, frame.centerX(150))
        assertEquals(0, frame.centerX(308))
        assertEquals(0, ScreenSpec.frameX(300, 308))
        assertEquals(6, ScreenSpec.frameX(320, 308))
        assertEquals(50, ScreenSpec.stackX(160, 200, 100))
        assertEquals(0, WorldListSpec.layout(160, 120, 60).buttons.first().x)
        assertEquals(0, WorldListSpec.layout(160, 120, 60).search.x)
        val options = OptionsSpec.options(160, 120)
        assertEquals(0, options.fov.x)
        assertEquals(158, options.serverListing.x)
        assertEquals(0, options.grid.x)
        val memory = OutOfMemoryScreen.layout(160, 240, 3)
        assertEquals(0, memory.panel.x)
        assertEquals(0, memory.toTitle.x)
    }

    @Test
    fun `accessibility screen`() {
        val narrow = AccessibilityOnboardingScreen.layout(320, 240, 2)
        assertEquals(101, narrow.top)
        assertEquals(Corner(8, 109), narrow.panel)
        assertEquals(374, AccessibilityOnboardingScreen.PANEL_WIDTH)
        assertEquals(26, AccessibilityOnboardingScreen.panelHeight(2))
        assertEquals(listOf(Corner(41, 151), Corner(199, 151), Corner(41, 179), Corner(199, 179)), narrow.buttons)
        assertEquals(Corner(85, 214), narrow.proceed)

        val wide = AccessibilityOnboardingScreen.layout(427, 240, 4)
        assertEquals(83, wide.top)
        assertEquals(Corner(26, 91), wide.panel)
        assertEquals(listOf(59, 217), wide.buttons.take(2).map { it.x })
        assertEquals(listOf(83 + 9 * 4 + 32, 83 + 9 * 4 + 60), listOf(wide.buttons[0].y, wide.buttons[2].y))
        assertEquals(120 - 121 - 9 * 4, AccessibilityOnboardingScreen.layout(160, 120, 4).top)
    }

    @Test
    fun `title screen`() {
        val full = ScreenSpec.Title.buttons(320, 240)
        assertEquals(108, full.first.y)
        assertEquals(204, full.options.y)
        assertEquals(204, full.quit.y)
        val low = ScreenSpec.Title.buttons(320, 180)
        assertEquals(93, low.first.y)
        assertEquals(165, low.iconsY)
        assertEquals(189, low.options.y)
        assertEquals(218, ScreenSpec.Title.buttons(320, 218).options.y + ScreenSpec.BUTTON_HEIGHT)
        assertEquals(217 / 4 + 164, ScreenSpec.Title.buttons(320, 217).options.y + ScreenSpec.BUTTON_HEIGHT)
        assertEquals(204 - 24, ScreenSpec.Title.buttons(320, 240, demo = true).options.y)
        assertEquals(-20, ScreenSpec.Title.buttons(160, 120).first.x)
    }

    @Test
    fun `pause screen`() {
        fun layout(width: Int, height: Int, custom: Boolean = false) = ScreenSpec.Pause.layout(width, height, custom, world = true)
        val full = layout(320, 240)
        assertEquals(Point(54, 18), full.origin)
        assertEquals(166, full.height)
        assertEquals(68, full.widgets[Row.BACK]!!.single().y)
        assertEquals(164, full.widgets[Row.DISCONNECT]!!.single().y)
        val low = layout(320, 180)
        assertEquals(3, low.origin.y)
        assertEquals(149, low.widgets[Row.DISCONNECT]!!.single().y)
        val cut = layout(320, 120)
        assertEquals(-11, cut.origin.y)
        assertEquals(39, cut.widgets[Row.BACK]!!.single().y)
        assertEquals(135, cut.widgets[Row.DISCONNECT]!!.single().y)
        assertEquals(190, layout(320, 240, custom = true).height)
    }

    @Test
    fun `world creation`() {
        assertEquals(Pair(5, 35), CreateWorldScreen.grid(320, 240, CreateWorldScreen.Tab.WORLD))
        assertEquals(25, CreateWorldScreen.grid(320, 180, CreateWorldScreen.Tab.GAME).second)
        for (tab in listOf(CreateWorldScreen.Tab.GAME, CreateWorldScreen.Tab.WORLD)) assertEquals(117, CreateWorldScreen.gridSize(tab).second)
        assertEquals(Pair(-75, 15), CreateWorldScreen.grid(160, 120, CreateWorldScreen.Tab.WORLD))
        fun gridBottom(height: Int) = CreateWorldScreen.grid(320, height, CreateWorldScreen.Tab.GAME).second + 117
        assertTrue(gridBottom(174) <= 174 - CreateWorldScreen.FOOTER)
        assertTrue(gridBottom(173) > 173 - CreateWorldScreen.FOOTER)
        assertEquals(24, CreateWorldScreen.grid(320, 169, CreateWorldScreen.Tab.GAME).second)
        assertTrue(CreateWorldScreen.grid(320, 168, CreateWorldScreen.Tab.GAME).second < CreateWorldScreen.TAB_HEIGHT)
    }

    @Test
    fun `confirmation of 20 lines`() {
        val (top, message, buttons) = ScreenSpec.Confirm.layout(320, 240, 20)
        assertEquals(22, top)
        assertEquals(39, message)
        assertEquals(Point(8, 22 + 196 - 20), buttons)
        val (cut, _, below) = ScreenSpec.Confirm.layout(320, 180, 20)
        assertEquals(-8, cut)
        assertEquals(188, below.y + 20)
    }

    @Test
    fun `alert button`() {
        assertEquals(136, PackScreenSpec.alertButton(320, 240, 3).y)
        assertEquals(216, PackScreenSpec.alertButton(320, 240, 15).y)
        assertEquals(119, PackScreenSpec.alertButton(320, 143, 1).y)
        assertEquals(118, PackScreenSpec.alertButton(320, 142, 1).y)
        assertEquals(96, PackScreenSpec.alertButton(160, 120, 15).y)
    }

    @Test
    fun `backup question and link notice`() {
        val lines = 4
        assertEquals(133 + 9 * lines, WorldListSpec.backupConfirm(320, lines).last().y)
        val notice = PackScreenSpec.warning(320, 240, 100, 200, 3)
        assertEquals(listOf(-25, 100, 225), notice.buttons.map { it.x })
        assertEquals(345, notice.buttons.last().x + 120)
    }

    @Test
    fun `warning column always fits the height`() {
        for (height in 120..240) {
            val rows = WarningColumn.place(320, height, box = height - WarningColumn.SPACE, check = 100)
            assertEquals(3, rows.first().y)
            assertEquals(height - 3, rows.last().y + ScreenSpec.BUTTON_HEIGHT)
        }
        assertEquals(6, WarningColumn.place(320, 240, 35, 100).last().x)
        assertEquals(-74, WarningColumn.place(160, 120, 20, 100).last().x)
    }
}
