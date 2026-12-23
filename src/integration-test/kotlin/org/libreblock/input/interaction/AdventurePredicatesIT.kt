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

package org.libreblock.input.interaction

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BrushableBlockEntity
import org.libreblock.data.entities.block.MobSpawnerBlockEntity
import org.libreblock.data.entities.block.SpawnDataModel
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.trial.TrialSpawnerBlockEntity
import org.libreblock.data.entities.block.vault.VaultBlockEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.predicates.BlockEntitySave
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineRenderer
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.codec.NetworkCodec
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testEntryGamemode
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test

/** block/adventure-predicates: evaluation, reuse, NBT and placement override vectors. */
@Test(groups = ["interaction"])
class AdventurePredicatesIT {
    private val target = BlockPosition(0, 65, 2)

    private fun modern(): LocalPlayerEntity = InteractionSpecUtil.create().apply {
        session.registries.parent = CreativeTestUtil.vanilla
        session.features = CreativeTestUtil.VANILLA
    }

    private fun state(session: org.libreblock.protocol.network.session.play.PlaySession, name: String, vararg props: Pair<String, String>): BlockState {
        val block = session.registries.block[minecraft(name)] ?: error("Missing block $name")
        var state = block.states.default
        val manager = block.states as? PropertyStateManager ?: return state
        for ((name, value) in props) {
            val property = state.properties.keys.firstOrNull { it.name == name } ?: error("Missing property $name on $name")
            val resolved = manager.value(property, value) ?: error("Bad value $value for $name")
            state = state.withProperties(property to resolved)
        }
        return state
    }

    private fun decode(session: org.libreblock.protocol.network.session.play.PlaySession, id: String, value: Any?): Any? {
        val codec = ItemComponentCodecs[id] as NetworkCodec<Any?>
        val out = PlayOutByteBuffer(session)
        codec.write(out, value)
        return codec.read(PlayInByteBuffer(out.toArray(), session))
    }

    private fun prop(name: String, exact: String? = null, min: String? = null, max: String? = null) =
        linkedMapOf<String, Any?>("name" to name, "exact" to (exact != null), "value" to exact, "min" to min, "max" to max)

    private fun predicate(
        blocks: Any? = null,
        state: List<Map<String, Any?>>? = null,
        nbt: Any? = null,
        components: List<Map<String, Any?>> = emptyList(),
        predicates: List<Map<String, Any?>> = emptyList(),
    ) = linkedMapOf<String, Any?>("blocks" to blocks, "state" to state, "nbt" to nbt, "components" to components, "predicates" to predicates)

    private fun stack(
        session: org.libreblock.protocol.network.session.play.PlaySession,
        name: String = "stone",
        canBreak: Any? = null,
        canPlace: Any? = null,
        count: Int = 1,
        extra: Map<ResourceLocation, Any?> = emptyMap(),
    ): ItemStack {
        val added = LinkedHashMap<ResourceLocation, Any?>()
        if (canBreak != null) added[minecraft("can_break")] = canBreak
        if (canPlace != null) added[minecraft("can_place_on")] = canPlace
        added.putAll(extra)
        return ItemStack(InteractionSpecUtil.item(session, name), count, components = ItemComponents(added))
    }

    private fun predicates(session: org.libreblock.protocol.network.session.play.PlaySession, vararg alternatives: Map<String, Any?>): Any? =
        decode(session, "minecraft:can_break", alternatives.toList())

    private fun placeOn(session: org.libreblock.protocol.network.session.play.PlaySession, vararg alternatives: Map<String, Any?>): Any? =
        decode(session, "minecraft:can_place_on", alternatives.toList())

    private fun testBreak(session: org.libreblock.protocol.network.session.play.PlaySession, position: BlockPosition, stack: ItemStack): Boolean =
        AdventurePredicates.test(session, stack, InteractionComponents.CAN_BREAK, position)

    private fun eval(
        session: org.libreblock.protocol.network.session.play.PlaySession,
        position: BlockPosition,
        state: BlockState,
        alternative: Map<String, Any?>,
    ): Boolean {
        session.world[position] = state
        return testBreak(session, position, stack(session, canBreak = predicates(session, alternative)))
    }

    private fun id(session: org.libreblock.protocol.network.session.play.PlaySession, name: String) = session.registries.block.getId(session.registries.block[minecraft(name)]!!)

    private fun props(vararg entries: Pair<String, String>) = entries.toList()

    fun `missing and empty alternatives`() {
        val player = modern()
        val session = player.session
        val stone = state(session, "stone")
        session.world[target] = stone
        assertFalse(testBreak(session, target, stack(session)))
        assertFalse(testBreak(session, target, stack(session, canBreak = decode(session, "minecraft:can_break", emptyList<Any>()))))
        assertTrue(testBreak(session, target, stack(session, canBreak = predicates(session, predicate()))))
        assertFalse(testBreak(session, target, stack(session, canBreak = predicates(session, predicate(blocks = Codecs.IdSet(null, intArrayOf()))))))
        assertTrue(testBreak(session, target, stack(session, canBreak = predicates(session, predicate(state = emptyList())))))
    }

