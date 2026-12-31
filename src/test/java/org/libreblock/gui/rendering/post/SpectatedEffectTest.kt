/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.post

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.formatting.color.RGBColor
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Test vectors of rendering/post-effects: spectated entity effect (rules 24 and 25) and outline colours. */
class SpectatedEffectTest {

    @Test
    fun `entity effects`() {
        val effect = SpectatedEffect()
        effect.choose(minecraft("creeper"))
        assertEquals(minecraft("creeper"), effect.requested)
        effect.choose(minecraft("spider"))
        assertEquals(minecraft("spider"), effect.requested)
        effect.choose(minecraft("cave_spider"))
        assertEquals(minecraft("spider"), effect.requested)
        effect.choose(minecraft("enderman"))
        assertEquals(minecraft("invert"), effect.requested)
        effect.choose(minecraft("zombie"))
        assertNull(effect.id)
        assertFalse(effect.active)
    }

    @Test
    fun `toggle hides and shows the effect`() {
        val effect = SpectatedEffect()
        effect.choose(minecraft("creeper"))
        effect.toggle()
        assertNull(effect.requested)
        effect.toggle()
        assertEquals(minecraft("creeper"), effect.requested)
        effect.toggle()
        effect.choose(minecraft("creeper"))
        assertEquals(minecraft("creeper"), effect.requested)
    }

    @Test
    fun `toggle without an effect`() {
        val effect = SpectatedEffect()
        effect.toggle()
        assertTrue(effect.active)
        assertNull(effect.requested)
    }

    @Test
    fun `perspective change`() {
        val effect = SpectatedEffect()
        effect.choose(minecraft("enderman"))
        effect.choose(null)
        assertNull(effect.requested)
        effect.choose(minecraft("enderman"))
        assertEquals(minecraft("invert"), effect.requested)
    }

    @Test
    fun `outline colours`() {
        assertEquals(0, EntityOutline.color(false, null))
        assertEquals(0xFFFFFFFF.toInt(), EntityOutline.color(true, null))
        val team = Team("red")
        team.formatting = team.formatting.copy(color = RGBColor(0xFF5555))
        assertEquals(0xFFFF5555.toInt(), EntityOutline.color(true, team))
        assertEquals(0, EntityOutline.color(false, team))
        assertEquals(0xFF00FF00.toInt(), EntityOutline.color(true, team, 0x00FF00))
        assertEquals(0xFF000000.toInt(), EntityOutline.color(true, null, 0))
        assertEquals(0xFFFF5555.toInt(), EntityOutline.color(true, team, -1))
        assertEquals(0, EntityOutline.color(false, team, 0x00FF00))
    }
}
