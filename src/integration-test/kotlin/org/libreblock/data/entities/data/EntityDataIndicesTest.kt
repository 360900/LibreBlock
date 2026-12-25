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

package org.libreblock.data.entities.data

import org.libreblock.data.registries.registries.Registries
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

@Test(groups = ["entities"])
class EntityDataIndicesTest {

    fun `a changed index is seen at once, also through the parent`() {
        val field = EntityDataField("TEST_FIELD")
        val parent = Registries(version = IT.VERSION)
        val child = Registries(version = IT.VERSION).apply { this.parent = parent }
        assertNull(child.getEntityDataIndex(field))
        parent.entityDataIndexMap[field] = 17
        assertEquals(child.getEntityDataIndex(field), 17)
        parent.entityDataIndexMap[field] = 18
        assertEquals(child.getEntityDataIndex(field), 18)
        child.entityDataIndexMap[field] = 3
        assertEquals(child.getEntityDataIndex(field), 3)
        assertEquals(parent.getEntityDataIndex(field), 18)
        assertEquals(parent.entityDataIndexMap.entries.single().value, 18)
    }

    fun `a field made after the last write has no index`() {
        val registries = Registries(version = IT.VERSION)
        registries.entityDataIndexMap[EntityDataField("FIRST")] = 1
        assertNull(registries.getEntityDataIndex(EntityDataField("LATER")))
    }
}
