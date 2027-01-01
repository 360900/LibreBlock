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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.CopperGolemStatueBlockEntity
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.AreaEffectCloud
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.item.behavior.BoneMealBehavior
import org.libreblock.data.registries.item.behavior.UseResultKind
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.registries.synced.SyncedSchemas
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtil.isLegacySolid
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.entity
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.input.interaction.InteractionSpecUtil.tags
import org.libreblock.input.interaction.use.UseHandler
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.HotbarSlotC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.tags.TagManager
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** item/use-gaps test vectors. */
@Test(groups = ["interaction"])
class ItemUseGapsIT {
    private val transformer = minecraft("block_transformer")

    data class Played(val sound: ResourceLocation, val position: Vec3d?, val volume: Float, val pitch: Float, val category: SoundCategories)

    class Sounds : AbstractAudioPlayer {
        val played = ArrayList<Played>()
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            played += Played(sound, position, volume, pitch, category)
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private fun PlaySession.sounds() = Sounds().also { world.audio = it }

    private fun LocalPlayerEntity.stack(name: String, count: Int = 1, components: Map<String, Any?> = emptyMap()) =
        ItemStack(item(session, name), count, components = ItemComponents(components.mapKeys { minecraft(it.key) }))

    private fun LocalPlayerEntity.useOn(position: BlockPosition, face: Directions, hand: Hands = Hands.MAIN): UseHandler.Results {
        val target = BlockTarget(position.center + Vec3d(face.vectord.x * 0.5, face.vectord.y * 0.5, face.vectord.z * 0.5), 1.0, face, session.world[position]!!, null, position)
        return session.camera.interactions.use.predictions.useOn(target, hand, items.inventory[hand]!!)
    }

    private fun PlaySession.state(name: String, vararg properties: Pair<String, String>): BlockState {
        val block = registries.block[minecraft(name)]!!
        return block.states.first { state -> properties.all { (key, value) -> with(BlockPredicates) { state.value(key) } == value } && (properties.isNotEmpty() || state == block.states.default) }
    }

    private fun tag(tag: String, offset: List<Int>? = null) = mapOf("type" to "minecraft:matching_block_tag", "tag" to tag) + (offset?.let { mapOf("offset" to it) } ?: emptyMap())
    private fun blocks(blocks: Any, offset: List<Int>? = null) = mapOf("type" to "minecraft:matching_blocks", "blocks" to blocks) + (offset?.let { mapOf("offset" to it) } ?: emptyMap())
    private fun allOf(vararg predicates: Map<String, Any?>) = mapOf("type" to "minecraft:all_of", "predicates" to predicates.toList())
    private fun simple(name: String) = mapOf("type" to "minecraft:simple", "state" to mapOf("id" to name))
    private val airAbove = tag("minecraft:air", listOf(0, 1, 0))
    private fun rules(vararg rules: Pair<Map<String, Any?>, Any>) = mapOf("type" to "minecraft:rule_based", "rules" to rules.map { mapOf("if_true" to it.first, "then" to it.second) })
    private fun decodePredicate(predicate: Map<String, Any?>) = SyncedSchemas.decode(transformer, listOf(mapOf("block_state_provider" to rules(predicate to simple("minecraft:dirt")))))
    private fun unreadable(predicate: Map<String, Any?>) = assertEquals(((decodePredicate(predicate) as List<*>).single() as Map<*, *>)["block_state_provider"], mapOf("type" to "libreblock:unreadable"))

    private val shovel = listOf(mapOf("block_state_provider" to rules(allOf(tag("minecraft:turns_into_dirt_path"), airAbove) to simple("minecraft:dirt_path")), "sound" to "minecraft:item.shovel.flatten", "disallowed_faces" to listOf("down")))
    private val hoe = listOf(
        mapOf(
            "block_state_provider" to rules(allOf(tag("minecraft:turns_into_farmland"), airAbove) to simple("minecraft:farmland"), allOf(blocks("minecraft:coarse_dirt"), airAbove) to simple("minecraft:dirt")),
            "sound" to "minecraft:item.hoe.till", "disallowed_faces" to listOf("down"),
        ),
        mapOf("block_state_provider" to rules(blocks("minecraft:rooted_dirt") to simple("minecraft:dirt")), "sound" to "minecraft:item.hoe.till", "loot" to "minecraft:items/hoe_till_rooted_dirt", "drop_strategy" to "clicked_face"),
    )

    private fun transformerPlayer(): LocalPlayerEntity {
        val player = create()
        player.session.registries.putSynced(transformer, listOf(minecraft("shovel") to shovel, minecraft("hoe") to hoe))
        player.session.tags(
            "turns_into_dirt_path" to setOf("grass_block", "dirt", "podzol", "coarse_dirt", "mycelium", "rooted_dirt"),
            "turns_into_farmland" to setOf("grass_block", "dirt_path", "dirt"),
            "air" to setOf("air", "cave_air", "void_air"),
        )
        return player
    }

    fun `shovel record on grass`() {
        val player = transformerPlayer()
        val session = player.session
        val sounds = session.sounds()
        val position = BlockPosition(3, 63, 3)
        session.world[position] = session.state("grass_block")
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("iron_shovel", components = mapOf("block_transformer" to "minecraft:shovel"))
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(sounds.played, listOf(Played(minecraft("item.shovel.flatten"), Vec3d(3.5, 63.5, 3.5), 1.0f, 1.0f, SoundCategories.BLOCK)))
        assertEquals(session.world[position], session.state("grass_block"))

        assertEquals(player.useOn(position, Directions.DOWN), UseHandler.Results.PASS)
        session.world[position + Directions.UP] = session.state("snow", "layers" to "1")
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.PASS)
        assertEquals(sounds.played.size, 1)
    }

