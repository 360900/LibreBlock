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

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test

/** command/arguments rules 8 and 79: the built-in data component predicate types are in the lookups. */
@Test(groups = ["command"])
class SessionRegistryViewTest {

    /** command/arguments 77: values copied with F3+I must parse and be offered by the client. */
    fun `block arguments use the declared spellings of shared enum values`() {
        val session = createSession()
        session.registries.parent = CreativeTestUtil.vanilla
        session.features = setOf(minecraft("vanilla"))
        val context = SessionCommandContexts.create(session)
        val block = BlockArgumentType(allowTags = false)
        fun parse(text: String) = block.parse(BrigadierReader(text), context).properties
        assertEquals(parse("minecraft:cobblestone_wall[up=true,east=none]"), mapOf("up" to "true", "east" to "none"))
        assertEquals(parse("minecraft:oak_stairs[half=top]")["half"], "top")
        assertEquals(context.registries.blockDefaultProperties(minecraft("oak_stairs"))!!["half"], "bottom")
        val suggestions = block.listSuggestions(context, SuggestionCollector("oak_stairs[half=", 0)) as SuggestionResult.Local
        assertEquals(suggestions.items.map { it.text }.toSet(), setOf("top", "bottom"))
        assertEquals(expectThrows(CommandSyntaxError::class.java) { parse("oak_stairs[half=upper]") }.key, "argument.block.property.invalid")
    }

    fun `predicate types are looked up`() {
        val context = SessionCommandContexts.create(createSession())
        assertTrue(context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_PREDICATE_TYPE_REGISTRY))
        assertTrue(minecraft("enchantments") in context.registries.dataComponentPredicateTypes())
        val predicate = ItemPredicateArgumentType.parse(BrigadierReader("*[minecraft:enchantments~[{enchantments:\"sharpness\"}]]"), context)
        assertEquals((predicate.conditions.single().single().test as ItemPredicateTest.SubPredicate).id, minecraft("enchantments"))
    }
}
