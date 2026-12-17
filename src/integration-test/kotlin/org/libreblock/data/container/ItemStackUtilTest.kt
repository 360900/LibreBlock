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

package org.libreblock.data.container

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.AssertJUnit.assertEquals
import org.testng.AssertJUnit.assertNotNull
import org.testng.AssertJUnit.assertNull
import org.testng.annotations.Test

@Test(groups = ["item_stack"], dependsOnGroups = ["item"])
class ItemStackUtilTest {

    fun `no count null`() {
        val item = ItemStackUtil.of(TestItem1, 0)
        assertNull(item)
    }

    fun `create item with nbt`() {
        val item = ItemStackUtil.of(TestItem1, 1, createSession(), mutableMapOf("something" to "test"), null)
        assertNotNull(item)

        assertNull(item!!.durability)
    }

    /** A translatable custom name follows the active language after it changes */
    fun `custom name follows language changes`() {
        val session = createSession()
        session.language = LanguageFile("first", Namespaces.MINECRAFT, mutableMapOf("item.name" to "First"))
        val item = ItemStackUtil.of(TestItem1, 1, session, ItemComponents(mapOf(minecraft("custom_name") to mapOf("translate" to "item.name"))))!!
        assertEquals("First", item.display.displayName!!.message)
        session.language = LanguageFile("second", Namespaces.MINECRAFT, mutableMapOf("item.name" to "Second"))
        assertEquals("Second", item.display.displayName!!.message)
    }

    // TODO: dye color


    // TODO: HideFlags


    // TODO: hide, nbt, serialize
}
