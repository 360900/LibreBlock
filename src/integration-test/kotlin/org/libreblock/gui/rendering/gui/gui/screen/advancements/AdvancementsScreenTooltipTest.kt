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

package org.libreblock.gui.rendering.gui.gui.screen.advancements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.advancements.Advancement
import org.libreblock.advancements.AdvancementDisplay
import org.libreblock.advancements.AdvancementFrames
import org.libreblock.advancements.AdvancementTab
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** The tab tooltip follows the tabs below a resting pointer. */
@Test(groups = ["gui"])
class AdvancementsScreenTooltipTest {
    private val session by lazy { SessionTestUtil.createSession() }
    private val renderer by lazy { GuiRenderTestUtil.create(session, Vec2f(427.0f, 240.0f)).apply { this::popper.forceSet(PopperManager(this)) } }
    private val screen by lazy { AdvancementsScreen(renderer) }
    private val secondTab = AdvancementTab.box(1, AdvancementTab.windowLeft(427), AdvancementTab.windowTop(240), false).let { Vec2f(it.x + 5, it.y + 5) }

    private fun update(vararg roots: String, removed: String? = null) {
        val display = AdvancementDisplay(ChatComponent.of("T"), ChatComponent.of("D"), ItemStackTemplate(1, 1, ItemComponents.EMPTY), AdvancementFrames.TASK, minecraft("b"), Vec2f.EMPTY)
        session.advancements.update(false, roots.map { minecraft(it) to Advancement(null, display, emptySet(), listOf(listOf("x"))) }, setOfNotNull(removed?.let { minecraft(it) }), emptyMap(), false)
    }

    private fun tooltips(): Int {
        screen.drawAsync()
        return renderer.popper.shown.count { !it.dead }
    }

    fun `tooltip follows added and removed tabs`() {
        update("a")
        screen.onOpen()
        screen.onMouseEnter(secondTab, secondTab)
        assertEquals(tooltips(), 0)
        update("b")
        assertEquals(tooltips(), 1)
        assertEquals(tooltips(), 1)
        update(removed = "b")
        assertEquals(tooltips(), 0)
        update("b")
        assertEquals(tooltips(), 1)
        screen.onMouseLeave()
        assertEquals(tooltips(), 0)
    }
}
