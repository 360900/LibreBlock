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

package org.libreblock.gui.rendering.gui.hud

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.bossbar.Bossbar
import org.libreblock.data.bossbar.BossbarFlags
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.hud.elements.bossbar.BossbarLayout
import org.libreblock.gui.rendering.gui.hud.elements.scoreboard.ScoreboardSideElement
import org.libreblock.gui.rendering.gui.hud.elements.tab.TabListElement
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import java.util.UUID

@Test(groups = ["gui", "hud"])
class HudWideTextTest {

    fun `boss bar name stays centred on one line beyond the screen width`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session, Vec2f(960, 540))
        gui.context.font = GuiRenderTestUtil.font()
        session.bossbarManager.bossbars[UUID(1, 2)] = Bossbar(TextComponent("f".repeat(200)), progress = 1.0f, flags = BossbarFlags(0))
        val recorder = RecordingGuiConsumer()
        BossbarLayout(gui).forceRender(Vec2f.EMPTY, recorder, null)
        assertEquals(recorder.chars.map { it.start }, List(200) { Vec2f(-20 + 5 * it, 3) })
    }

    /** A line feed without a glyph draws the missing glyph and counts towards the width. */
    fun `a line feed in a boss bar name takes a glyph`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session, Vec2f(960, 540))
        session.bossbarManager.bossbars[UUID(1, 2)] = Bossbar(TextComponent("AAAA\nBB"), progress = 1.0f, flags = BossbarFlags(0))
        val translator = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = null
        }
        for (language in listOf(null, translator)) {
            gui.context.font = GuiRenderTestUtil.font().apply { this.language = { language } }
            val recorder = RecordingGuiConsumer()
            BossbarLayout(gui).forceRender(Vec2f.EMPTY, recorder, null)
            assertEquals(recorder.chars.map { it.start }, List(7) { Vec2f(463 + 5 * it, 3) })
        }
    }

    fun `scoreboard header stays centred on one line beyond the screen width`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session, Vec2f(960, 540))
        gui.context.font = GuiRenderTestUtil.font()
        session.scoreboard.positions[ScoreboardPositions.SIDEBAR] = ScoreboardObjective("side", TextComponent("f".repeat(200)))
        val recorder = RecordingGuiConsumer()
        ScoreboardSideElement(gui).forceRender(Vec2f.EMPTY, recorder, null)
        assertEquals(recorder.chars.map { it.start }, List(200) { Vec2f(-43 + 5 * it, 261) })
    }

    fun `tab list names stay on one line beyond the screen width`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session, Vec2f(960, 540))
        gui.context.font = GuiRenderTestUtil.font()
        session.tabList.uuid[UUID(0, 1)] = PlayerAdditional("f".repeat(200))
        val recorder = RecordingGuiConsumer()
        TabListElement(gui).forceRender(Vec2f.EMPTY, recorder, null)
        assertEquals(recorder.chars.map { it.start }, List(200) { Vec2f(25 + 5 * it, 10) })
    }
}
