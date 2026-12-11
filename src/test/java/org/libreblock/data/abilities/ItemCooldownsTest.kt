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

package org.libreblock.data.abilities

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.models.item.ItemStackComponents
import org.libreblock.gui.rendering.models.item.ItemTestUtil.stack

class ItemCooldownsTest {

    @Test
    fun `vector 14 cooldown fraction and overlay`() {
        val cooldowns = ItemCooldowns()
        val pearl = stack("ender_pearl")
        cooldowns[cooldowns.group(pearl)] = 20
        repeat(5) { cooldowns.tick() }
        val fraction = cooldowns.fraction(pearl, 0.5f)
        assertEquals(0.725f, fraction, 1.0E-6f)
        assertEquals(Pair(4, 16), HudSpec.cooldownOverlay(0, fraction))
    }

    @Test
    fun `cooldowns tick and expire`() {
        val cooldowns = ItemCooldowns()
        val pearl = stack("ender_pearl")
        assertEquals(0.0f, cooldowns.fraction(pearl, 0.0f))
        cooldowns[minecraft("ender_pearl")] = 20
        assertEquals(1.0f, cooldowns.fraction(pearl, 0.0f))
        repeat(5) { cooldowns.tick() }
        assertEquals(0.725f, cooldowns.fraction(pearl, 0.5f), 1.0E-6f)
        repeat(15) { cooldowns.tick() }
        assertEquals(0.0f, cooldowns.fraction(pearl, 0.0f))
        cooldowns[minecraft("ender_pearl")] = 10
        cooldowns[minecraft("ender_pearl")] = 0
        assertEquals(0.0f, cooldowns.fraction(pearl, 0.0f))
    }

    @Test
    fun `cooldown group`() {
        assertEquals(minecraft("ender_pearl"), ItemCooldowns().group(stack("ender_pearl")))
        assertEquals(minecraft("shared"), ItemCooldowns().group(stack("ender_pearl", components = mapOf(ItemStackComponents.USE_COOLDOWN to mapOf("seconds" to 1.0f, "cooldown_group" to minecraft("shared"))))))
        assertEquals(minecraft("ender_pearl"), ItemCooldowns().group(stack("ender_pearl", components = mapOf(ItemStackComponents.USE_COOLDOWN to mapOf("seconds" to 1.0f, "cooldown_group" to null)))))
    }
}
