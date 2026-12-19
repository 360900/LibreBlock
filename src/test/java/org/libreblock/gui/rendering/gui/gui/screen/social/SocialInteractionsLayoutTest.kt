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

package org.libreblock.gui.rendering.gui.gui.screen.social

import org.junit.jupiter.api.Test
import org.libreblock.data.social.SocialList.Tabs
import org.libreblock.gui.rendering.gui.widgets.Rect
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** ui/social-accessibility 1.2 and 1.7: the frame, tab bar, tab header and list rectangles. */
class SocialInteractionsLayoutTest {

    @Test
    fun `tab content height is H minus 65`() {
        assertEquals(175, SocialInteractionsScreen.contentHeight(240))
        assertEquals(415, SocialInteractionsScreen.contentHeight(480))
    }

    @Test
    fun `layout at 427 by 240`() {
        val layout = SocialInteractionsScreen.rects(427, 240)
        assertEquals(Rect(103, 27, 220, 203), layout.content)
        assertEquals(Rect(95, 19, 236, 220), layout.frame)
        assertEquals(Rect(103, 27, 220, 20), layout.tabBar)
        assertEquals(listOf(103, 177, 250), layout.tabs)
        assertEquals(Rect(103, 55, 220, 32), layout.header)
        assertEquals(Rect(109, 60, 20, 20), layout.sort)
        assertEquals(Rect(132, 60, 185, 20), layout.search)
        assertEquals(Rect(109, 87, 208, 143), layout.list)
    }

    @Test
    fun `frame follows the content rectangle`() {
        val layout = SocialInteractionsScreen.rects(960, 540)
        val content = layout.content
        assertEquals(Rect(content.x - 8, content.y - 8, content.width + 16, content.height + 17), layout.frame)
        assertEquals(370, content.x)
        assertEquals(540 - 10, layout.list.y + layout.list.height)
        assertEquals(220, Tabs.entries.sumOf { it.width })
    }

    @Test
    fun `tab sprites`() {
        assertEquals("friends/tab_selected", SocialInteractionsScreen.tabSprite(selected = true, highlighted = false))
        assertEquals("friends/tab", SocialInteractionsScreen.tabSprite(selected = false, highlighted = false))
        assertEquals("friends/tab_focused", SocialInteractionsScreen.tabSprite(selected = true, highlighted = true))
        assertEquals("friends/tab_highlighted", SocialInteractionsScreen.tabSprite(selected = false, highlighted = true))
    }

    @Test
    fun `tab underline colors`() {
        assertEquals(0xFFFFFFFF.toInt(), SocialInteractionsScreen.underlineColor(selected = true))
        assertNull(SocialInteractionsScreen.underlineColor(selected = false))
    }

    @Test
    fun `title prefers the local motd then the remote server name`() {
        assertEquals(Pair("gui.player_interactions.title.full", "World"), SocialInteractionsScreen.titleParts(true, "World", "Remote"))
        assertEquals(Pair("gui.player_interactions.title.full", "Remote"), SocialInteractionsScreen.titleParts(false, "World", "Remote"))
        assertEquals(Pair("gui.player_interactions.title", ""), SocialInteractionsScreen.titleParts(false, null, null))
    }
}