    fun `hoe records`() {
        val player = transformerPlayer()
        val session = player.session
        val sounds = session.sounds()
        val position = BlockPosition(3, 63, 3)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("iron_hoe", components = mapOf("block_transformer" to "minecraft:hoe"))
        session.world[position] = session.state("coarse_dirt")
        session.world[position + Directions.UP] = session.state("cave_air")
        assertEquals(player.useOn(position, Directions.NORTH), UseHandler.Results.SUCCESS)
        assertEquals(sounds.played.single().sound, minecraft("item.hoe.till"))

        session.world[position] = session.state("rooted_dirt")
        session.world[position + Directions.UP] = stone(session)
        assertEquals(player.useOn(position, Directions.DOWN), UseHandler.Results.SUCCESS)
        assertEquals(sounds.played.size, 2)
    }

    fun `block placement runs before block transformer`() {
        val player = transformerPlayer()
        val session = player.session
        val sounds = session.sounds()
        val position = BlockPosition(3, 63, 3)
        session.world[position] = session.state("grass_block")
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("stone", components = mapOf("block_transformer" to "minecraft:shovel"))
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(session.world[position + Directions.UP], stone(session))
        assertTrue(sounds.played.isEmpty())
    }

    fun `failed placement falls back to block transformer and fails`() {
        val player = transformerPlayer()
        val session = player.session
        val sounds = session.sounds()
        val position = BlockPosition(3, 63, 3)
        session.world[position] = session.state("grass_block")
        session.world[position + Directions.UP] = stone(session)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("stone", components = mapOf("block_transformer" to "minecraft:shovel"))
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.FAIL)
        assertTrue(sounds.played.isEmpty())
    }

    fun `failed placement runs block transformer`() {
        val player = transformerPlayer()
        val session = player.session
        val sounds = session.sounds()
        val position = BlockPosition(3, 63, 3)
        session.world[position] = session.state("grass_block")
        session.entity(AABB(3.1, 64.0, 3.1, 3.9, 66.0, 3.9))
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("stone", components = mapOf("block_transformer" to "minecraft:shovel"))
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertNull(session.world[position + Directions.UP])
        assertEquals(sounds.played.single().sound, minecraft("item.shovel.flatten"))
    }

    fun `failed placement falls back to consumable air use`() {
        for (infinite in listOf(false, true)) {
            val player = transformerPlayer()
            val session = player.session
            val position = BlockPosition(3, 63, 3)
            session.world[position] = session.state("grass_block")
            session.world[position + Directions.UP] = stone(session)
            session.entity(AABB(3.8, 62.0, 3.8, 3.9, 62.1, 3.9))
            val consumable = linkedMapOf(
                "consume_seconds" to 1.6f, "animation" to 1,
                "sound" to Codecs.IdOr(-1, mapOf("sound_name" to "minecraft:entity.generic.eat")),
                "has_consume_particles" to true, "effects" to emptyList<Any>(),
            )
            val stack = player.stack("stone", 3, mapOf("block_transformer" to "minecraft:shovel", "consumable" to consumable))
            player.items.inventory[EquipmentSlots.MAIN_HAND] = stack
            if (infinite) player.abilities = Abilities(infiniteMaterials = true)
            player.forceTeleport(Vec3d(3.5, 61.0, 3.5))
            player.physics.forceSetRotation(EntityRotation(0.0f, -90.0f))
            session.camera.target.update()
            session.packets()
            player.hands.height[0] = 1.0f
            session.camera.interactions.use.start()
            assertEquals(player.using?.stack?.item, stack.item)
            assertEquals(session.packets().filterIsInstance<BlockInteractC2SP>().size, 1)
            assertEquals(player.items.inventory[Hands.MAIN]?.count, 3)
            assertEquals(player.hands.height[0], 1.0f)
        }
    }

    fun `predicate combinators`() {
        val level = create().session.camera.interactions.use.predictions.level
        val at = BlockPosition(0, 64, 0)
        assertEquals(BlockPredicates.test(mapOf("type" to "minecraft:all_of", "predicates" to emptyList<Any>()), level, at), true)
        assertEquals(BlockPredicates.test(mapOf("type" to "minecraft:any_of", "predicates" to emptyList<Any>()), level, at), false)
        assertEquals(BlockPredicates.test(mapOf("type" to "minecraft:not", "predicate" to mapOf("type" to "minecraft:true")), level, at), false)
        assertEquals(BlockPredicates.test(mapOf("type" to "minecraft:would_survive", "state" to mapOf("id" to "minecraft:stone")), level, at), true)
        assertEquals(BlockPredicates.test(mapOf("type" to "minecraft:would_survive", "state" to "minecraft:stone"), level, at), true)
        assertEquals(BlockPredicates.test(mapOf("type" to "minecraft:would_survive", "state" to "minecraft:torch"), level, at), false)
    }

    fun `offset out of range is unreadable`() {
        unreadable(blocks("minecraft:stone", listOf(0, 17, 0)))
        decodePredicate(blocks("minecraft:stone", listOf(0, -16, 0)))
        decodePredicate(blocks("minecraft:stone", listOf(0, Int.MIN_VALUE, 0)))
        unreadable(mapOf("type" to "minecraft:unknown"))
        unreadable(mapOf("type" to "minecraft:volume_match", "min" to listOf(1, 0, 0), "max" to listOf(0, 0, 0), "match" to mapOf("type" to "minecraft:true")))
        unreadable(mapOf("type" to "minecraft:height_range", "min_inclusive" to mapOf("absolute" to 2032), "max_inclusive" to mapOf("absolute" to 0)))
        decodePredicate(mapOf("type" to "minecraft:unobstructed", "offset" to listOf(0, 500, 0)))
    }

    fun `offset lists with lossy integers are unreadable`() {
        val matching = blocks("minecraft:stone")
        val volume = mapOf("type" to "minecraft:volume_match", "min" to intArrayOf(-16, 0, 0), "match" to matching)
        val unobstructed = mapOf("type" to "minecraft:unobstructed")
        decodePredicate(matching + ("offset" to intArrayOf(0, 16, -16)))
        decodePredicate(volume + ("max" to listOf(16L, 0L, 0L)))
        for (invalid in listOf(listOf(0.0, 16.5, 0.0), listOf(0L, 4_294_967_296L, 0L))) {
            unreadable(matching + ("offset" to invalid))
            unreadable(volume + ("max" to invalid))
            unreadable(unobstructed + ("offset" to invalid))
        }
    }

    fun `height anchors with lossy integers are unreadable`() {
        fun range(min: Number, max: Number) = mapOf(
            "type" to "minecraft:height_range", "min_inclusive" to mapOf("absolute" to min), "max_inclusive" to mapOf("absolute" to max),
        )
        decodePredicate(range(-2032, 2031))
        unreadable(range(-0.5, 2031))
        for (invalid in listOf<Number>(2031.5f, Double.NaN, 4_294_967_296L)) {
            unreadable(range(-2032, invalid))
        }
    }

    fun `matching blocks below`() {
        val session = create().session
        val level = session.camera.interactions.use.predictions.level
        val at = BlockPosition(0, 64, 0)
        session.world[at + Directions.DOWN] = stone(session)
        assertEquals(BlockPredicates.test(blocks("minecraft:stone", listOf(0, -1, 0)), level, at), true)
        assertEquals(BlockPredicates.test(blocks(listOf("minecraft:dirt"), listOf(0, -1, 0)), level, at), false)
        assertEquals(BlockPredicates.test(blocks("minecraft:stone"), level, at), false)
    }

    fun `height range`() {
        val session = create().session
        val base = session.camera.interactions.use.predictions.level
        val level = object : BlockPredicates.Level by base {
            override val minY = -64
            override val height = 384
        }
        val range = mapOf("type" to "minecraft:height_range", "min_inclusive" to mapOf("above_bottom" to 0), "max_inclusive" to mapOf("below_top" to 0))
        assertEquals(listOf(-64, 319, 320).map { BlockPredicates.test(range, level, BlockPosition(0, it, 0)) }, listOf(true, true, false))
    }

    fun `unobstructed ignores the offset`() {
        val session = create().session
        val level = session.camera.interactions.use.predictions.level
        val at = BlockPosition(4, 64, 4)
        val unobstructed = mapOf("type" to "minecraft:unobstructed", "offset" to listOf(0, 5, 0))
        assertEquals(BlockPredicates.test(unobstructed, level, at), true)
        session.entity(AABB(4.2, 64.0, 4.2, 4.8, 64.9, 4.8))
        assertEquals(BlockPredicates.test(unobstructed, level, at), false)
    }

    /** A player whose session reads the 26.4 registries. */
    private fun modern(): LocalPlayerEntity = create().apply { session.registries.parent = CreativeTestUtil.vanilla }

    private fun PlaySession.useStart(position: BlockPosition, face: Directions) {
        camera.target::result.forceSet(BlockTarget(position.center + Vec3d(face.vectord.x * 0.5, face.vectord.y * 0.5, face.vectord.z * 0.5), 1.0, face, world[position]!!, null, position))
        packets()
        camera.interactions.use.start()
    }

    fun `bone meal on growing wheat`() {
        val player = modern()
        val session = player.session
        val sounds = session.sounds()
        val position = BlockPosition(2, 64, 2)
        session.world[position] = session.state("wheat", "age" to "6")
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("bone_meal", 10)
        player.hands.height[0] = 1.0f
        session.useStart(position, Directions.UP)
        assertEquals(session.packets().filterNot { it is HotbarSlotC2SP }.map { it::class }, listOf(BlockInteractC2SP::class))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 10)
        assertEquals(player.hands.height[0], 1.0f)
        assertTrue(sounds.played.isEmpty())
        assertEquals(session.world[position], session.state("wheat", "age" to "6"))
    }

    fun `bone meal on a sapling passes`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 2)
        session.world[position] = session.state("oak_sapling")
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("bone_meal", 10)
        session.useStart(position, Directions.UP)
        val packets = session.packets().filterNot { it is HotbarSlotC2SP }
        assertEquals(packets.map { it::class }, listOf(BlockInteractC2SP::class, UseItemC2SP::class, BlockInteractC2SP::class))
        assertEquals((packets[2] as BlockInteractC2SP).hand, Hands.OFF)
        assertNull(player.swing.active)
    }

    fun `bone meal never uses a block transformer`() {
        val player = transformerPlayer()
        val session = player.session
        val position = BlockPosition(3, 63, 3)
        session.world[position] = session.state("grass_block")
        session.world[position + Directions.UP] = stone(session)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("bone_meal", components = mapOf("block_transformer" to "minecraft:shovel"))
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.PASS)
    }

    fun `bone meal next to full water`() {
        val session = modern().session
        val level = session.camera.interactions.use.predictions.level
        val position = BlockPosition(2, 64, 2)
        session.world[position] = stone(session)
        fun north(state: BlockState): Boolean {
            session.world[position + Directions.NORTH] = state
            return BoneMealBehavior.use(level, position, Directions.NORTH)
        }
        assertTrue(north(session.state("water", "level" to "0")))
        assertFalse(north(session.state("water", "level" to "3")))
        assertTrue(north(session.state("water", "level" to "8")))
        assertFalse(north(session.state("oak_slab", "type" to "bottom", "waterlogged" to "true")))
        assertFalse(BoneMealBehavior.use(level, position, Directions.SOUTH))

        session.world[position] = session.state("wheat", "age" to "7")
        assertFalse(north(session.state("water", "level" to "0")))
    }

    fun `bone meal on bamboo`() {
        val session = modern().session
        val level = session.camera.interactions.use.predictions.level
        val bottom = BlockPosition(2, 64, 2)
        fun column(height: Int) {
            for (y in 0 until 20) session.world[bottom.plusY(y)] = if (y < height) session.state("bamboo", "age" to "0", "leaves" to "none", "stage" to "0") else null
        }
        column(15)
        assertTrue(BoneMealBehavior.use(level, bottom, Directions.UP))
        session.world[bottom.plusY(14)] = session.state("bamboo", "age" to "0", "leaves" to "none", "stage" to "1")
        assertFalse(BoneMealBehavior.use(level, bottom, Directions.UP))
        column(16)
        assertFalse(BoneMealBehavior.use(level, bottom, Directions.UP))
    }

    fun `bone meal on a pitcher crop`() {
        val session = modern().session
        var light = 8
        val level = object : BlockPredicates.Level by session.camera.interactions.use.predictions.level {
            override fun rawLight(position: BlockPosition) = light
        }
        val lower = BlockPosition(2, 64, 2)
        session.world[lower] = session.state("pitcher_crop", "age" to "3", "half" to "lower")
        session.world[lower + Directions.UP] = session.state("pitcher_crop", "age" to "3", "half" to "upper")
        assertTrue(BoneMealBehavior.use(level, lower + Directions.UP, Directions.UP))
        light = 7
        assertFalse(BoneMealBehavior.use(level, lower + Directions.UP, Directions.UP))
    }

    fun `bone meal on glow lichen`() {
        val session = modern().session
        val level = session.camera.interactions.use.predictions.level
        val position = BlockPosition(0, 65, 0)
        val lichen = session.state("glow_lichen", "down" to "true", "up" to "false", "north" to "false", "south" to "false", "west" to "false", "east" to "false", "waterlogged" to "false")
        session.world[position] = lichen
        session.world[position + Directions.DOWN] = stone(session)
        assertTrue(BoneMealBehavior.use(level, position, Directions.UP))

        for (x in -2..2) for (z in -2..2) session.world[BlockPosition(x, 64, z)] = stone(session)
        assertTrue(BoneMealBehavior.use(level, position, Directions.UP))

        session.world[position + Directions.DOWN] = null
        for (x in -2..2) for (z in -2..2) session.world[BlockPosition(x, 64, z)] = null
        assertFalse(BoneMealBehavior.use(level, position, Directions.UP))
    }

    fun `bone meal table`() {
        assertEquals(BoneMealBehavior.BONEMEALABLE.size, 66)
        assertTrue(BoneMealBehavior.SPREADING.all { it in BoneMealBehavior.BONEMEALABLE })
    }

    fun `glass bottle ignores a dragon cloud`() {
        val player = create(pitch = 90.0f).apply { session.registries.parent = CreativeTestUtil.vanilla }
        val session = player.session
        val sounds = session.sounds()
        val type = session.registries.entityType[minecraft("area_effect_cloud")]!!
        val cloud = AreaEffectCloud(session, type, EntityData(session, Int2ObjectOpenHashMap()), Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY)
        cloud.startInit()
        session.world.entities.add(11, null, cloud)
        session.world[BlockPosition(0, 63, 0)] = session.state("water", "level" to "0")
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("glass_bottle", 1)
        val predictions = session.camera.interactions.use.predictions
        assertEquals(predictions.useItem(Hands.MAIN, player.items.inventory[EquipmentSlots.MAIN_HAND]!!).kind, UseResultKind.SUCCESS)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier, minecraft("potion"))
        assertEquals(sounds.played.single().sound, minecraft("item.bottle.fill"))
        assertEquals(cloud.radius, 3.0f)

        session.world[BlockPosition(0, 63, 0)] = stone(session)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("glass_bottle", 1)
        assertEquals(predictions.useItem(Hands.MAIN, player.items.inventory[EquipmentSlots.MAIN_HAND]!!).kind, UseResultKind.PASS)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.item?.identifier, minecraft("glass_bottle"))
        assertEquals(cloud.radius, 3.0f)
    }

    fun `glass bottles fill locally from submerged plants and bubble columns`() {
        val player = create(pitch = 90.0f).apply { session.registries.parent = CreativeTestUtil.vanilla }
        val session = player.session
        val sounds = session.sounds()
        val predictions = session.camera.interactions.use.predictions
        val bottle = player.stack("glass_bottle")
        for (block in listOf("seagrass", "tall_seagrass", "kelp", "kelp_plant", "bubble_column")) {
            session.world[BlockPosition(0, 63, 0)] = session.state(block)
            player.items.inventory[Hands.MAIN] = bottle
            sounds.played.clear()

            assertEquals(predictions.useItem(Hands.MAIN, bottle).kind, UseResultKind.SUCCESS, block)
            val potion = player.items.inventory[Hands.MAIN]!!
            assertEquals(potion.item.identifier, minecraft("potion"), block)
            assertEquals((potion.components.added[minecraft("potion_contents")] as Map<*, *>)["potion_id"], 0, block)
            assertEquals(sounds.played.single().sound, minecraft("item.bottle.fill"), block)
        }
    }

    private fun LocalPlayerEntity.sneak(sneak: Boolean = true) {
        input = PlayerMovementInput(sneak = sneak)
    }

    private fun PlaySession.interactions() = packets().filterIsInstance<BlockInteractC2SP>().map { it.hand }

    private fun PlaySession.particles() = LevelEventTestUtil.setup(this).first.also { sounds() }

    private fun PlaySession.dropBlockEntity(position: BlockPosition) {
        world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = null
    }

    fun `honeycomb waxes copper stairs while sneaking`() {
        val player = modern()
        val session = player.session
        val particles = session.particles()
        val sounds = session.world.audio as Sounds
        val position = BlockPosition(2, 64, 2)
        val properties = arrayOf("facing" to "east", "half" to "top", "shape" to "straight", "waterlogged" to "true")
        session.world[position] = session.state("exposed_cut_copper_stairs", *properties)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("honeycomb", 5)
        player.sneak()
        session.useStart(position, Directions.SOUTH)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 4)
        assertEquals(session.world[position], session.state("waxed_exposed_cut_copper_stairs", *properties))
        assertEquals(sounds.played, listOf(Played(minecraft("item.honeycomb.wax_on"), Vec3d(2.5, 64.5, 2.5), 1.0f, 1.0f, SoundCategories.BLOCK)))
        assertTrue(particles.spawns.isNotEmpty() && particles.spawns.all { it.type == minecraft("wax_on") })
        assertEquals(player.swing.active?.hand, Hands.MAIN)

        session.world[position] = session.state("exposed_cut_copper_stairs", *properties)
        player.abilities = Abilities(infiniteMaterials = true)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("honeycomb", 5)
        session.useStart(position, Directions.UP)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 5)
        assertEquals(session.world[position], session.state("waxed_exposed_cut_copper_stairs", *properties))
    }

    /** A block use without a predicted swing keeps the hand height, even with infinite materials. */
    fun `creative use of a pressed button keeps the hand height`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 2)
        session.world[position] = session.state("oak_button", "powered" to "true")
        player.abilities = Abilities(infiniteMaterials = true)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("stick")
        player.hands.height[Hands.MAIN.ordinal] = 1.0f
        session.useStart(position, Directions.UP)
        assertNull(player.swing.active)
        assertEquals(player.hands.height[Hands.MAIN.ordinal], 1.0f)
    }

    fun `creative keeps a single honeycomb used for waxing`() {
        val player = modern()
        val session = player.session
        session.sounds()
        val position = BlockPosition(2, 64, 2)
        session.world[position] = session.state("copper_block")
        player.abilities = Abilities(infiniteMaterials = true)
        val stack = player.stack("honeycomb")
        player.items.inventory[EquipmentSlots.MAIN_HAND] = stack
        player.hands.height[Hands.MAIN.ordinal] = 1.0f
        session.useStart(position, Directions.UP)
        assertEquals(session.world[position], session.state("waxed_copper_block"))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND], stack)
        assertEquals(player.hands.height[Hands.MAIN.ordinal], 0.0f)
    }

    fun `honeycomb on a double copper chest`() {
        val player = modern()
        val session = player.session
        val particles = session.particles()
        val sounds = session.world.audio as Sounds
        val position = BlockPosition(0, 64, 0)
        val other = BlockPosition(1, 64, 0)
        val left = session.state("copper_chest", "facing" to "north", "type" to "left", "waterlogged" to "false")
        val right = session.state("copper_chest", "facing" to "north", "type" to "right", "waterlogged" to "false")
        session.world[position] = left
        session.world[other] = right
        player.items.inventory[EquipmentSlots.OFF_HAND] = player.stack("honeycomb", 5)
        player.sneak()
        session.useStart(position, Directions.UP)
        assertEquals(session.world[position], session.state("waxed_copper_chest", "facing" to "north", "type" to "left", "waterlogged" to "false"))
        assertEquals(session.world[other], right)
        val wax = Played(minecraft("item.honeycomb.wax_on"), Vec3d(0.5, 64.5, 0.5), 1.0f, 1.0f, SoundCategories.BLOCK)
        assertEquals(sounds.played, listOf(wax, wax))
        assertTrue(particles.spawns.any { it.position.x > 1.1 })
        assertEquals(player.items.inventory[EquipmentSlots.OFF_HAND]?.count, 4)

        session.world[position] = left
        particles.spawns.clear()
        sounds.played.clear()
        player.sneak(false)
        session.useStart(position, Directions.UP)
        assertEquals(session.interactions(), listOf(Hands.MAIN))
        assertEquals(session.world[position], left)
        assertTrue(particles.spawns.isEmpty() && sounds.played.isEmpty())
        assertEquals(player.items.inventory[EquipmentSlots.OFF_HAND]?.count, 4)
        assertEquals(player.swing.active?.hand, Hands.MAIN)

        val south = session.state("copper_chest", "facing" to "south", "type" to "right", "waterlogged" to "false")
        session.world[position] = south
        player.items.inventory[EquipmentSlots.OFF_HAND] = null
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("honeycomb", 5)
        session.useStart(position, Directions.UP)
        assertEquals(session.world[position], south)
        player.sneak()
        session.useStart(position, Directions.UP)
        assertEquals(session.world[position], session.state("waxed_copper_chest", "facing" to "south", "type" to "right", "waterlogged" to "false"))
        assertTrue(particles.spawns.any { it.position.x > 1.1 })
    }

    fun `honeycomb on copper golem statues`() {
        val player = modern()
        val session = player.session
        val sounds = session.sounds()
        val position = BlockPosition(2, 64, 2)
        val properties = arrayOf("facing" to "west", "copper_golem_pose" to "sitting", "waterlogged" to "false")
        val statue = session.state("copper_golem_statue", *properties)
        val waxed = session.state("waxed_copper_golem_statue", *properties)
        session.tags("copper_golem_statues" to setOf("copper_golem_statue", "waxed_copper_golem_statue"))
        session.world[position] = statue
        val entity = session.world.getBlockEntityOrNull(position)
        assertTrue(entity is CopperGolemStatueBlockEntity)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("honeycomb", 5)
        session.useStart(position, Directions.UP)
        assertEquals(session.world[position], waxed)
        assertTrue(session.world.getBlockEntityOrNull(position) === entity)
        assertEquals(sounds.played.single().sound, minecraft("item.honeycomb.wax_on"))
        assertEquals(player.swing.active?.hand, Hands.MAIN)

        session.world[position] = statue
        player.items.inventory[EquipmentSlots.MAIN_HAND] = null
        player.items.inventory[EquipmentSlots.OFF_HAND] = player.stack("honeycomb", 5)
        session.useStart(position, Directions.UP)
        assertEquals(session.interactions(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("copper_golem_statue", "facing" to "west", "copper_golem_pose" to "running", "waterlogged" to "false"))
        assertEquals(player.items.inventory[EquipmentSlots.OFF_HAND]?.count, 5)

        session.world[position] = statue
        session.dropBlockEntity(position)
        session.useStart(position, Directions.UP)
        assertEquals(session.interactions(), listOf(Hands.MAIN))
        assertEquals(session.world[position], session.state("copper_golem_statue", "facing" to "west", "copper_golem_pose" to "running", "waterlogged" to "false"))
        assertTrue(session.world.getBlockEntityOrNull(position) is CopperGolemStatueBlockEntity)
        assertEquals(player.items.inventory[EquipmentSlots.OFF_HAND]?.count, 5)

        session.world[position] = statue
        session.dropBlockEntity(position)
        player.items.inventory[EquipmentSlots.OFF_HAND] = null
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("honeycomb", 5)
        session.useStart(position, Directions.UP)
        assertEquals(session.world[position], waxed)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 4)

        session.useStart(position, Directions.UP)
        assertEquals(session.world[position], session.state("waxed_copper_golem_statue", "facing" to "west", "copper_golem_pose" to "running", "waterlogged" to "false"))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 4)
    }

    fun `honeycomb on waxed copper and doors`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 2)
        session.world[position] = session.state("waxed_copper_block")
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("honeycomb", 5)
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.PASS)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 5)

        val door = session.state("copper_door", "facing" to "north", "half" to "lower", "hinge" to "left", "open" to "false", "powered" to "false")
        session.world[position] = door
        session.useStart(position, Directions.NORTH)
        assertEquals(session.world[position], session.state("copper_door", "facing" to "north", "half" to "lower", "hinge" to "left", "open" to "true", "powered" to "false"))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 5)
        assertEquals(player.swing.active?.hand, Hands.MAIN)
    }

    fun `a sign without its block entity gets one`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 2)
        session.world[position] = session.state("oak_sign", "rotation" to "0", "waterlogged" to "false")
        session.world.chunks[position.chunkPosition]!![position.sectionHeight]!!.entities[position.inSectionPosition] = null
        session.useStart(position, Directions.NORTH)
        assertNull(player.swing.active)
        assertEquals(session.interactions(), listOf(Hands.MAIN))
        assertTrue(session.world.getBlockEntityOrNull(position) is SignBlockEntity)
    }

    fun `honeycomb on signs`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 2)
        val sign = session.state("oak_sign", "rotation" to "0", "waterlogged" to "false")
        session.world[position] = sign
        val entity = session.world.getBlockEntityOrNull(position) as SignBlockEntity
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("honeycomb", 5)
        player.hands.height[0] = 1.0f
        session.useStart(position, Directions.NORTH)
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 5)
        assertEquals(player.hands.height[0], 1.0f)
        assertEquals(session.world[position], sign)
        assertFalse(entity.waxed)

        val adventure = modern()
        adventure.abilities = Abilities(mayBuild = false)
        adventure.session.world[position] = sign
        adventure.items.inventory[EquipmentSlots.MAIN_HAND] = adventure.stack("honeycomb", 5)
        adventure.items.inventory[EquipmentSlots.OFF_HAND] = adventure.stack("honeycomb", 5)
        adventure.session.useStart(position, Directions.NORTH)
        assertNull(adventure.swing.active)
        assertEquals(adventure.session.interactions(), listOf(Hands.MAIN))

        val offhand = modern()
        offhand.session.world[position] = sign
        offhand.items.inventory[EquipmentSlots.OFF_HAND] = offhand.stack("honeycomb", 5)
        offhand.session.useStart(position, Directions.NORTH)
        assertNull(offhand.swing.active)
        assertEquals(offhand.session.interactions(), listOf(Hands.MAIN))

        (offhand.session.world.getBlockEntityOrNull(position) as SignBlockEntity).waxed = true
        offhand.session.useStart(position, Directions.NORTH)
        assertEquals(offhand.swing.active?.hand, Hands.MAIN)
        assertEquals(offhand.session.interactions(), listOf(Hands.MAIN))

        val sneaking = modern()
        sneaking.session.world[position] = sign
        sneaking.items.inventory[EquipmentSlots.MAIN_HAND] = sneaking.stack("honeycomb", 5)
        sneaking.sneak()
        sneaking.session.useStart(position, Directions.NORTH)
        val packets = sneaking.session.packets().filterNot { it is HotbarSlotC2SP }
        assertEquals(packets.map { it::class }, listOf(BlockInteractC2SP::class, UseItemC2SP::class, BlockInteractC2SP::class))
        assertEquals(sneaking.items.inventory[EquipmentSlots.MAIN_HAND]?.count, 5)
    }

    fun `shears on cave vines with berries`() {
        val player = modern()
        val session = player.session
        val sounds = session.sounds()
        val position = BlockPosition(2, 64, 2)
        val vines = session.state("cave_vines", "age" to "3", "berries" to "true")
        session.world[position] = vines
        player.items.inventory[EquipmentSlots.OFF_HAND] = player.stack("shears")
        session.useStart(position, Directions.NORTH)
        assertEquals(session.interactions(), listOf(Hands.MAIN))
        assertEquals(player.swing.active?.hand, Hands.MAIN)
        assertEquals(session.world[position], vines)

        player.sneak()
        session.useStart(position, Directions.NORTH)
        assertEquals(session.world[position], session.state("cave_vines", "age" to "25", "berries" to "true"))
        assertEquals(sounds.played.single().sound, minecraft("block.growing_plant.crop"))
    }

    fun `shears trim plant heads`() {
        val player = modern()
        val session = player.session
        val sounds = session.sounds()
        val position = BlockPosition(2, 64, 2)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("shears", components = mapOf("damage" to 3, "max_damage" to 238))
        session.world[position] = session.state("kelp", "age" to "10")
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(sounds.played, listOf(Played(minecraft("block.growing_plant.crop"), Vec3d(2.5, 64.5, 2.5), 1.0f, 1.0f, SoundCategories.BLOCK)))
        assertEquals(session.world[position], session.state("kelp", "age" to "25"))
        assertEquals(player.items.inventory[EquipmentSlots.MAIN_HAND], player.stack("shears", components = mapOf("damage" to 3, "max_damage" to 238)))

        session.world[position] = session.state("cave_vines", "age" to "3", "berries" to "false")
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.SUCCESS)
        assertEquals(session.world[position], session.state("cave_vines", "age" to "25", "berries" to "false"))

        session.world[position] = session.state("kelp", "age" to "25")
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.PASS)
        session.world[position] = session.state("kelp_plant")
        assertEquals(player.useOn(position, Directions.UP), UseHandler.Results.PASS)
        assertEquals(sounds.played.size, 2)
    }

    private fun LocalPlayerEntity.frame(position: BlockPosition, face: Directions): UseHandler.Results {
        items.inventory[EquipmentSlots.MAIN_HAND] = stack("item_frame", 2)
        return useOn(position, face)
    }

    fun `air use without swing resets the hand height`() {
        val player = modern()
        player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("ender_eye")
        player.hands.height[0] = 1.0f
        player.session.packets()
        player.session.camera.interactions.use.start()
        assertEquals(player.hands.height[0], 0.0f)
        assertNull(player.swing.active)
    }

    fun `legacy solid supports frames`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 2)
        session.world[position] = session.state("stone_slab", "type" to "bottom", "waterlogged" to "false")
        assertEquals(player.frame(position, Directions.UP), UseHandler.Results.SUCCESS)
        session.world[position] = session.state("white_carpet")
        assertEquals(player.frame(position, Directions.UP), UseHandler.Results.SUCCESS_NO_SWING)
        session.world[position] = session.state("repeater")
        assertEquals(player.frame(position, Directions.UP), UseHandler.Results.SUCCESS_NO_SWING)
        assertEquals(player.frame(position, Directions.NORTH), UseHandler.Results.SUCCESS)
        session.world[position] = session.state("snow", "layers" to "8")
        assertEquals(player.frame(position, Directions.NORTH), UseHandler.Results.SUCCESS_NO_SWING)
    }

    fun `an armor stand collides with block shapes, not with their cells`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 2)
        session.world[position + Directions.NORTH] = session.state("stone")
        fun place(below: BlockState): Int? {
            session.world[position + Directions.DOWN] = below
            player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("armor_stand", 2)
            player.useOn(position + Directions.NORTH, Directions.SOUTH)
            return player.items.inventory[EquipmentSlots.MAIN_HAND]?.count
        }
        assertEquals(place(session.state("stone")), 1)
        assertEquals(place(session.state("oak_fence")), 2)
    }

    fun `an older server sets armor stands only where both blocks can be replaced`() {
        val player = modern()
        val session = player.session
        val position = BlockPosition(2, 64, 2)
        session.world[position + Directions.DOWN] = session.state("stone")
        fun place(protocol: Int, lower: BlockState?, upper: BlockState? = null): Int? {
            (session.connection as TestNetwork).serverProtocol = protocol
            session.world[position] = lower
            session.world[position + Directions.UP] = upper
            player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("armor_stand", 2)
            player.useOn(position + Directions.DOWN, Directions.UP)
            return player.items.inventory[EquipmentSlots.MAIN_HAND]?.count
        }
        val kept = listOf("torch", "oak_sign", "poppy", "dandelion").map { session.state(it) }
        for (protocol in intArrayOf(210, 578)) {
            assertEquals(place(protocol, null), 1, "$protocol")
            assertEquals(place(protocol, session.state("short_grass")), 1, "$protocol")
            for (state in kept) assertEquals(listOf(place(protocol, state), place(protocol, null, state)), listOf(2, 2), "$protocol $state")
        }
        for (protocol in intArrayOf(735, 736, ProtocolDefinition.PROTOCOL_VERSION)) {
            for (state in kept) assertEquals(listOf(place(protocol, state), place(protocol, null, state)), listOf(1, 1), "$protocol $state")
        }
    }

    fun `a boat is placed on top of a bottom slab`() {
        val player = modern()
        val session = player.session
        val slab = session.state("stone_slab", "type" to "bottom", "waterlogged" to "false")
        session.world.fill(BlockPosition(-3, 64, -3), BlockPosition(4, 64, 4), slab)
        player.forceTeleport(Vec3d(0.5, 64.5, 0.5))
        player.physics.forceSetRotation(EntityRotation(0.0f, 45.0f))
        val stack = player.stack("oak_boat", components = mapOf("entity_data" to mapOf("id" to "minecraft:oak_boat")))
        player.items.inventory[EquipmentSlots.MAIN_HAND] = stack
        fun use() = session.camera.interactions.use.predictions.useItem(Hands.MAIN, stack).kind
        assertEquals(use(), UseResultKind.SUCCESS)
        session.world[BlockPosition(0, 65, 2)] = session.state("stone")
        assertEquals(use(), UseResultKind.FAIL)
    }

    fun `legacy solid supports paintings`() {
        val player = modern()
        val session = player.session
        session.registries.motif.add(0, Motif(minecraft("small"), 1, 1))
        session.tags = TagManager(ids = mapOf(minecraft("painting_variant") to mapOf(minecraft("placeable") to intArrayOf(0))))
        val position = BlockPosition(2, 64, 2)
        fun painting(): UseHandler.Results {
            player.items.inventory[EquipmentSlots.MAIN_HAND] = player.stack("painting", 2)
            return player.useOn(position, Directions.NORTH)
        }
        session.world[position] = session.state("glass")
        assertEquals(painting(), UseHandler.Results.SUCCESS)
        session.world[position] = session.state("oak_fence", "north" to "false", "east" to "true", "south" to "false", "west" to "true", "waterlogged" to "false")
        assertEquals(painting(), UseHandler.Results.SUCCESS)
        session.world[position] = session.state("white_carpet")
        assertEquals(painting(), UseHandler.Results.SUCCESS_NO_SWING)
    }

    fun `legacy solid examples`() {
        val session = modern().session
        fun solid(name: String, vararg properties: Pair<String, String>) = session.state(name, *properties).isLegacySolid()
        for (name in listOf("glass", "oak_leaves", "stone", "oak_fence", "chest", "oak_sign", "oak_wall_sign", "white_banner", "stone_pressure_plate", "cobblestone_wall", "white_bed")) assertTrue(solid(name), name)
        assertTrue(solid("stone_slab", "type" to "bottom", "waterlogged" to "false"))
        assertTrue(solid("stone_slab", "type" to "top", "waterlogged" to "false"))
        assertTrue(solid("glass_pane", "north" to "false", "east" to "false", "south" to "false", "west" to "false", "waterlogged" to "false"))
        assertTrue(solid("oak_trapdoor", "facing" to "north", "half" to "bottom", "open" to "false", "powered" to "false", "waterlogged" to "false"))
        for (name in listOf("white_carpet", "repeater", "comparator", "flower_pot", "torch", "stone_button", "water", "lava", "ladder", "end_rod", "scaffolding", "powder_snow")) assertFalse(solid(name), name)
        assertFalse(solid("snow", "layers" to "8"))
        assertFalse((null as BlockState?).isLegacySolid())
    }

    private fun trident(riptide: Int = 1) = ItemStack(
        object : Item(minecraft("trident")) {},
        components = ItemComponents(mapOf(minecraft("enchantments") to mapOf("minecraft:riptide" to riptide))),
    )

    private fun rainyPlayer(roof: Boolean, rain: Float = 1.0f): Pair<PlaySession, LocalPlayerEntity> {
        val session = createSession(1, light = true)
        val rainy = Biome(minecraft("rainy"), temperature = 0.8f, downfall = 0.4f, precipitation = BiomePrecipitation.RAIN)
        session.world.initialize(2) { DummyBiomeSource(rainy) }
        session.world.fill(BlockPosition(-2, 63, -2), BlockPosition(2, 63, 2), session.registries.block[minecraft("stone")]!!.states.default)
        if (roof) session.world[BlockPosition(0, 66, 0)] = session.registries.block[minecraft("stone")]!!.states.default
        val chunk = session.world.chunks[ChunkPosition(0, 0)]!!
        val firstFree = if (roof) 67 else 64
        chunk.heightmaps[4]!![0] = firstFree - session.world.dimension.minY
        session.world.weather = WorldWeather.SUNNY.withRain(rain)
        val player = createPlayer(session)
        player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        player.forceRotate(EntityRotation.EMPTY)
        player.physics.onGround = true
        session.camera.target::result.forceSet(null)
        player.items.inventory[EquipmentSlots.MAIN_HAND] = trident()
        return session to player
    }

    fun `riptide use requires water or rain at the player`() {
        val (openSession, open) = rainyPlayer(roof = false)
        openSession.camera.interactions.use.start()
        assertNotNull(open.using)

        val (roofSession, roof) = rainyPlayer(roof = true)
        roofSession.camera.interactions.use.start()
        assertNull(roof.using)

        val (lightSession, light) = rainyPlayer(roof = false, rain = 0.1f)
        lightSession.camera.interactions.use.start()
        assertNull(light.using)
    }
}
