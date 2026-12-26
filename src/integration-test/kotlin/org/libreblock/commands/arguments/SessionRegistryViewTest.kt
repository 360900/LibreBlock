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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.dimension.Dimension
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.io.FileNotFoundException
import java.io.InputStream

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

    fun `tags whose elements are only known by id are looked up`() {
        val session = createSession()
        val pattern = minecraft("banner_pattern")
        session.tags = TagManager(mapOf(pattern to TagList()), mapOf(pattern to mapOf(minecraft("pattern_item/globe") to intArrayOf(0))))
        val registries = SessionCommandContexts.create(session).registries
        assertEquals(registries.tagIds(pattern).toList(), listOf(minecraft("pattern_item/globe")))
        assertEquals(registries.tagIds(minecraft("item")).toList(), emptyList<ResourceLocation>())
    }

    fun `predicate types are looked up`() {
        val context = SessionCommandContexts.create(createSession())
        assertTrue(context.registries.hasLookupRegistry(CommandRegistryView.DATA_COMPONENT_PREDICATE_TYPE_REGISTRY))
        assertTrue(minecraft("enchantments") in context.registries.dataComponentPredicateTypes())
        val predicate = ItemPredicateArgumentType.parse(BrigadierReader("*[minecraft:enchantments~[{enchantments:\"sharpness\"}]]"), context)
        assertEquals((predicate.conditions.single().single().test as ItemPredicateTest.SubPredicate).id, minecraft("enchantments"))
    }

    fun `dimension is a placeholder while built-in registries are looked up`() {
        val session = createSession()
        session.registries.dimension.add(0, Dimension(minecraft("overworld"), session.world.dimension))
        val context = SessionCommandContexts.create(session)
        val dimension = minecraft("dimension")
        assertFalse(context.registries.hasLookupRegistry(dimension))
        assertTrue(context.registries.hasElementInParseGetters(dimension, minecraft("custom_dimension")))
        assertEquals(ResourceArgumentType(dimension).listSuggestions(context, SuggestionCollector("", 0)), SuggestionResult.AskServer)
        for ((registry, id) in listOf(
            minecraft("map_decoration_type") to minecraft("banner_red"),
            minecraft("consume_effect_type") to minecraft("apply_effects"),
        )) {
            assertTrue(context.registries.hasLookupRegistry(registry), registry.toString())
            assertTrue(context.registries.hasElementInParseGetters(registry, id), "$registry $id")
            assertFalse(context.registries.hasElementInParseGetters(registry, minecraft("not_an_id")), registry.toString())
        }
    }

    fun `sound and post effect suggestions use the client's loaded definitions`() {
        val session = createSession()
        val loadedSound = minecraft("pack.defined")
        session.world.audio = object : AbstractAudioPlayer {
            override fun knownSounds() = listOf(loadedSound)
            override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = Unit
            override fun stopAll() = Unit
            override fun stop(sound: ResourceLocation) = Unit
        }
        val files = mapOf(
            minecraft("post_effect/valid.json") to "{}",
            minecraft("post_effect/broken.json") to "not json",
        )
        session.assets += object : AssetsManager {
            override val loaded = true
            override fun get(path: ResourceLocation) = files.getValue(path).byteInputStream()
            override fun getOrNull(path: ResourceLocation) = files[path]?.byteInputStream()
            override fun load(latch: AbstractLatch?) = Unit
            override fun unload() = Unit
            override fun getAssetsManager(path: ResourceLocation) = this
            override fun listAssets(prefix: String, suffix: String) = files.keys.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) }
        }
        session.player.postEffects = listOf(minecraft("active"))
        val context = SessionCommandContexts.create(session)
        assertEquals(context.availableSounds().toSet(), setOf(loadedSound))
        assertEquals(context.postEffects().toSet(), setOf(minecraft("valid")))
    }

    private class CountingAssets : AssetsManager {
        val files = linkedMapOf<ResourceLocation, String>()
        var lists = 0
        var reads = 0
        override val loaded = true

        override fun listAssets(prefix: String, suffix: String): Set<ResourceLocation> {
            lists++
            return files.keys.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) }
        }

        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())

        override fun getOrNull(path: ResourceLocation): InputStream? {
            val data = files[path] ?: return null
            reads++
            return data.byteInputStream()
        }

        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation) = if (path in files) this else null
    }

    fun `post effect ids are cached per pack revision and refreshed after reload`() {
        val session = createSession()
        val assets = CountingAssets()
        assets.files[minecraft("post_effect/valid.json")] = "{}"
        assets.files[minecraft("post_effect/broken.json")] = "not json"
        val stack = PackStackAssetsManager(PriorityAssetsManager(), emptyList())
        session.assets += assets
        session.assets.packs = stack
        val context = SessionCommandContexts.create(session)
        assertEquals(context.postEffects().toSet(), setOf(minecraft("valid")))
        assertEquals(context.postEffects().toSet(), setOf(minecraft("valid")))
        assertEquals(SessionCommandContexts.create(session).postEffects().toSet(), setOf(minecraft("valid")))
        assertEquals(assets.lists, 1)
        assertEquals(assets.reads, 2)

        assets.files.clear()
        assets.files[minecraft("post_effect/refreshed.json")] = "{}"
        stack.reload(emptyList())
        assertEquals(context.postEffects().toSet(), setOf(minecraft("refreshed")))
        assertEquals(assets.lists, 2)
        assertEquals(assets.reads, 3)
    }

    fun `post effect suggestions are empty without assets`() {
        val session = PlaySession::class.java.allocate()
        val context = SessionCommandContexts.create(session)
        assertEquals(context.postEffects().toList(), emptyList<ResourceLocation>())
    }
}