    fun `explicit blocks and tags`() {
        val player = modern()
        val session = player.session
        val stone = state(session, "stone")
        val oak = state(session, "oak_fence")
        val spruce = state(session, "spruce_fence")
        val listPredicate = predicate(blocks = Codecs.IdSet(null, intArrayOf(id(session, "stone"), id(session, "dirt"))))
        // direct membership tests
        assertEquals(listOf(stone, oak, spruce).map { eval(session, target, it, listPredicate) }, listOf(true, false, false))
        // tag only bound to oak fence
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(minecraft("fences") to Tag(setOf(session.registries.block[minecraft("oak_fence")]!!))))).unsafeCast())
        val tagPredicate = predicate(blocks = Codecs.IdSet("minecraft:fences", null))
        session.world[target] = oak
        val tagStack = stack(session, canBreak = predicates(session, tagPredicate))
        assertTrue(testBreak(session, target, tagStack))
        session.world[target] = spruce
        assertFalse(testBreak(session, target, tagStack))
    }

    fun `tag and state combined`() {
        val player = modern()
        val session = player.session
        val snow = session.registries.block[minecraft("snow")]!!
        fun setTags(bound: Boolean) {
            val tags = if (bound) mapOf(minecraft("mineable/pickaxe") to Tag(setOf(snow))) else emptyMap()
            session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(tags)).unsafeCast())
        }
        setTags(true)
        val tagged = stack(session, canBreak = predicates(session, predicate(blocks = Codecs.IdSet("minecraft:mineable/pickaxe", null), state = listOf(prop("layers", min = "2", max = "4")))))
        session.world[target] = state(session, "snow", "layers" to "3")
        assertTrue(testBreak(session, target, tagged))
        assertTrue(AdventurePredicates.outline(session, tagged, target))
        session.world[target] = state(session, "snow", "layers" to "5")
        assertFalse(testBreak(session, target, tagged))
        assertFalse(AdventurePredicates.outline(session, tagged, target))
        setTags(false)
        session.world[target] = state(session, "snow", "layers" to "3")
        assertFalse(testBreak(session, target, tagged))
    }

    fun `history and identity marks survive garbage collection`() {
        val player = modern()
        val session = player.session
        val dry = state(session, "oak_fence", "waterlogged" to "false")
        val wet = state(session, "oak_fence", "waterlogged" to "true")
        fun setTags(bound: Boolean) {
            val tags = if (bound) mapOf(minecraft("fences") to Tag(setOf(session.registries.block[minecraft("oak_fence")]!!))) else emptyMap()
            session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(tags)).unsafeCast())
        }
        setTags(true)
        session.world[target] = dry
        val stack = stack(session, canBreak = predicates(session, predicate(blocks = Codecs.IdSet("minecraft:fences", null))))
        assertTrue(testBreak(session, target, stack))
        setTags(false)
        val presence = linkedMapOf<String, Any?>(
            "direct" to false,
            "type" to BuiltinRegistries["data_component_type"].id(minecraft("custom_name")),
            "value" to emptyMap<String, Any>(),
        )
        val marked = stack(session, canBreak = predicates(session, predicate(predicates = listOf(presence))))
        val copy = ItemStack(marked.item, marked.count, components = marked.components)
        val fresh = stack(session, canBreak = predicates(session, predicate(predicates = listOf(presence))))
        repeat(4) {
            System.gc()
            val garbage = Array(1024) { ByteArray(1024) }
            if (garbage.isEmpty()) error("unreachable")
        }
        assertTrue(testBreak(session, target, stack))
        session.world[target] = wet
        assertFalse(testBreak(session, target, stack))
        assertTrue(AdventurePredicates.sameComponents(marked.components, copy.components))
        assertFalse(AdventurePredicates.sameComponents(marked.components, fresh.components))
    }

    fun `tag reuse keeps history when membership is removed`() {
        val player = modern()
        val session = player.session
        val dry = state(session, "oak_fence", "waterlogged" to "false")
        val wet = state(session, "oak_fence", "waterlogged" to "true")
        fun setTags(bound: Boolean) {
            val tags = if (bound) mapOf(minecraft("fences") to Tag(setOf(session.registries.block[minecraft("oak_fence")]!!))) else emptyMap()
            session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(tags)).unsafeCast())
        }
        setTags(true)
        session.world[target] = dry
        val stack = stack(session, canBreak = predicates(session, predicate(blocks = Codecs.IdSet("minecraft:fences", null))))
        assertTrue(testBreak(session, target, stack))
        setTags(false)
        assertTrue(testBreak(session, target, stack))
        session.world[target] = wet
        assertFalse(testBreak(session, target, stack))
        session.world[target] = dry
        assertFalse(testBreak(session, target, stack))
    }

    fun `property parsing exact`() {
        val player = modern()
        val session = player.session
        val wire = state(session, "redstone_wire", "power" to "10")
        val expected = mapOf(
            "010" to true, "+10" to true, "１０" to true, "10 " to false, "1e1" to false, "4294967306" to false, "Power" to false,
        )
        for ((text, result) in expected) assertEquals(eval(session, target, wire, predicate(state = listOf(prop("power", exact = text)))), result, text)
        val zero = state(session, "redstone_wire", "power" to "0")
        for ((text, result) in mapOf("-0" to true, "-1" to false, "" to false, "+" to false)) {
            assertEquals(eval(session, target, zero, predicate(state = listOf(prop("power", exact = text)))), result, text)
        }
    }

    fun `property range parsing`() {
        val player = modern()
        val session = player.session
        val wire = state(session, "redstone_wire", "power" to "10")
        val cases = listOf(
            Triple("[9,]", prop("power", min = "9"), true),
            Triple("[,9]", prop("power", max = "9"), false),
            Triple("[2,10]", prop("power", min = "2", max = "10"), true),
            Triple("[10,10]", prop("power", min = "10", max = "10"), true),
            Triple("[11,9]", prop("power", min = "11", max = "9"), false),
            Triple("[0,16]", prop("power", min = "0", max = "16"), false),
            Triple("[bad,]", prop("power", min = "bad"), false),
            Triple("[,]", prop("power"), true),
        )
        for ((name, property, result) in cases) assertEquals(eval(session, target, wire, predicate(state = listOf(property))), result, name)
    }

    fun `repeated and changed properties`() {
        val player = modern()
        val session = player.session
        val wire = state(session, "redstone_wire", "power" to "10")
        val alternative = predicate(state = listOf(prop("power", min = "9"), prop("power", max = "10")))
        val stack = stack(session, canBreak = predicates(session, alternative))
        session.world[target] = wire
        // Change second to 9
        val changed = predicate(state = listOf(prop("power", min = "9"), prop("power", exact = "9")))
        assertTrue(eval(session, target, wire, predicate(state = listOf(prop("power", min = "9"), prop("power", max = "10")))))
        assertFalse(eval(session, target, wire, changed))
        assertTrue(eval(session, target, wire, predicate(state = listOf(prop("power", exact = "10")))))

        val wire2 = state(session, "redstone_wire", "north" to "side", "power" to "10")
        assertTrue(eval(session, target, wire2, predicate(state = listOf(prop("north", exact = "side"), prop("power", min = "9", max = "10")))))
        assertFalse(eval(session, target, wire2, predicate(state = listOf(prop("north", exact = "up"), prop("power", min = "9", max = "10")))))
        assertFalse(eval(session, target, wire2, predicate(state = listOf(prop("north", exact = "side"), prop("power", min = "9", max = "9")))))
    }

    fun `range domains and missing properties`() {
        val player = modern()
        val session = player.session
        assertEquals(eval(session, target, state(session, "snow", "layers" to "8"), predicate(state = listOf(prop("layers", max = "8")))), true)
        assertEquals(eval(session, target, state(session, "snow", "layers" to "8"), predicate(state = listOf(prop("layers", max = "9")))), false)
        val repeater = state(session, "repeater", "delay" to "2")
        assertEquals(eval(session, target, repeater, predicate(state = listOf(prop("delay", min = "0", max = "3")))), false)
        assertEquals(eval(session, target, repeater, predicate(state = listOf(prop("delay", min = "1", max = "3"), prop("age")))), false)
    }

    fun `boolean order and exact spellings`() {
        val player = modern()
        val session = player.session
        val dry = state(session, "oak_slab", "waterlogged" to "false")
        val wet = state(session, "oak_slab", "waterlogged" to "true")
        assertEquals(eval(session, target, dry, predicate(state = listOf(prop("waterlogged", max = "false")))), true)
        assertEquals(eval(session, target, wet, predicate(state = listOf(prop("waterlogged", max = "false")))), false)
        assertEquals(eval(session, target, dry, predicate(state = listOf(prop("waterlogged", min = "true")))), false)
        assertEquals(eval(session, target, wet, predicate(state = listOf(prop("waterlogged", min = "true")))), true)
        assertEquals(eval(session, target, dry, predicate(state = listOf(prop("waterlogged", min = "false", max = "true")))), true)
        assertEquals(eval(session, target, wet, predicate(state = listOf(prop("waterlogged", min = "false", max = "true")))), true)
        for (text in listOf("True", "1")) {
            assertEquals(eval(session, target, dry, predicate(state = listOf(prop("waterlogged", exact = text)))), false)
            assertEquals(eval(session, target, wet, predicate(state = listOf(prop("waterlogged", exact = text)))), false)
        }
    }

    fun `direction order`() {
        val player = modern()
        val session = player.session
        val south = state(session, "dispenser", "facing" to "south")
        val furnace = state(session, "furnace", "facing" to "south")
        val hopper = state(session, "hopper", "facing" to "south")
        assertEquals(eval(session, target, south, predicate(state = listOf(prop("facing", min = "up", max = "west")))), true)
        assertEquals(eval(session, target, south, predicate(state = listOf(prop("facing", min = "north", max = "west")))), true)
        assertEquals(eval(session, target, furnace, predicate(state = listOf(prop("facing", min = "up", max = "west")))), false)
        assertEquals(eval(session, target, furnace, predicate(state = listOf(prop("facing", min = "north", max = "west")))), true)
        assertEquals(eval(session, target, hopper, predicate(state = listOf(prop("facing", min = "up", max = "west")))), false)
        assertEquals(eval(session, target, hopper, predicate(state = listOf(prop("facing", min = "north", max = "west")))), true)
        val drip = state(session, "pointed_dripstone", "vertical_direction" to "up")
        assertEquals(eval(session, target, drip, predicate(state = listOf(prop("vertical_direction", min = "down", max = "up")))), true)
        assertEquals(eval(session, target, drip, predicate(state = listOf(prop("vertical_direction", min = "up", max = "down")))), false)
    }

    fun `other enum orders`() {
        val player = modern()
        val session = player.session
        val fence = state(session, "oak_fence", "north" to "true")
        val wall = state(session, "cobblestone_wall", "north" to "low")
        val wire = state(session, "redstone_wire", "north" to "side")
        assertEquals(listOf(fence, wall, wire).map { eval(session, target, it, predicate(state = listOf(prop("north", exact = "true")))) }, listOf(true, false, false))
        assertEquals(listOf(fence, wall, wire).map { eval(session, target, it, predicate(state = listOf(prop("north", min = "none", max = "tall")))) }, listOf(false, true, false))
        assertEquals(listOf(fence, wall, wire).map { eval(session, target, it, predicate(state = listOf(prop("north", min = "up", max = "none")))) }, listOf(false, false, true))

        val slab = state(session, "stone_slab", "type" to "bottom")
        val chest = state(session, "chest", "type" to "single")
        val door = state(session, "oak_door", "half" to "lower")
        val trapdoor = state(session, "oak_trapdoor", "half" to "bottom")
        assertEquals(listOf(slab, chest, door, trapdoor).map { eval(session, target, it, predicate(state = listOf(prop("type", min = "top", max = "bottom")))) }, listOf(true, false, false, false))
        assertEquals(listOf(slab, chest, door, trapdoor).map { eval(session, target, it, predicate(state = listOf(prop("half", exact = "lower")))) }, listOf(false, false, true, false))
        assertEquals(listOf(slab, chest, door, trapdoor).map { eval(session, target, it, predicate(state = listOf(prop("half", exact = "bottom")))) }, listOf(false, false, false, true))

        val poweredRail = state(session, "powered_rail", "shape" to "north_south")
        assertEquals(eval(session, target, poweredRail, predicate(state = listOf(prop("shape", max = "south_east")))), false)
    }

    fun `ignored exact and partial constraints and lookup timing`() {
        val player = modern()
        val session = player.session
        session.world[target] = state(session, "stone")
        val exact = mapOf("type" to BuiltinRegistries["data_component_type"].id(minecraft("damage")), "value" to 7)
        val predicateType = BuiltinRegistries["data_component_type"].id(minecraft("damage"))
        val partial = linkedMapOf<String, Any?>("direct" to true, "type" to BuiltinRegistries["data_component_predicate_type"].id(minecraft("damage")), "value" to mapOf("damage" to mapOf("min" to 8)))
        val presence = linkedMapOf<String, Any?>("direct" to false, "type" to predicateType, "value" to emptyMap<String, Any>())
        assertTrue(eval(session, target, state(session, "stone"), predicate(components = listOf(exact), predicates = listOf(partial, presence))))
        assertFalse(eval(session, target, state(session, "stone"), predicate(nbt = emptyMap<String, Any>(), components = listOf(exact), predicates = listOf(partial, presence))))
    }

    fun `chest lookup readiness`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        val wrong = state(session, "chest", "facing" to "north")
        val right = state(session, "chest", "facing" to "south")
        session.world[position] = wrong
        // remove the automatic entity to start with none
        val section = session.world.chunks[position.chunkPosition]!![position.sectionHeight]!!
        section.entities[position.inSectionPosition] = null
        assertNull(session.world.getBlockEntityOrNull(position))
        val predicate = predicate(state = listOf(prop("facing", exact = "south")), nbt = emptyMap<String, Any>())
        assertFalse(testBreak(session, position, stack(session, canBreak = predicates(session, predicate))))
        assertNull(session.world.getBlockEntityOrNull(position))
        session.world[position] = right
        section.entities[position.inSectionPosition] = null
        assertTrue(testBreak(session, position, stack(session, canBreak = predicates(session, predicate))))
        assertNotNull(session.world.getBlockEntityOrNull(position))
    }

    fun `client save copper chest`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "copper_chest")
        val expected = mapOf(
            "id" to "minecraft:chest",
            "x" to 2,
            "Items" to emptyList<Any>(),
            "components" to emptyMap<String, Any>(),
        )
        assertTrue(testBreak(session, position, stack(session, canBreak = predicates(session, predicate(nbt = expected)))))
        val wrong = expected + ("x" to 2.toByte())
        assertFalse(testBreak(session, position, stack(session, canBreak = predicates(session, predicate(nbt = wrong)))))
    }

    fun `shulker and moving piston omit absent entities and items`() {
        val player = modern()
        val session = player.session
        val shulkerPos = BlockPosition(2, 64, 3)
        session.world[shulkerPos] = state(session, "shulker_box")
        sectionClear(session, shulkerPos)
        val items = mapOf("Items" to emptyList<Any>())
        assertFalse(testBreak(session, shulkerPos, stack(session, canBreak = predicates(session, predicate(nbt = items)))))
        val pistonPos = BlockPosition(3, 64, 3)
        session.world[pistonPos] = state(session, "moving_piston")
        sectionClear(session, pistonPos)
        assertFalse(testBreak(session, pistonPos, stack(session, canBreak = predicates(session, predicate(nbt = emptyMap<String, Any>())))))
        assertNull(session.world.getBlockEntityOrNull(pistonPos))
    }

    private fun sectionClear(session: org.libreblock.protocol.network.session.play.PlaySession, position: BlockPosition) {
        session.world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = null
    }

    fun `stored custom data in components`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "chest")
        val entity = session.world.getBlockEntity(position)!!
        entity.load(mapOf("components" to mapOf("minecraft:custom_data" to listOf(1, 2))))
        fun check(expected: Any?) = testBreak(session, position, stack(session, canBreak = predicates(session, predicate(nbt = mapOf("components" to mapOf("minecraft:custom_data" to expected))))))
        assertTrue(check(listOf(2, 1)))
        assertTrue(check(listOf(1, 1)))
        assertFalse(check(listOf(1, 1, 1)))
        assertFalse(check(emptyList<Int>()))
        assertFalse(check(intArrayOf(1, 2)))
    }

    private fun signAt(session: org.libreblock.protocol.network.session.play.PlaySession, position: BlockPosition): SignBlockEntity {
        session.world[position] = state(session, "oak_sign")
        return session.world.getBlockEntity(position) as SignBlockEntity
    }

    fun `sign reuse observes remembered entity`() {
        val player = modern()
        val session = player.session
        val a = BlockPosition(2, 64, 3)
        val b = BlockPosition(3, 64, 3)
        val signA = signAt(session, a)
        signAt(session, b)
        val stack = stack(session, canBreak = predicates(session, predicate(nbt = mapOf("x" to 2))))
        assertTrue(testBreak(session, a, stack))
        assertTrue(testBreak(session, b, stack))
        signA.waxed = true
        assertFalse(testBreak(session, b, stack))
    }

    fun `sign waxed byte and history`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        val sign = signAt(session, position)
        val alternatives = listOf(predicate(nbt = mapOf("is_waxed" to 1.toByte())))
        val stack = stack(session, canBreak = predicates(session, *alternatives.toTypedArray()))
        assertFalse(testBreak(session, position, stack))
        sign.waxed = true
        assertFalse(testBreak(session, position, ItemStack(stack.item, stack.count, components = stack.components)))
        val independent = stack(session, canBreak = predicates(session, predicate(nbt = mapOf("is_waxed" to 1.toByte()))))
        assertTrue(testBreak(session, position, independent))
    }

    fun `sign initially waxed removal and alternates`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        val sign = signAt(session, position)
        sign.waxed = true
        val stack = stack(session, canBreak = predicates(session, predicate(nbt = mapOf("is_waxed" to 1.toByte()))))
        assertTrue(testBreak(session, position, stack))
        sign.waxed = false
        assertTrue(testBreak(session, position, stack))
        session.world[position] = state(session, "stone")
        assertFalse(testBreak(session, position, stack))
        session.world[position] = state(session, "oak_sign")
        sectionClear(session, position)
        assertFalse(testBreak(session, position, stack))

        // alternatives: waxed sign NBT then unrestricted
        val positionA = BlockPosition(2, 65, 3)
        val positionB = BlockPosition(3, 65, 3)
        val unwaxed = signAt(session, positionA)
        unwaxed.waxed = false
        session.world[positionB] = state(session, "oak_sign")
        sectionClear(session, positionB)
        val alt = stack(session, canBreak = predicates(session, predicate(nbt = mapOf("is_waxed" to 1.toByte())), predicate()))
        assertTrue(testBreak(session, positionA, alt))
        assertTrue(testBreak(session, positionB, alt))
        assertNull(session.world.getBlockEntityOrNull(positionB))
    }

    fun `stale history can mask later state`() {
        val player = modern()
        val session = player.session
        val pos = BlockPosition(2, 64, 3)
        val sign = signAt(session, pos)
        val stack = stack(session, canBreak = predicates(session, predicate(nbt = mapOf("is_waxed" to 1.toByte()))))
        sign.waxed = true
        assertTrue(testBreak(session, pos, stack))
        // negative result history is insensitive: use fresh component after removing wax
        sign.waxed = false
        val unreachedPresence = linkedMapOf<String, Any?>("direct" to false, "type" to BuiltinRegistries["data_component_type"].id(minecraft("custom_name")), "value" to emptyMap<String, Any>())
        val markerStack = stack(session, canBreak = predicates(session, predicate(nbt = mapOf("is_waxed" to 1.toByte()), components = emptyList(), predicates = listOf(unreachedPresence))))
        // different component identity so it evaluates again and sees unwaxed
        assertFalse(testBreak(session, pos, markerStack))
    }

    fun `mob spawner normalized spawn data and fallback potential`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "spawner")
        val entity = session.world.getBlockEntity(position) as MobSpawnerBlockEntity
        entity.load(mapOf("SpawnData" to mapOf(
            "entity" to mapOf("id" to "pig"),
            "custom_spawn_rules" to mapOf("block_light_limit" to listOf(2, 2), "sky_light_limit" to listOf(0, 15)),
        )))
        val saved = entity.toNbt()
        val spawnData = saved["SpawnData"] as Map<*, *>
        assertEquals((spawnData["entity"] as Map<*, *>)["id"], "minecraft:pig")
        assertEquals(spawnData["custom_spawn_rules"], mapOf("block_light_limit" to 2))
        val potentials = saved["SpawnPotentials"] as List<*>
        assertEquals(potentials.size, 1)
        assertEquals((potentials[0] as Map<*, *>)["weight"], 1)
        assertEquals((potentials[0] as Map<*, *>)["data"], spawnData)
        assertTrue(testBreak(session, position, stack(session, canBreak = predicates(session, predicate(nbt = mapOf("SpawnData" to mapOf("entity" to mapOf("id" to "minecraft:pig"), "custom_spawn_rules" to mapOf("block_light_limit" to 2))))))))
        assertFalse(testBreak(session, position, stack(session, canBreak = predicates(session, predicate(nbt = mapOf("SpawnData" to mapOf("custom_spawn_rules" to mapOf("block_light_limit" to listOf(2, 2)))))))))
        assertFalse(testBreak(session, position, stack(session, canBreak = predicates(session, predicate(nbt = mapOf("SpawnData" to mapOf("custom_spawn_rules" to mapOf("sky_light_limit" to listOf(0, 15)))))))))
    }

    fun `trial spawn data normalization`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "trial_spawner")
        val entity = session.world.getBlockEntity(position) as TrialSpawnerBlockEntity
        entity.load(mapOf("spawn_data" to mapOf(
            "entity" to mapOf("id" to "Pig", "Age" to 7),
            "custom_spawn_rules" to mapOf("sky_light_limit" to mapOf("min_inclusive" to 2, "max_inclusive" to 9)),
        )))
        val spawn = entity.toNbt()["spawn_data"] as Map<*, *>
        assertEquals(spawn["entity"], mapOf("Age" to 7))
        assertEquals((spawn["custom_spawn_rules"] as Map<*, *>)["sky_light_limit"], listOf(2, 9))
        assertTrue(testBreak(session, position, stack(session, canBreak = predicates(session, predicate(nbt = mapOf("spawn_data" to mapOf("entity" to mapOf("Age" to 7), "custom_spawn_rules" to mapOf("sky_light_limit" to listOf(2, 9)))))))))
        assertFalse(testBreak(session, position, stack(session, canBreak = predicates(session, predicate(nbt = mapOf("spawn_data" to mapOf("custom_spawn_rules" to mapOf("sky_light_limit" to intArrayOf(2, 9)))))))))
    }

    fun `spawn light limits decoding`() {
        val player = modern()
        val session = player.session
        fun load(limit: Any?): Map<*, *> {
            val position = BlockPosition(2, 64, 3)
            session.world[position] = state(session, "spawner")
            val entity = session.world.getBlockEntity(position) as MobSpawnerBlockEntity
            entity.load(mapOf("SpawnData" to mapOf("entity" to emptyMap<String, Any>(), "custom_spawn_rules" to mapOf("block_light_limit" to limit))))
            return entity.toNbt()["SpawnData"] as Map<*, *>
        }
        val fifteen = load(15)
        assertEquals((fifteen["custom_spawn_rules"] as Map<*, *>)["block_light_limit"], 15)
        val reversed = load(listOf(9, 2))
        assertEquals(reversed["custom_spawn_rules"], emptyMap<String, Any>())
        val outOfBounds = load(listOf(0, 16))
        assertNull(outOfBounds["custom_spawn_rules"])

        assertEquals(load(byteArrayOf(2, 2))["custom_spawn_rules"], mapOf("block_light_limit" to 2))
        assertEquals(load(longArrayOf(2, 9))["custom_spawn_rules"], mapOf("block_light_limit" to listOf(2, 9)))
        assertEquals(load(byteArrayOf(2))["custom_spawn_rules"], emptyMap<String, Any>())
        assertNull(load(longArrayOf(0, 16))["custom_spawn_rules"])
    }

    fun `trial spawner entity reuse with custom rules`() {
        val player = modern()
        val session = player.session
        val a = BlockPosition(2, 64, 3)
        val b = BlockPosition(3, 64, 3)
        session.world[a] = state(session, "trial_spawner")
        session.world[b] = state(session, "trial_spawner")
        val entityA = session.world.getBlockEntity(a) as TrialSpawnerBlockEntity
        val entityB = session.world.getBlockEntity(b) as TrialSpawnerBlockEntity
        entityA.load(mapOf("spawn_data" to mapOf("entity" to emptyMap<String, Any>(), "custom_spawn_rules" to mapOf("block_light_limit" to intArrayOf(0, 15)))))
        entityB.load(mapOf("spawn_data" to mapOf("entity" to emptyMap<String, Any>(), "custom_spawn_rules" to emptyMap<String, Any>())))
        val expected = mapOf("x" to 2, "spawn_data" to mapOf("custom_spawn_rules" to emptyMap<String, Any>()))
        val stack = stack(session, canBreak = predicates(session, predicate(nbt = expected)))
        assertTrue(testBreak(session, a, stack))
        assertTrue(testBreak(session, b, stack))
        entityB.load(mapOf("spawn_data" to mapOf("entity" to emptyMap<String, Any>())))
        assertFalse(testBreak(session, b, stack))
    }

    fun `spawn equipment save`() {
        val player = modern()
        val session = player.session
        fun check(equipment: Map<String, Any?>): Map<*, *> {
            val position = BlockPosition(2, 64, 3)
            session.world[position] = state(session, "spawner")
            val entity = session.world.getBlockEntity(position) as MobSpawnerBlockEntity
            entity.load(mapOf("SpawnData" to mapOf("entity" to emptyMap<String, Any>(), "equipment" to equipment)))
            return ((entity.toNbt()["SpawnData"] as Map<*, *>)["equipment"]) as Map<*, *>
        }
        val slots = SpawnDataModel.SLOTS
        val empty = check(mapOf("loot_table" to "gear", "slot_drop_chances" to emptyMap<String, Any>()))
        assertNull(empty["slot_drop_chances"])
        assertEquals(empty["loot_table"], "minecraft:gear")
        val all = check(mapOf("loot_table" to "gear", "slot_drop_chances" to slots.associateWith { 0.25f }))
        assertEquals(all["slot_drop_chances"], 0.25f)
        val scalar = check(mapOf("loot_table" to "gear", "slot_drop_chances" to 0.25f))
        assertEquals(scalar["slot_drop_chances"], 0.25f)
        val seven = check(mapOf("loot_table" to "gear", "slot_drop_chances" to slots.filter { it != "saddle" }.associateWith { 0.25f }))
        assertEquals(seven["slot_drop_chances"], slots.filter { it != "saddle" }.associateWith { 0.25f })
        val saddle = check(mapOf("loot_table" to "gear", "slot_drop_chances" to (slots.filter { it != "saddle" }.associateWith { 0.25f } + ("saddle" to 2.0f))))
        assertEquals((saddle["slot_drop_chances"] as Map<*, *>)["saddle"], 2.0f)
        assertEquals((saddle["slot_drop_chances"] as Map<*, *>).size, 8)
    }

    fun `trial inline configuration save`() {
        val player = modern()
        val session = player.session
        fun load(posit: BlockPosition, nbt: Map<String, Any>): Map<String, Any> {
            session.world[posit] = state(session, "trial_spawner")
            val entity = session.world.getBlockEntity(posit) as TrialSpawnerBlockEntity
            entity.load(nbt)
            return entity.toNbt()
        }
        val defaults: Map<String, Any> = mapOf(
            "spawn_range" to 4, "ticks_between_spawn" to 40, "total_mobs" to 6.0f, "simultaneous_mobs" to 2.0f,
            "total_mobs_added_per_player" to 2.0f, "simultaneous_mobs_added_per_player" to 1.0f,
            "spawn_potentials" to emptyList<Any>(), "loot_tables_to_eject" to TrialSpawnerBlockEntity.DEFAULT_LOOT_TABLES.map {
                mapOf("data" to it.lootTable, "weight" to it.weight)
            }, "items_to_drop_when_ominous" to TrialSpawnerBlockEntity.DEFAULT_ITEMS_TO_DROP,
        )
        val first = load(BlockPosition(2, 64, 3), mapOf(
            "normal_config" to mapOf("spawn_range" to 4, "ticks_between_spawn" to 20),
            "ominous_config" to defaults,
        ))
        assertEquals(first["normal_config"], mapOf("ticks_between_spawn" to 20))
        assertNull(first["ominous_config"])

        val second = load(BlockPosition(3, 64, 3), mapOf(
            "ominous_config" to mapOf(
                "total_mobs" to 6.0f, "simultaneous_mobs" to 1.5f, "total_mobs_added_per_player" to 0.5f,
                "simultaneous_mobs_added_per_player" to 1.0f, "spawn_range" to 128, "ticks_between_spawn" to 0,
            ),
        ))
        assertEquals(second["ominous_config"], mapOf(
            "simultaneous_mobs" to 1.5f, "total_mobs_added_per_player" to 0.5f, "spawn_range" to 128, "ticks_between_spawn" to 0,
        ))

        val third = load(BlockPosition(4, 64, 3), mapOf(
            "normal_config" to mapOf("spawn_potentials" to listOf(
                mapOf("weight" to 0, "data" to mapOf("entity" to mapOf("id" to "pig"), "custom_spawn_rules" to mapOf("sky_light_limit" to listOf(3, 3)))),
                mapOf("weight" to 0, "data" to mapOf("entity" to mapOf("id" to "pig"), "custom_spawn_rules" to mapOf("sky_light_limit" to listOf(3, 3)))),
            )),
        ))
        val config = third["normal_config"] as Map<*, *>
        val potentials = config["spawn_potentials"] as List<*>
        assertEquals(potentials.size, 2)
        for (raw in potentials) {
            val entry = raw as Map<*, *>
            assertEquals(entry["weight"], 0)
            val data = entry["data"] as Map<*, *>
            assertEquals((data["entity"] as Map<*, *>)["id"], "minecraft:pig")
            assertEquals((data["custom_spawn_rules"] as Map<*, *>)["sky_light_limit"], 3)
        }

        val reversed = listOf(
            mapOf("data" to "minecraft:spawners/trial_chamber/key", "weight" to 1),
            mapOf("data" to "minecraft:spawners/trial_chamber/consumables", "weight" to 1),
        )
        val fourth = load(BlockPosition(5, 64, 3), mapOf(
            "normal_config" to mapOf("loot_tables_to_eject" to reversed, "items_to_drop_when_ominous" to "gear"),
        ))
        val fourthConfig = fourth["normal_config"] as Map<*, *>
        assertEquals(fourthConfig["loot_tables_to_eject"], reversed)
        assertEquals(fourthConfig["items_to_drop_when_ominous"], "minecraft:gear")
        val fifth = load(BlockPosition(6, 64, 3), mapOf(
            "normal_config" to mapOf("loot_tables_to_eject" to emptyList<Any>(), "items_to_drop_when_ominous" to "gear"),
        ))
        val fifthConfig = fifth["normal_config"] as Map<*, *>
        assertEquals(fifthConfig["loot_tables_to_eject"], emptyList<Any>())
        assertEquals(fifthConfig["items_to_drop_when_ominous"], "minecraft:gear")

        val validSpawn = mapOf("spawn_data" to mapOf("entity" to mapOf("id" to "minecraft:pig")))
        val sixth = load(BlockPosition(7, 64, 3), mapOf(
            "normal_config" to mapOf("spawn_range" to 0),
            "ominous_config" to mapOf("ticks_between_spawn" to 20),
        ) + validSpawn)
        assertNull(sixth["normal_config"])
        assertNull(sixth["ominous_config"])
        assertNotNull(sixth["spawn_data"])
        val seventh = load(BlockPosition(8, 64, 3), mapOf(
            "normal_config" to "minecraft:trial_chamber/breeze/normal",
            "ominous_config" to mapOf("ticks_between_spawn" to 20),
        ) + validSpawn)
        assertNull(seventh["normal_config"])
        assertNull(seventh["ominous_config"])
        assertNotNull(seventh["spawn_data"])
    }

    fun `unrelated nested predicate-shaped component data is structural`() {
        val player = modern()
        val session = player.session
        val data = mapOf(
            "predicates" to mapOf("minecraft:custom_name" to emptyMap<String, Any>()),
            "contains" to emptyList<Any>(),
            "count" to emptyList<Any>(),
        )
        val direct = linkedMapOf<String, Any?>(
            "direct" to true,
            "type" to BuiltinRegistries["data_component_predicate_type"].id(minecraft("custom_data")),
            "value" to data,
        )
        fun fresh() = stack(session, canBreak = predicates(session, predicate(predicates = listOf(direct))))
        val first = fresh()
        val second = fresh()
        assertTrue(AdventurePredicates.sameComponents(first.components, second.components))
        val copy = ItemStack(first.item, first.count, components = first.components)
        assertTrue(AdventurePredicates.sameComponents(first.components, copy.components))
    }

    fun `nested predicate identity rules`() {
        val player = modern()
        val session = player.session
        val itemTest = mapOf("predicates" to mapOf(
            "minecraft:enchantments" to emptyList<Any>(),
            "minecraft:container" to mapOf("items" to mapOf("contains" to emptyList<Any>())),
        ))
        val direct = linkedMapOf<String, Any?>(
            "direct" to true,
            "type" to BuiltinRegistries["data_component_predicate_type"].id(minecraft("container")),
            "value" to mapOf("items" to mapOf("contains" to listOf(itemTest))),
        )
        fun fresh() = stack(session, canBreak = predicates(session, predicate(predicates = listOf(direct))))
        val first = fresh()
        val second = fresh()
        assertFalse(AdventurePredicates.sameComponents(first.components, second.components))
        val copy = ItemStack(first.item, first.count, components = first.components)
        assertTrue(AdventurePredicates.sameComponents(first.components, copy.components))
    }

    fun `spawn data without entity is omitted`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "spawner")
        val entity = session.world.getBlockEntity(position) as MobSpawnerBlockEntity
        entity.load(mapOf("SpawnData" to mapOf("id" to "pig")))
        val saved = entity.toNbt()
        assertNull(saved["SpawnData"])
        val potential = (saved["SpawnPotentials"] as List<*>).single() as Map<*, *>
        assertEquals(potential["weight"], 1)
        assertEquals(potential["data"], mapOf("entity" to emptyMap<String, Any>()))

        val trialPosition = BlockPosition(3, 64, 3)
        session.world[trialPosition] = state(session, "trial_spawner")
        val trial = session.world.getBlockEntity(trialPosition) as TrialSpawnerBlockEntity
        trial.load(mapOf("spawn_data" to mapOf("id" to "pig")))
        assertNull(trial.toNbt()["spawn_data"])
    }

    fun `decorated pot sherds keep count and components`() {
        val session = modern().session
        val sherd = "minecraft:brick"
        fun pot(x: Int, sherds: Map<String, Any>) = BlockPosition(x, 64, 3).also {
            session.world[it] = state(session, "decorated_pot")
            session.world.getBlockEntity(it)!!.load(mapOf("sherds" to sherds))
        }
        fun sherds(position: BlockPosition) = BlockEntitySave.save(session, session.world.getBlockEntity(position)!!)["sherds"]
        fun check(position: BlockPosition, back: Any) =
            testBreak(session, position, stack(session, canBreak = predicates(session, predicate(nbt = mapOf("sherds" to mapOf("back" to back))))))

        val components = mapOf("minecraft:damage" to 3, "!minecraft:rarity" to emptyMap<String, Any>())
        val plain = pot(1, mapOf("back" to sherd, "left" to mapOf("id" to sherd, "count" to 1)))
        val counted = pot(2, mapOf("back" to mapOf("id" to sherd, "count" to 2), "front" to mapOf("id" to sherd, "components" to components)))
        assertEquals(sherds(plain), mapOf("back" to mapOf("id" to sherd), "left" to mapOf("id" to sherd)))
        assertEquals(sherds(counted), mapOf("back" to mapOf("id" to sherd, "count" to 2), "front" to mapOf("id" to sherd, "components" to components)))
        assertTrue(check(plain, mapOf("id" to sherd)))
        assertFalse(check(plain, sherd))
        assertFalse(check(plain, mapOf("count" to 1)))
        assertTrue(check(counted, mapOf("id" to sherd, "count" to 2)))
        assertFalse(check(counted, sherd))

        val damaged = pot(3, mapOf("back" to mapOf("id" to sherd, "components" to mapOf("minecraft:damage" to 3))))
        val stack = stack(session, canBreak = predicates(session, predicate(nbt = mapOf("sherds" to mapOf("back" to mapOf("components" to mapOf("minecraft:damage" to 3)))))))
        assertTrue(testBreak(session, damaged, stack))
        assertFalse(testBreak(session, plain, stack))
    }

    fun `component encoding failures are omitted`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "chest")
        val entity = session.world.getBlockEntity(position)!!
        entity.replaceComponents(ItemComponents(added = mapOf(minecraft("custom_data") to Codecs.IdOr<Any>(-1, null))))
        assertEquals(BlockEntitySave.save(session, entity)["components"], emptyMap<String, Any>())
        val stack = ItemStack(InteractionSpecUtil.item(session, "stone"), components = ItemComponents(mapOf(minecraft("custom_data") to Codecs.IdOr<Any>(-1, null)), dataForm = true))
        assertNull(BlockEntitySave.itemStackNbt(session, stack)["components"])
    }

    fun `spawner integer conversions keep low bits`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "spawner")
        val entity = session.world.getBlockEntity(position) as MobSpawnerBlockEntity
        entity.load(mapOf("SpawnPotentials" to listOf(
            mapOf("weight" to 4_294_967_297L, "data" to mapOf("entity" to emptyMap<String, Any>())),
        )))
        val saved = entity.toNbt()["SpawnPotentials"] as List<*>
        assertEquals((saved.single() as Map<*, *>)["weight"], 1)

        val trialPosition = BlockPosition(3, 64, 3)
        session.world[trialPosition] = state(session, "trial_spawner")
        val trial = session.world.getBlockEntity(trialPosition) as TrialSpawnerBlockEntity
        trial.load(mapOf(
            "normal_config" to mapOf("spawn_range" to 4_294_967_300L, "ticks_between_spawn" to 4_294_967_316L),
            "target_cooldown_length" to 4_294_967_300L,
            "required_player_range" to 4_294_967_308L,
        ))
        val trialSaved = trial.toNbt()
        assertEquals((trialSaved["normal_config"] as Map<*, *>)["ticks_between_spawn"], 20)
        assertNull((trialSaved["normal_config"] as Map<*, *>)["spawn_range"])
        assertEquals(trialSaved["target_cooldown_length"], 4)
        assertEquals(trialSaved["required_player_range"], 12)
    }

    fun `spawner weighted list overflow`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 3)
        session.world[position] = state(session, "spawner")
        val entity = session.world.getBlockEntity(position) as MobSpawnerBlockEntity
        entity.load(mapOf("SpawnPotentials" to listOf(
            mapOf("weight" to Int.MAX_VALUE, "data" to mapOf("entity" to emptyMap<String, Any>())),
            mapOf("weight" to 0, "data" to mapOf("entity" to emptyMap<String, Any>())),
        )))
        val saved = entity.toNbt()["SpawnPotentials"] as List<*>
        assertEquals(saved.size, 2)
        assertEquals((saved[0] as Map<*, *>)["weight"], Int.MAX_VALUE)
        assertEquals((saved[1] as Map<*, *>)["weight"], 0)
        expectThrows(IllegalArgumentException::class.java) {
            entity.load(mapOf("SpawnPotentials" to listOf(
                mapOf("weight" to Int.MAX_VALUE, "data" to mapOf("entity" to emptyMap<String, Any>())),
                mapOf("weight" to 1, "data" to mapOf("entity" to emptyMap<String, Any>())),
            )))
        }
    }

    fun `the outline spectator gate reads the local game mode, not the list entry`() {
        val player = modern()
        val session = player.session
        session.camera.entity = player
        session.world[target] = session.registries.block[minecraft("nether_portal")]!!.states.default
        val hit = BlockTarget(target.center, 1.0, Directions.NORTH, session.world[target]!!, null, target)

        player.testGamemode(Gamemodes.SURVIVAL)
        player.localGamemode = Gamemodes.SPECTATOR
        player.abilities = Gamemodes.SPECTATOR.rewrite(player.abilities)
        assertTrue(BlockOutlineRenderer.allowed(session, hit))

        player.testEntryGamemode(Gamemodes.SPECTATOR)
        player.localGamemode = Gamemodes.ADVENTURE
        player.abilities = Gamemodes.ADVENTURE.rewrite(player.abilities)
        assertFalse(BlockOutlineRenderer.allowed(session, hit))
    }
}
