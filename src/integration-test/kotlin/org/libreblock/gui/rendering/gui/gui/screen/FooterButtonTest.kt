/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.gui.gui.screen.advancements.AdvancementsScreen
import org.libreblock.gui.rendering.gui.gui.screen.statistics.StatisticsScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["gui"])
class FooterButtonTest {

    private fun doneY(screen: Any) = screen::class.java.getDeclaredMethod("getDoneY").apply { isAccessible = true }.invoke(screen) as Int

    private fun renderer() = GuiRenderTestUtil.create(Vec2f(854.0f, 480.0f)).apply { context.session = SessionTestUtil.createSession() }

    /** A 20-high footer button sits at H - 26 (214 at H 240). */
    fun `advancements and statistics done buttons sit at H - 26`() {
        val renderer = renderer()
        val height = renderer.scaledSize.y.toInt()
        assertEquals(doneY(AdvancementsScreen(renderer)), height - 26)
        assertEquals(doneY(StatisticsScreen(renderer)), height - 26)
    }
}
