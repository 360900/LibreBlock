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

package org.libreblock.data.registries.effects.attributes

import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["registries"])
class EntityAttributesFallbackTest {
    private val speed = MinecraftAttributes.MOVEMENT_SPEED

    /** Helper mods are compiled against this signature. */
    fun `the fallback stays a plain second parameter`() {
        EntityAttributes::class.java.getMethod("get", AttributeType::class.java, Double::class.javaPrimitiveType)
    }

    fun `an attribute not set takes the given value, then the one of the entity type, then its own`() {
        val attributes = EntityAttributes(mapOf(speed to 0.25))
        assertEquals(attributes[speed, 3.0], 3.0)
        assertEquals(attributes[speed], 0.25)
        assertEquals(EntityAttributes()[speed], speed.fallback)
        attributes.getOrCreate(speed, 0.5)
        assertEquals(attributes[speed, 3.0], 0.5)
        assertEquals(attributes[speed], 0.5)
    }
}
