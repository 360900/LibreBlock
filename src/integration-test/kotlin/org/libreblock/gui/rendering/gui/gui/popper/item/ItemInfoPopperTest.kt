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

package org.libreblock.gui.rendering.gui.gui.popper.item

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Item hover tooltip layout and feature-disabled line. */
@Test(groups = ["gui"])
class ItemInfoPopperTest {

    private fun text(popper: ItemInfoPopper): String = listOf("titleElement", "bodyElement").joinToString("\n") { name ->
        (ItemInfoPopper::class.java.getDeclaredField(name).apply { isAccessible = true }.get(popper) as TextElement).chatComponent.message
    }

    fun `a feature-disabled item shows the disabled line`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        val stack = ItemStack(session.registries.item[minecraft("stone")]!!)
        val disabled = session.language.forceTranslate(minecraft("item.disabled")).message
        session.features = emptySet()
        assertTrue(disabled in text(ItemInfoPopper(gui, Vec2f.EMPTY, stack, wrap = false)))
        session.features = setOf(minecraft("vanilla"))
        assertFalse(disabled in text(ItemInfoPopper(gui, Vec2f.EMPTY, stack, wrap = false)))
    }

    fun `a 2 pixel gap follows the title line`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        val stack = ItemStack(session.registries.item[minecraft("stone")]!!)
        val one = ItemInfoPopper(gui, Vec2f.EMPTY, stack, listOf(TextComponent("a")), wrap = false).size.y
        val two = ItemInfoPopper(gui, Vec2f.EMPTY, stack, listOf(TextComponent("a"), TextComponent("b")), wrap = false).size.y
        assertEquals(two, 2 * one + 2.0f)
    }
}
