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

package org.libreblock.commands.arguments

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** command/arguments rules 8 and 79: the built-in data component predicate types are in the lookups. */
@Test(groups = ["command"])
class SessionRegistryViewTest {

    fun `predicate types are looked up`() {
        val context = SessionCommandContexts.create(createSession())
        assertTrue(context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_PREDICATE_TYPE_REGISTRY))
        assertTrue(minecraft("enchantments") in context.registries.dataComponentPredicateTypes())
        val predicate = ItemPredicateArgumentType.parse(BrigadierReader("*[minecraft:enchantments~[{enchantments:\"sharpness\"}]]"), context)
        assertEquals((predicate.conditions.single().single().test as ItemPredicateTest.SubPredicate).id, minecraft("enchantments"))
    }
}
