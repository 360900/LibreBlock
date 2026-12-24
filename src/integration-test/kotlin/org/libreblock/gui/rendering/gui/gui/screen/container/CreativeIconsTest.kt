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

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.container.stack.ItemStack
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The icons the creative inventory opens with are drawn before it opens. */
@Test(groups = ["creative"])
class CreativeIconsTest {

    fun `the icons are the tab buttons and the first page`() {
        val session = CreativeTestUtil.session()
        val contents = CreativeTestUtil.contents(registries = session.registries)
        val previous = CreativeInventory.selected
        try {
            for ((selected, shown) in listOf(CreativeTabs.DEFAULT to CreativeTabs.DEFAULT, CreativeTabs.INVENTORY to CreativeTabs.DEFAULT, CreativeTabs.SEARCH to CreativeTabs.SEARCH)) {
                CreativeInventory.selected = selected
                val icons = CreativeIcons.icons(session, contents)
                assertEquals(icons.take(contents.shown.size).map { it.id }, contents.shown.map { it.icon.path })
                assertEquals(icons.drop(contents.shown.size), contents[shown].items.take(45))
            }
        } finally {
            CreativeInventory.selected = previous
        }
    }

    fun `one icon is drawn a frame`() {
        val session = CreativeTestUtil.session()
        session.withGui {
            val icons = CreativeIcons.icons(session, CreativeTestUtil.contents(registries = session.registries)).take(4)
            val drawn = ArrayList<ItemStack>()
            context.queue.clear()
            CreativeIcons.prepare(context, session, icons) { drawn += it }
            for (frame in 1..6) {
                context.queue.work(context.queue.size)
                assertEquals(drawn, icons.take(frame))
            }
            assertEquals(context.queue.size, 0)
        }
    }

    fun `no icon is drawn for a session that is not shown any more`() {
        val session = CreativeTestUtil.session()
        session.withGui {
            val drawn = ArrayList<ItemStack>()
            context.queue.clear()
            CreativeIcons.prepare(context, session, CreativeIcons.icons(session, CreativeTestUtil.contents(registries = session.registries))) { drawn += it }
            context.queue.work(context.queue.size)
            context.session = null
            context.queue.work(context.queue.size)
            assertEquals(drawn.size, 1)
            assertTrue(context.queue.size == 0)
        }
    }
}
