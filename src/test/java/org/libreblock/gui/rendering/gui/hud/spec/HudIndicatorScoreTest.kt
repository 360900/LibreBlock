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

package org.libreblock.gui.rendering.gui.hud.spec

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Test
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.accessibility.AccessibilityEffects
import org.libreblock.gui.rendering.gui.hud.TotemActivation
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.AttackIndicator
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.BlankFormat
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.FixedFormat
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.StyledFormat
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Spec ui/hud statements 12, 16, 49, 56 and 72. */
class HudIndicatorScoreTest {

    @Test
    fun `crosshair attack indicator`() {
        assertEquals(AttackIndicator.FULL, HudSpec.crosshairAttackIndicator(1.0f, 12.5f, living = true, alive = true, inRange = true))
        assertEquals(AttackIndicator.NONE, HudSpec.crosshairAttackIndicator(1.0f, 12.5f, living = true, alive = true, inRange = false))
        assertEquals(AttackIndicator.NONE, HudSpec.crosshairAttackIndicator(1.0f, 5.0f, living = true, alive = true, inRange = true))
        assertEquals(AttackIndicator.NONE, HudSpec.crosshairAttackIndicator(1.0f, 12.5f, living = true, alive = false, inRange = true))
        assertEquals(AttackIndicator.NONE, HudSpec.crosshairAttackIndicator(1.0f, 12.5f, living = false, alive = false, inRange = false))
        assertEquals(AttackIndicator.PROGRESS, HudSpec.crosshairAttackIndicator(0.5f, 12.5f, living = true, alive = true, inRange = true))
        assertEquals(8, HudSpec.crosshairAttackProgress(0.5f))
    }

    @Test
    fun `nausea overlay`() {
        val strength = AccessibilityEffects.nauseaOverlay(0.0f, 0.5f, 0.5f)
        assertEquals(0.25f, strength, 0.0001f)
        assertEquals(1.75f, HudSpec.nauseaSize(strength), 0.0001f)
        assertEquals(0xFF0C190C.toInt(), HudSpec.nauseaTint(strength))
        assertEquals(0.0f, AccessibilityEffects.nauseaOverlay(0.1f, 0.5f, 0.5f))
        assertEquals(0.0f, AccessibilityEffects.nauseaOverlay(0.0f, 0.5f, 1.0f))
        assertEquals(0.55f, HudSpec.additiveBlend(0.5f, 0.05f), 0.0001f)
    }

    @Test
    fun `totem matrix translates scales then rotates about y x and z`() {
        fun matrix(y: Float, x: Float, z: Float) = TotemActivation.matrix(TotemActivation.Transform(Vec3f(1.0f, 2.0f, -3.0f), 0.8f, y, x, z))
        assertVector(Vec3f(1.0f, 2.0f, -3.0f), matrix(0.0f, 0.0f, 0.0f) * Vec3f.EMPTY)
        assertVector(Vec3f(1.0f, 2.0f, -3.8f), matrix(90.0f, 0.0f, 0.0f) * Vec3f(1.0f, 0.0f, 0.0f))
        assertVector(Vec3f(1.0f, 2.8f, -3.0f), matrix(90.0f, 0.0f, 90.0f) * Vec3f(1.0f, 0.0f, 0.0f))
        assertVector(Vec3f(1.0f, 2.0f, -2.2f), matrix(0.0f, 90.0f, 90.0f) * Vec3f(1.0f, 0.0f, 0.0f))

        val half = TotemActivation.computeTransform(20, 0.0f, 0.0f, 0.0f, 960.0f, 540.0f)
        assertEquals(-1.0001075f, half.translation.z, 0.00001f)
        assertEquals(899.98925f, half.rotateYDeg, 0.001f)
        assertEquals(-3.92165f, half.rotateXDeg, 0.0001f)
    }

    private fun assertVector(expected: Vec3f, actual: Vec3f) {
        assertEquals(expected.x, actual.x, 0.0001f)
        assertEquals(expected.y, actual.y, 0.0001f)
        assertEquals(expected.z, actual.z, 0.0001f)
    }

    @Test
    fun `number formats`() {
        val red = HudSpec.SIDEBAR_FORMAT.format(5) as TextComponent
        assertEquals("5", red.message)
        assertEquals(ChatColors.RED, red.color)
        assertEquals(ChatColors.YELLOW, (HudSpec.TAB_LIST_FORMAT.format(-3) as TextComponent).color)
        assertEquals("", BlankFormat.format(5).message)
        assertEquals("x", FixedFormat(TextComponent("x")).format(5).message)
        val bold = StyledFormat(mapOf("bold" to 1.toByte())).format(12) as TextComponent
        assertEquals("12", bold.message)
        assertNull(bold.color)
    }

    @Test
    fun `score text uses its own format then the objective's then the default`() {
        val own = FixedFormat(TextComponent("own"))
        val objective = FixedFormat(TextComponent("objective"))
        assertEquals("own", HudSpec.scoreText(4, own, objective, HudSpec.SIDEBAR_FORMAT).message)
        assertEquals("objective", HudSpec.scoreText(4, null, objective, HudSpec.SIDEBAR_FORMAT).message)
        assertEquals("4", HudSpec.scoreText(4, null, null, HudSpec.SIDEBAR_FORMAT).message)
        assertEquals("", HudSpec.scoreText(4, BlankFormat, objective, HudSpec.SIDEBAR_FORMAT).message)
    }

    @Test
    fun `sidebar entries`() {
        val scores = listOf("b" to 3, "#hidden" to 99, "A" to 3, "c" to 7) + (0 until 20).map { "p$it" to -it }
        val entries = HudSpec.sidebarEntries(scores) { it }
        assertEquals(15, entries.size)
        assertEquals(listOf("c", "A", "b", "p0"), entries.take(4).map { it.first })
        assertEquals("Display", HudSpec.ownerText("owner", ChatComponent.of("Display"), null).message)
        assertEquals("owner", HudSpec.ownerText("owner", null, null).message)
    }

    @Test
    fun `team decoration colours prefix, name and suffix where they set no colour`() {
        val gold = ChatColors.GOLD.rgb()
        val team = TeamFormatting(TextComponent("blue"), TextComponent("[B] "), TextComponent(" *").color(gold), ChatColors.BLUE.rgb())
        val display = ChatComponent.of("Display")
        val parts = (HudSpec.ownerText("owner", display, team) as BaseComponent).parts.map { it as TextComponent }
        assertEquals(listOf("[B] ", "Display", " *"), parts.map { it.message })
        assertEquals(listOf(ChatColors.BLUE.rgb(), ChatColors.BLUE.rgb(), gold), parts.map { it.color?.rgb() })
        assertNull((display as TextComponent).color)
        assertNull((team.prefix as TextComponent).color)
    }
}
