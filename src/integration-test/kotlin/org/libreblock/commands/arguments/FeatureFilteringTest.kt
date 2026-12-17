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

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.common.FeaturesS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test

/** other/gaps-6 test vectors, Part 2, feature filtering. */
@Test(groups = ["command"])
class FeatureFilteringTest {

    private fun session(vararg flags: String) = createSession().apply {
        features = flags.map { minecraft(it) }.toSet()
        tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(minecraft("logs") to Tag<RegistryItem>(setOf(registries.item[minecraft("oak_log")]!!))))))
    }

    fun `visible items are suggested`() {
        val context = SessionCommandContexts.create(session("vanilla"))
        val suggestions = ItemStackArgumentType.listSuggestions(context, SuggestionCollector("minecraft:st", 0)) as SuggestionResult.Local
        assertTrue(suggestions.items.any { it.text == "minecraft:stone" })
    }

    fun `hidden items are unknown but tags still parse`() {
        val session = session()
        val context = SessionCommandContexts.create(session)
        assertEquals(expectThrows(CommandSyntaxError::class.java) { ItemStackArgumentType.parse(BrigadierReader("minecraft:stone"), context) }.key, "argument.item.id.invalid")
        assertEquals(ItemPredicateArgumentType.parse(BrigadierReader("#minecraft:logs"), context).target, ItemPredicateTarget.Tag(minecraft("logs")))
        assertTrue(minecraft("logs") in context.registries.tagIds(CommandRegistryView.ITEM_REGISTRY))
        assertTrue(context.registries.elementIds(CommandRegistryView.ITEM_REGISTRY).isEmpty())
        assertTrue(minecraft("zombie") in context.registries.fullElementIds(CommandRegistryView.ENTITY_TYPE_REGISTRY))
        assertTrue(context.registries.entityTypeExists(minecraft("zombie")))
        assertTrue(context.registries.summonableEntityTypes().isEmpty())
        assertEquals((ParticleArgumentType.parse(BrigadierReader("minecraft:item{item:\"minecraft:stone\"}"), context).options["item"] as ParticleOptions.ItemValue).id, minecraft("stone"))
    }

    fun `max minecart speed needs minecart improvements`() {
        val rule = minecraft("max_minecart_speed")
        val registry = minecraft("game_rule")
        assertFalse(FeatureFlags.visible(registry, rule, setOf(FeatureFlags.VANILLA)))
        assertTrue(FeatureFlags.visible(registry, rule, setOf(FeatureFlags.VANILLA, minecraft("minecart_improvements"))))
        assertTrue(FeatureFlags.visible(registry, minecraft("keep_inventory"), emptySet()))
        assertFalse(FeatureFlags.visible(minecraft("potion"), minecraft("swiftness"), emptySet()))
        assertTrue(FeatureFlags.visible(minecraft("enchantment"), minecraft("sharpness"), emptySet()))

        val vanilla = SessionCommandContexts.create(session("vanilla")).registries
        assertFalse(rule in vanilla.elementIds(registry))
        assertTrue(minecraft("keep_inventory") in vanilla.elementIds(registry))
        assertFalse(vanilla.hasElementInParseGetters(registry, rule))
        assertFalse(vanilla.hasElementInParseGetters(registry, minecraft("no_such_rule")))
        assertTrue(SessionCommandContexts.create(session("vanilla", "minecart_improvements")).registries.hasElementInParseGetters(registry, rule))
    }

    fun `unknown flags are skipped`() {
        val session = createSession()
        val body = byteArrayOf(2, 17) + "minecraft:vanilla".toByteArray() + byteArrayOf(13) + "minecraft:foo".toByteArray()
        FeaturesS2CP(PlayInByteBuffer(ArbitraryByteArray(0, body.size, body), session)).handle(session)
        assertEquals(session.features, setOf(minecraft("vanilla")))
    }
}
